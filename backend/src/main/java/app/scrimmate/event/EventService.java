package app.scrimmate.event;

import app.scrimmate.common.ApiException;
import app.scrimmate.event.EventDtos.*;
import app.scrimmate.ground.Ground;
import app.scrimmate.ground.GroundRepository;
import app.scrimmate.ground.GroundService;
import app.scrimmate.ground.GroundSportRepository;
import app.scrimmate.sport.Sport;
import app.scrimmate.sport.SportFormat;
import app.scrimmate.sport.SportFormatRepository;
import app.scrimmate.sport.SportRepository;
import app.scrimmate.sport.SportService;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private static final Duration MAX_EVENT_DURATION = Duration.ofHours(12);
    private static final Duration MAX_LEAD_TIME = Duration.ofDays(180);

    private final EventRepository eventRepo;
    private final EventParticipantRepository participantRepo;
    private final GroundRepository groundRepo;
    private final GroundSportRepository groundSportRepo;
    private final GroundService groundService;
    private final SportRepository sportRepo;
    private final SportFormatRepository formatRepo;
    private final SportService sportService;
    private final UserRepository userRepo;
    private final app.scrimmate.config.AppProperties props;
    private final app.scrimmate.auth.VerificationService verificationService;
    private final app.scrimmate.reliability.ReliabilityService reliabilityService;

    public EventService(EventRepository eventRepo,
                        EventParticipantRepository participantRepo,
                        GroundRepository groundRepo,
                        GroundSportRepository groundSportRepo,
                        GroundService groundService,
                        SportRepository sportRepo,
                        SportFormatRepository formatRepo,
                        SportService sportService,
                        UserRepository userRepo,
                        app.scrimmate.config.AppProperties props,
                        app.scrimmate.auth.VerificationService verificationService,
                        app.scrimmate.reliability.ReliabilityService reliabilityService) {
        this.props = props;
        this.verificationService = verificationService;
        this.reliabilityService = reliabilityService;
        this.eventRepo = eventRepo;
        this.participantRepo = participantRepo;
        this.groundRepo = groundRepo;
        this.groundSportRepo = groundSportRepo;
        this.groundService = groundService;
        this.sportRepo = sportRepo;
        this.formatRepo = formatRepo;
        this.sportService = sportService;
        this.userRepo = userRepo;
    }

    // ==================================================================
    // THE JOIN PATH — the interesting part of this whole codebase
    // ==================================================================

    /**
     * Join an event, or take a waitlist place if it is full.
     *
     * <p>The naive implementation is {@code count() → if (count < capacity) →
     * insert}. Under concurrency that is simply wrong: two requests both read
     * "9 of 10 taken", both insert, and eleven people turn up to a ten-person
     * game. There is no amount of application-level cleverness that fixes a
     * read-then-write race; the database has to arbitrate.
     *
     * <p>Three defences, deepest first:
     * <ol>
     *   <li><b>{@code SELECT ... FOR UPDATE}</b> on the event row via
     *       {@link EventRepository#findByIdForUpdate}. The second transaction
     *       blocks until the first commits, then counts again and sees the
     *       truth. Serialisation is scoped to one event, so unrelated games
     *       are never slowed down.</li>
     *   <li><b>{@code @Version}</b> on {@link Event} as an optimistic backstop
     *       if a future code path forgets the lock.</li>
     *   <li><b>A partial unique index</b> on {@code (event_id, user_id) WHERE
     *       status IN ('JOINED','WAITLISTED')}, which makes a double-join
     *       physically impossible even if this method is wrong.</li>
     * </ol>
     *
     * <p>{@code REPEATABLE_READ} is not required here because the row lock
     * already orders the transactions; it is left at the default deliberately
     * so we do not pay for isolation we are not relying on.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public JoinResult join(Long eventId, Long userId) {
        // Verification is checked before the lock: no point serialising on a
        // row for a request that was never going to be allowed.
        verificationService.requireVerified(
                userRepo.findById(userId).orElseThrow(() -> ApiException.notFound("User")));

        // Acquire the row lock FIRST. Every read after this line is stable.
        Event event = eventRepo.findByIdForUpdate(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));

        if (event.getStatus() == Event.Status.CANCELLED) {
            throw ApiException.conflict("This game was cancelled");
        }
        if (event.getStatus() == Event.Status.COMPLETED || event.isPast()) {
            throw ApiException.conflict("This game has already finished");
        }
        if (event.getHostUserId().equals(userId)) {
            throw ApiException.badRequest("You're hosting this game — you're already in");
        }

        Optional<EventParticipant> existing = participantRepo.findActiveFor(eventId, userId);
        if (existing.isPresent()) {
            EventParticipant p = existing.get();
            throw ApiException.conflict(p.getStatus() == EventParticipant.Status.JOINED
                    ? "You're already in this game"
                    : "You're already on the waitlist (position " + p.getPosition() + ")");
        }

        // Counted while holding the lock, so this cannot be stale.
        int joined = participantRepo.countJoined(eventId);

        EventParticipant participant = reuseOrCreateRow(eventId, userId);

        if (joined < event.getCapacity()) {
            participant.setStatus(EventParticipant.Status.JOINED);
            participant.setPosition(null);
            participant.setJoinedAt(Instant.now());
            participant.setLeftAt(null);
            participantRepo.save(participant);

            // Flip to FULL when this join takes the last slot.
            if (joined + 1 >= event.getCapacity()) {
                event.setStatus(Event.Status.FULL);
                eventRepo.save(event);
            }

            log.info("User {} JOINED event {} ({}/{})",
                    userId, eventId, joined + 1, event.getCapacity());

            return new JoinResult("JOINED", null,
                    "You're in. See you there.",
                    toResponse(event, userId, null));
        }

        participant.setStatus(EventParticipant.Status.WAITLISTED);
        participant.setPosition(participantRepo.maxWaitlistPosition(eventId) + 1);
        participant.setJoinedAt(Instant.now());
        participant.setLeftAt(null);
        participant.setAttendance(EventParticipant.Attendance.PENDING);
        participantRepo.save(participant);
        participantRepo.flush();

        if (event.getStatus() != Event.Status.FULL) {
            event.setStatus(Event.Status.FULL);
            eventRepo.save(event);
        }

        // Re-rank now that this person is in the queue — on a RELIABILITY
        // event they may not belong at the end of it.
        renumberWaitlist(event);
        int position = participantRepo.findActiveFor(eventId, userId)
                .map(EventParticipant::getPosition).orElse(1);

        log.info("User {} WAITLISTED for event {} at position {}", userId, eventId, position);

        String message = "This game is full — you're number " + position + " on the waitlist. "
                + "We'll move you up automatically if someone drops out.";
        if (event.getPriorityMode() == Event.PriorityMode.RELIABILITY) {
            message += " This host ranks the waitlist by reliability, so turning up to"
                    + " games you join moves you up faster.";
        }

        return new JoinResult("WAITLISTED", position, message,
                toResponse(event, userId, null));
    }

    /**
     * Leave an event. If this frees a confirmed slot, the top of the waitlist
     * is promoted in the same transaction — otherwise a spot silently sits
     * empty while people are queued for it.
     */
    @Transactional
    public EventResponse leave(Long eventId, Long userId) {
        Event event = eventRepo.findByIdForUpdate(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));

        if (event.getHostUserId().equals(userId)) {
            throw ApiException.badRequest(
                    "Hosts can't leave their own game — cancel it instead.");
        }

        EventParticipant participant = participantRepo.findActiveFor(eventId, userId)
                .orElseThrow(() -> ApiException.badRequest("You're not in this game"));

        boolean freedConfirmedSlot = participant.getStatus() == EventParticipant.Status.JOINED;

        participant.setStatus(EventParticipant.Status.LEFT);
        participant.setPosition(null);
        participant.setLeftAt(Instant.now());

        /*
         * Only a confirmed player can waste a slot, so only a confirmed player
         * can incur a late-cancellation penalty. Dropping off a waitlist costs
         * nothing — there was no slot to release.
         */
        if (freedConfirmedSlot) {
            EventParticipant.Attendance outcome =
                    reliabilityService.classifyCancellation(event, Instant.now());
            participant.setAttendance(outcome);
            reliabilityService.recordAttendance(userId, outcome);
        } else {
            participant.setAttendance(EventParticipant.Attendance.EXCUSED);
        }

        participantRepo.save(participant);
        // Flush so the promoted player does not collide with the row we just released.
        participantRepo.flush();

        if (freedConfirmedSlot) {
            promoteFromWaitlist(event);
        } else {
            renumberWaitlist(event);
        }

        recomputeStatus(event);
        return toResponse(event, userId, null);
    }

    // ==================================================================
    // Attendance
    // ==================================================================

    /**
     * The host records who actually turned up.
     *
     * <p>This is the only input to the reliability score, which makes the
     * design of it consequential. Two decisions worth defending:
     *
     * <ul>
     *   <li><b>Only the host can mark, and only after kick-off.</b> Self-report
     *       is trivially gameable; marking early is meaningless.</li>
     *   <li><b>Anyone left unmarked is excused, never penalised.</b> A host who
     *       forgets, or who has a grudge and quietly marks nobody, must not be
     *       able to damage anyone's score by omission. Silence is neutral.</li>
     * </ul>
     *
     * <p>Marking is idempotent per participant but re-marking someone whose
     * outcome already counted would double-count them, so a row that has
     * already been resolved is skipped rather than overwritten.
     */
    @Transactional
    public EventResponse markAttendance(Long eventId, List<AttendanceEntry> entries, Long hostId) {
        Event event = eventRepo.findById(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        requireHost(event, hostId);

        if (event.getStartsAt().isAfter(Instant.now())) {
            throw ApiException.badRequest(
                    "You can record attendance once the game has started.");
        }
        if (event.getStatus() == Event.Status.CANCELLED) {
            throw ApiException.badRequest(
                    "This game was cancelled — nobody's score is affected.");
        }

        Map<Long, String> requested = entries.stream()
                .collect(Collectors.toMap(AttendanceEntry::userId, AttendanceEntry::attendance,
                        (a, b) -> b));

        int recorded = 0;
        for (EventParticipant p : participantRepo.findConfirmedForAttendance(eventId)) {
            String want = requested.get(p.getUserId());
            if (want == null) {
                continue;
            }
            if (p.getAttendance() != EventParticipant.Attendance.PENDING) {
                // Already counted once. Changing it would double-count.
                continue;
            }

            EventParticipant.Attendance outcome;
            try {
                outcome = EventParticipant.Attendance.valueOf(want);
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("Unknown attendance value: " + want);
            }
            if (outcome != EventParticipant.Attendance.ATTENDED
                    && outcome != EventParticipant.Attendance.NO_SHOW
                    && outcome != EventParticipant.Attendance.EXCUSED) {
                throw ApiException.badRequest(
                        "A host can only mark someone attended, a no-show, or excused.");
            }

            p.setAttendance(outcome);
            p.setAttendanceMarkedAt(Instant.now());
            p.setAttendanceMarkedBy(hostId);
            participantRepo.save(p);

            // The host is not scored on their own game — they cannot no-show
            // an event they are running, and self-marking would be circular.
            if (!p.getUserId().equals(event.getHostUserId())) {
                reliabilityService.recordAttendance(p.getUserId(), outcome);
            }
            recorded++;
        }

        event.setAttendanceMarked(true);
        eventRepo.save(event);

        log.info("Host {} recorded attendance for {} player(s) in event {}",
                hostId, recorded, eventId);

        return toResponse(event, hostId, null);
    }

    /** The host's attendance sheet: confirmed players and what's been marked. */
    @Transactional(readOnly = true)
    public List<AttendanceRow> attendanceSheet(Long eventId, Long hostId) {
        Event event = eventRepo.findById(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        requireHost(event, hostId);

        List<EventParticipant> confirmed = participantRepo.findConfirmedForAttendance(eventId);
        Map<Long, User> users = userRepo.findAllById(
                        confirmed.stream().map(EventParticipant::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        return confirmed.stream()
                .map(p -> {
                    User u = users.get(p.getUserId());
                    return new AttendanceRow(
                            p.getUserId(),
                            u == null ? "Player" : u.getDisplayName(),
                            u == null ? null : u.getAvatarUrl(),
                            p.getAttendance().name(),
                            u == null ? 80 : u.getReliabilityScore(),
                            p.getUserId().equals(event.getHostUserId()));
                })
                .toList();
    }

    /** Host removes someone (no-shows, bad behaviour). Also promotes. */
    @Transactional
    public EventResponse removeParticipant(Long eventId, Long targetUserId,
                                            Long requestingUserId, String reason) {
        Event event = eventRepo.findByIdForUpdate(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        requireHost(event, requestingUserId);

        if (targetUserId.equals(event.getHostUserId())) {
            throw ApiException.badRequest("The host cannot be removed");
        }

        EventParticipant participant = participantRepo.findActiveFor(eventId, targetUserId)
                .orElseThrow(() -> ApiException.badRequest("That person isn't in this game"));

        boolean freedConfirmedSlot = participant.getStatus() == EventParticipant.Status.JOINED;

        participant.setStatus(EventParticipant.Status.REMOVED);
        participant.setPosition(null);
        participant.setLeftAt(Instant.now());
        participant.setRemovedByHost(true);
        participantRepo.save(participant);
        participantRepo.flush();

        if (freedConfirmedSlot) {
            promoteFromWaitlist(event);
        }

        log.info("Host {} removed user {} from event {} (reason: {})",
                requestingUserId, targetUserId, eventId, reason);

        recomputeStatus(event);
        return toResponse(event, requestingUserId, null);
    }

    /**
     * Promotes whoever is genuinely first in line and renumbers the rest.
     *
     * <p>"First in line" is not the same as "joined earliest". On a
     * RELIABILITY event the order is by effective priority — reliability score
     * plus a bonus for time already spent waiting — computed in SQL so it
     * reflects the scores as they are right now, not as they were when the
     * person joined. Someone who no-showed twice last week genuinely should
     * drop below the regular who joined after them.
     *
     * <p>On a FIRST_COME event it really is arrival order, because for a
     * beginners' session ranking newcomers below regulars is exactly backwards.
     */
    private void promoteFromWaitlist(Event event) {
        List<EventParticipant> queue = orderedWaitlist(event);
        if (queue.isEmpty()) {
            return;
        }

        EventParticipant promoted = queue.get(0);
        promoted.setStatus(EventParticipant.Status.JOINED);
        promoted.setPosition(null);
        participantRepo.save(promoted);

        // Renumber the rest so displayed positions stay 1..n with no holes.
        int pos = 1;
        for (EventParticipant p : queue.subList(1, queue.size())) {
            p.setPosition(pos++);
            participantRepo.save(p);
        }

        log.info("Promoted user {} into event {} ({} mode)",
                promoted.getUserId(), event.getId(), event.getPriorityMode());
    }

    /** The waitlist in the order this event actually promotes from. */
    private List<EventParticipant> orderedWaitlist(Event event) {
        if (event.getPriorityMode() == Event.PriorityMode.FIRST_COME) {
            return participantRepo.findWaitlistByArrival(event.getId());
        }
        return participantRepo.findWaitlistByPriority(
                event.getId(),
                props.waitlist().agingPointsPerHour(),
                props.waitlist().agingMaxPoints());
    }

    /**
     * Recomputes displayed waitlist positions.
     *
     * <p>Worth being honest about a limitation: on a RELIABILITY event the
     * aging bonus grows continuously, so a stored position is a snapshot that
     * drifts between writes. Promotion always recomputes from live data and is
     * therefore correct; the stored number is a display convenience that is
     * refreshed whenever the list changes. Recomputing it on every read would
     * mean a write on every page load, which is a bad trade for a number that
     * is approximate by nature.
     */
    private void renumberWaitlist(Event event) {
        int pos = 1;
        for (EventParticipant p : orderedWaitlist(event)) {
            if (!Integer.valueOf(pos).equals(p.getPosition())) {
                p.setPosition(pos);
                participantRepo.save(p);
            }
            pos++;
        }
    }

    /** Keeps OPEN/FULL consistent with the actual confirmed count. */
    private void recomputeStatus(Event event) {
        if (event.getStatus() == Event.Status.CANCELLED
                || event.getStatus() == Event.Status.COMPLETED) {
            return;
        }
        int joined = participantRepo.countJoined(event.getId());
        Event.Status target = joined >= event.getCapacity()
                ? Event.Status.FULL : Event.Status.OPEN;
        if (event.getStatus() != target) {
            event.setStatus(target);
            eventRepo.save(event);
        }
    }

    /**
     * Reuses a previous LEFT/REMOVED row rather than inserting a new one, so
     * rejoining does not accumulate dead rows and cannot trip the partial
     * unique index.
     */
    private EventParticipant reuseOrCreateRow(Long eventId, Long userId) {
        List<EventParticipant> history = participantRepo.findAnyFor(eventId, userId);
        if (!history.isEmpty()) {
            return history.get(0);
        }
        EventParticipant p = new EventParticipant();
        p.setEventId(eventId);
        p.setUserId(userId);
        return p;
    }

    // ==================================================================
    // Create / update / cancel
    // ==================================================================

    @Transactional
    public EventResponse create(CreateEventRequest req, Long userId) {
        Ground ground = groundService.requireApproved(req.groundId());
        Sport sport = sportService.requireUsable(req.sportId(), userId);

        // The ground must actually support this sport.
        if (!groundSportRepo.existsByGroundIdAndSportIdAndStatus(
                ground.getId(), sport.getId(), app.scrimmate.ground.GroundSport.Status.APPROVED)) {
            throw ApiException.badRequest(
                    ground.getName() + " isn't listed as a venue for " + sport.getName() + ".");
        }

        SportFormat format = null;
        if (req.sportFormatId() != null) {
            format = formatRepo.findById(req.sportFormatId())
                    .orElseThrow(() -> ApiException.badRequest("Unknown format"));
            if (!format.getSportId().equals(sport.getId())) {
                throw ApiException.badRequest(
                        format.getName() + " isn't a format for " + sport.getName());
            }
        }

        validateTiming(req.startsAt(), req.endsAt());

        int capacity = req.capacity();
        int minPlayers = req.minPlayers() == null ? Math.min(2, capacity) : req.minPlayers();
        if (minPlayers > capacity) {
            throw ApiException.badRequest("Minimum players cannot exceed capacity");
        }

        Event event = new Event();
        event.setTitle(req.title().trim());
        event.setSportId(sport.getId());
        event.setSportFormatId(format == null ? null : format.getId());
        event.setGroundId(ground.getId());
        event.setHostUserId(userId);
        event.setStartsAt(req.startsAt());
        event.setEndsAt(req.endsAt());
        event.setCapacity(capacity);
        event.setMinPlayers(minPlayers);
        event.setSkillLevel(req.skillLevel() == null
                ? Event.SkillLevel.ALL_WELCOME
                : Event.SkillLevel.valueOf(req.skillLevel()));
        event.setCostPerHead(req.costPerHead() == null ? BigDecimal.ZERO : req.costPerHead());
        event.setCurrency(req.currency() == null ? "USD" : req.currency());
        event.setNotes(req.notes());
        event.setStatus(Event.Status.OPEN);

        Event saved = eventRepo.save(event);

        // The host occupies one of their own slots — they are playing too.
        EventParticipant hostEntry = new EventParticipant();
        hostEntry.setEventId(saved.getId());
        hostEntry.setUserId(userId);
        hostEntry.setStatus(EventParticipant.Status.JOINED);
        participantRepo.save(hostEntry);

        sportRepo.incrementEventCount(sport.getId());

        log.info("Event {} created by user {} ({} at {})",
                saved.getId(), userId, sport.getName(), ground.getName());

        return toResponse(saved, userId, null);
    }

    @Transactional
    public EventResponse update(Long eventId, UpdateEventRequest req, Long userId) {
        Event event = eventRepo.findByIdForUpdate(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        requireHost(event, userId);

        if (event.getStatus() == Event.Status.CANCELLED
                || event.getStatus() == Event.Status.COMPLETED) {
            throw ApiException.conflict("This game can no longer be edited");
        }

        if (req.title() != null) event.setTitle(req.title().trim());
        if (req.notes() != null) event.setNotes(req.notes());
        if (req.costPerHead() != null) event.setCostPerHead(req.costPerHead());
        if (req.skillLevel() != null) event.setSkillLevel(Event.SkillLevel.valueOf(req.skillLevel()));

        if (req.startsAt() != null || req.endsAt() != null) {
            Instant starts = req.startsAt() == null ? event.getStartsAt() : req.startsAt();
            Instant ends = req.endsAt() == null ? event.getEndsAt() : req.endsAt();
            validateTiming(starts, ends);
            event.setStartsAt(starts);
            event.setEndsAt(ends);
        }

        if (req.capacity() != null) {
            int joined = participantRepo.countJoined(eventId);
            if (req.capacity() < joined) {
                throw ApiException.badRequest(
                        "You already have " + joined + " players confirmed — "
                      + "remove someone before lowering capacity to " + req.capacity() + ".");
            }
            int oldCapacity = event.getCapacity();
            event.setCapacity(req.capacity());

            // Raising capacity should pull people off the waitlist immediately.
            if (req.capacity() > oldCapacity) {
                int slots = req.capacity() - joined;
                for (int i = 0; i < slots; i++) {
                    if (participantRepo.findNextWaitlisted(eventId).isEmpty()) break;
                    promoteFromWaitlist(event);
                }
            }
        }

        eventRepo.save(event);
        recomputeStatus(event);
        return toResponse(event, userId, null);
    }

    @Transactional
    public EventResponse cancel(Long eventId, String reason, Long userId) {
        Event event = eventRepo.findByIdForUpdate(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        requireHost(event, userId);

        if (event.getStatus() == Event.Status.CANCELLED) {
            throw ApiException.conflict("This game is already cancelled");
        }

        event.setStatus(Event.Status.CANCELLED);
        event.setCancelledReason(reason);
        eventRepo.save(event);

        log.info("Event {} cancelled by host {} (reason: {})", eventId, userId, reason);
        return toResponse(event, userId, null);
    }

    private void validateTiming(Instant startsAt, Instant endsAt) {
        if (!endsAt.isAfter(startsAt)) {
            throw ApiException.badRequest("The end time must be after the start time");
        }
        if (Duration.between(startsAt, endsAt).compareTo(MAX_EVENT_DURATION) > 0) {
            throw ApiException.badRequest("A game can't run longer than 12 hours");
        }
        if (startsAt.isAfter(Instant.now().plus(MAX_LEAD_TIME))) {
            throw ApiException.badRequest("Games can only be scheduled up to 6 months ahead");
        }
    }

    private void requireHost(Event event, Long userId) {
        if (!event.getHostUserId().equals(userId)) {
            throw ApiException.forbidden("Only the host can do that");
        }
    }

    // ==================================================================
    // Reads
    // ==================================================================

    @Transactional(readOnly = true)
    public List<EventResponse> feed(double lat, double lng, double radiusKm,
                                     Long sportId, Long formatId, String skill,
                                     Instant from, Instant to, boolean openOnly,
                                     Long viewerId) {
        List<Event> events = eventRepo.findFeed(
                lat, lng, radiusKm * 1000, sportId, formatId, skill,
                from == null ? null : from.toString(),
                to == null ? null : to.toString(),
                openOnly);
        return toResponses(events, viewerId, lat, lng);
    }

    @Transactional(readOnly = true)
    public EventResponse byId(Long eventId, Long viewerId, Double lat, Double lng) {
        Event event = eventRepo.findById(eventId)
                .orElseThrow(() -> ApiException.notFound("Event"));
        Double distance = (lat != null && lng != null)
                ? eventRepo.distanceMetres(eventId, lat, lng) : null;
        return toResponse(event, viewerId, distance);
    }

    @Transactional(readOnly = true)
    public List<EventResponse> hostedBy(Long userId) {
        return toResponses(eventRepo.findByHostUserIdOrderByStartsAtDesc(userId),
                userId, null, null);
    }

    @Transactional(readOnly = true)
    public List<EventResponse> joinedBy(Long userId) {
        return toResponses(eventRepo.findJoinedBy(userId), userId, null, null);
    }

    // ==================================================================
    // Mapping
    // ==================================================================

    EventResponse toResponse(Event event, Long viewerId, Double distanceMetres) {
        return toResponses(List.of(event), viewerId, null, null, distanceMetres).get(0);
    }

    private List<EventResponse> toResponses(List<Event> events, Long viewerId,
                                             Double lat, Double lng) {
        return toResponses(events, viewerId, lat, lng, null);
    }

    /**
     * Batched to avoid N+1: one query each for sports, formats, grounds and
     * users across the whole page, rather than four per event.
     */
    private List<EventResponse> toResponses(List<Event> events, Long viewerId,
                                             Double lat, Double lng,
                                             Double singleDistance) {
        if (events.isEmpty()) {
            return List.of();
        }

        List<Long> eventIds = events.stream().map(Event::getId).toList();

        Map<Long, Sport> sports = sportRepo.findAllById(
                        events.stream().map(Event::getSportId).distinct().toList()).stream()
                .collect(Collectors.toMap(Sport::getId, s -> s));

        Map<Long, SportFormat> formats = formatRepo.findAllById(
                        events.stream().map(Event::getSportFormatId)
                                .filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(SportFormat::getId, f -> f));

        Map<Long, Ground> grounds = groundRepo.findAllById(
                        events.stream().map(Event::getGroundId).distinct().toList()).stream()
                .collect(Collectors.toMap(Ground::getId, g -> g));

        Map<Long, List<EventParticipant>> participantsByEvent =
                participantRepo.findByEventIdInAndStatus(eventIds, EventParticipant.Status.JOINED)
                        .stream().collect(Collectors.groupingBy(EventParticipant::getEventId));

        // Users referenced by any participant row, plus every host.
        List<Long> userIds = new ArrayList<>(participantsByEvent.values().stream()
                .flatMap(List::stream).map(EventParticipant::getUserId).distinct().toList());
        events.forEach(e -> userIds.add(e.getHostUserId()));
        Map<Long, User> users = userRepo.findAllById(userIds.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<Long> viewerActiveEvents = viewerId == null
                ? List.of()
                : participantRepo.findActiveEventIdsForUser(viewerId);

        List<EventResponse> out = new ArrayList<>(events.size());
        for (Event e : events) {
            Sport sport = sports.get(e.getSportId());
            SportFormat format = e.getSportFormatId() == null
                    ? null : formats.get(e.getSportFormatId());
            Ground ground = grounds.get(e.getGroundId());
            User host = users.get(e.getHostUserId());

            List<EventParticipant> joined =
                    participantsByEvent.getOrDefault(e.getId(), List.of());
            int joinedCount = joined.size();
            int waitlistCount = participantRepo.countWaitlisted(e.getId());

            String myStatus = null;
            if (viewerId != null) {
                if (e.getHostUserId().equals(viewerId)) {
                    myStatus = "HOST";
                } else if (viewerActiveEvents.contains(e.getId())) {
                    myStatus = participantRepo.findActiveFor(e.getId(), viewerId)
                            .map(p -> p.getStatus().name()).orElse(null);
                }
            }

            Double distance = singleDistance;
            if (distance == null && lat != null && lng != null) {
                distance = Optional.ofNullable(
                        eventRepo.distanceMetres(e.getId(), lat, lng)).orElse(null);
                if (distance != null) {
                    distance = GroundService.round1(distance);
                }
            }

            List<ParticipantResponse> participants = joined.stream()
                    .map(p -> {
                        User u = users.get(p.getUserId());
                        return new ParticipantResponse(
                                p.getUserId(),
                                u == null ? "Player" : u.getDisplayName(),
                                u == null ? null : u.getAvatarUrl(),
                                p.getStatus().name(),
                                p.getPosition(),
                                p.getJoinedAt(),
                                p.getUserId().equals(e.getHostUserId()),
                                u == null ? 80 : u.getReliabilityScore());
                    })
                    .sorted(Comparator.comparing(ParticipantResponse::isHost).reversed())
                    .toList();

            out.add(new EventResponse(
                    e.getId(), e.getTitle(),
                    e.getSportId(), sport == null ? null : sport.getName(),
                    e.getSportFormatId(), format == null ? null : format.getName(),
                    e.getGroundId(),
                    ground == null ? null : ground.getName(),
                    ground == null ? null : ground.getCity(),
                    ground == null ? 0 : ground.latitude(),
                    ground == null ? 0 : ground.longitude(),
                    distance,
                    e.getHostUserId(), host == null ? "Host" : host.getDisplayName(),
                    e.getStartsAt(), e.getEndsAt(),
                    e.getCapacity(), e.getMinPlayers(),
                    joinedCount, waitlistCount,
                    Math.max(0, e.getCapacity() - joinedCount),
                    e.getSkillLevel().name(),
                    e.getCostPerHead(), e.getCurrency(), e.getNotes(),
                    e.getStatus().name(), e.getCancelledReason(),
                    myStatus,
                    viewerId != null && e.getHostUserId().equals(viewerId),
                    participants));
        }
        return out;
    }
}

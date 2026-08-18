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

    public EventService(EventRepository eventRepo,
                        EventParticipantRepository participantRepo,
                        GroundRepository groundRepo,
                        GroundSportRepository groundSportRepo,
                        GroundService groundService,
                        SportRepository sportRepo,
                        SportFormatRepository formatRepo,
                        SportService sportService,
                        UserRepository userRepo) {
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

        int position = participantRepo.maxWaitlistPosition(eventId) + 1;
        participant.setStatus(EventParticipant.Status.WAITLISTED);
        participant.setPosition(position);
        participant.setJoinedAt(Instant.now());
        participant.setLeftAt(null);
        participantRepo.save(participant);

        if (event.getStatus() != Event.Status.FULL) {
            event.setStatus(Event.Status.FULL);
            eventRepo.save(event);
        }

        log.info("User {} WAITLISTED for event {} at position {}", userId, eventId, position);

        return new JoinResult("WAITLISTED", position,
                "This game is full — you're number " + position + " on the waitlist. "
              + "We'll move you up automatically if someone drops out.",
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
        participantRepo.save(participant);
        // Flush so the promoted player does not collide with the row we just released.
        participantRepo.flush();

        if (freedConfirmedSlot) {
            promoteFromWaitlist(event);
        }

        recomputeStatus(event);
        return toResponse(event, userId, null);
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

    /** Promotes the next waitlisted player and closes the gap behind them. */
    private void promoteFromWaitlist(Event event) {
        Optional<EventParticipant> next = participantRepo.findNextWaitlisted(event.getId());
        if (next.isEmpty()) {
            return;
        }
        EventParticipant promoted = next.get();
        promoted.setStatus(EventParticipant.Status.JOINED);
        promoted.setPosition(null);
        participantRepo.save(promoted);

        // Renumber everyone still waiting so positions stay 1..n with no holes.
        List<EventParticipant> remaining = participantRepo.findActive(event.getId()).stream()
                .filter(p -> p.getStatus() == EventParticipant.Status.WAITLISTED)
                .sorted(Comparator.comparing(EventParticipant::getPosition,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        int pos = 1;
        for (EventParticipant p : remaining) {
            p.setPosition(pos++);
            participantRepo.save(p);
        }

        log.info("Promoted user {} from waitlist into event {}",
                promoted.getUserId(), event.getId());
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
                                p.getUserId().equals(e.getHostUserId()));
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

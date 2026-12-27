package app.scrimmate;

import app.scrimmate.event.*;
import app.scrimmate.ground.Ground;
import app.scrimmate.ground.GroundRepository;
import app.scrimmate.ground.GroundService;
import app.scrimmate.ground.GroundSport;
import app.scrimmate.ground.GroundSportRepository;
import app.scrimmate.sport.Sport;
import app.scrimmate.sport.SportRepository;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The test this project exists to write.
 *
 * <p>Fires 50 simultaneous join requests at a 10-person game and asserts that
 * exactly 10 people get in and the other 40 are waitlisted in a clean 1..40
 * sequence. Without the {@code SELECT ... FOR UPDATE} in
 * {@link EventService#join}, this fails — every thread reads the same stale
 * count and inserts, and thirty people show up to a ten-a-side.
 */
class EventJoinConcurrencyTest extends AbstractIntegrationTest {

    private static final int CAPACITY = 10;
    private static final int CONCURRENT_JOINERS = 50;

    @Autowired EventService eventService;
    @Autowired EventRepository eventRepo;
    @Autowired EventParticipantRepository participantRepo;
    @Autowired GroundRepository groundRepo;
    @Autowired GroundSportRepository groundSportRepo;
    @Autowired SportRepository sportRepo;
    @Autowired UserRepository userRepo;

    private Long eventId;
    private List<Long> joinerIds;

    @BeforeEach
    void setUp() {
        participantRepo.deleteAll();
        eventRepo.deleteAll();

        Sport football = sportRepo.findBySlug("football").orElseThrow();

        User host = createUser("host-" + System.nanoTime() + "@test.com", "Host");

        Ground ground = new Ground();
        ground.setName("Test Pitch");
        ground.setCity("Fremont");
        ground.setLocation(GroundService.point(37.5485, -121.9886));
        ground.setStatus(Ground.Status.APPROVED);
        ground.setSubmittedByUserId(host.getId());
        ground = groundRepo.save(ground);

        GroundSport link = new GroundSport();
        link.setGroundId(ground.getId());
        link.setSportId(football.getId());
        link.setStatus(GroundSport.Status.APPROVED);
        groundSportRepo.save(link);

        Event event = new Event();
        event.setTitle("Contended 5-a-side");
        event.setSportId(football.getId());
        event.setGroundId(ground.getId());
        event.setHostUserId(host.getId());
        event.setStartsAt(Instant.now().plus(2, ChronoUnit.DAYS));
        event.setEndsAt(Instant.now().plus(2, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS));
        event.setCapacity(CAPACITY);
        event.setMinPlayers(2);
        event.setStatus(Event.Status.OPEN);
        eventId = eventRepo.save(event).getId();

        joinerIds = new ArrayList<>();
        for (int i = 0; i < CONCURRENT_JOINERS; i++) {
            joinerIds.add(createUser("joiner-" + i + "-" + System.nanoTime() + "@test.com",
                    "Joiner " + i).getId());
        }
    }

    @Test
    @DisplayName("50 simultaneous joins on a 10-person game: exactly 10 in, 40 waitlisted")
    void concurrentJoinsRespectCapacity() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_JOINERS);
        // Every thread blocks on this latch, so they all fire at genuinely the
        // same moment rather than trickling in as the pool warms up.
        CountDownLatch startGun = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(CONCURRENT_JOINERS);

        AtomicInteger joinedResults = new AtomicInteger();
        AtomicInteger waitlistedResults = new AtomicInteger();
        List<Exception> failures = new CopyOnWriteArrayList<>();

        for (Long userId : joinerIds) {
            pool.submit(() -> {
                try {
                    startGun.await();
                    EventDtos.JoinResult result = eventService.join(eventId, userId);
                    if ("JOINED".equals(result.status())) {
                        joinedResults.incrementAndGet();
                    } else {
                        waitlistedResults.incrementAndGet();
                    }
                } catch (Exception e) {
                    failures.add(e);
                } finally {
                    finished.countDown();
                }
            });
        }

        startGun.countDown();
        assertThat(finished.await(60, TimeUnit.SECONDS))
                .as("all join attempts should complete within 60s")
                .isTrue();
        pool.shutdown();

        assertThat(failures)
                .as("no join should fail outright: %s", failures)
                .isEmpty();

        // --- The assertions that matter -------------------------------------
        int joinedInDb = participantRepo.countJoined(eventId);
        int waitlistedInDb = participantRepo.countWaitlisted(eventId);

        assertThat(joinedInDb)
                .as("EXACTLY capacity confirmed players — no overfill, no underfill")
                .isEqualTo(CAPACITY);

        assertThat(waitlistedInDb)
                .as("everyone else is waitlisted, nobody is silently dropped")
                .isEqualTo(CONCURRENT_JOINERS - CAPACITY);

        assertThat(joinedResults.get()).isEqualTo(CAPACITY);
        assertThat(waitlistedResults.get()).isEqualTo(CONCURRENT_JOINERS - CAPACITY);

        // Waitlist must be a clean 1..N with no gaps or duplicate positions.
        List<Integer> positions = participantRepo.findActive(eventId).stream()
                .filter(p -> p.getStatus() == EventParticipant.Status.WAITLISTED)
                .map(EventParticipant::getPosition)
                .sorted()
                .toList();

        assertThat(positions).doesNotHaveDuplicates();
        assertThat(positions.get(0)).isEqualTo(1);
        assertThat(positions.get(positions.size() - 1)).isEqualTo(positions.size());

        // And the event flipped to FULL.
        assertThat(eventRepo.findById(eventId).orElseThrow().getStatus())
                .isEqualTo(Event.Status.FULL);
    }

    @Test
    @DisplayName("leaving promotes exactly one person off the waitlist")
    void leavingPromotesNextInLine() {
        for (Long userId : joinerIds.subList(0, 15)) {
            eventService.join(eventId, userId);
        }
        assertThat(participantRepo.countJoined(eventId)).isEqualTo(CAPACITY);
        assertThat(participantRepo.countWaitlisted(eventId)).isEqualTo(5);

        Long firstWaitlisted = participantRepo.findNextWaitlisted(eventId)
                .orElseThrow().getUserId();

        // A confirmed player drops out.
        Long leaver = participantRepo.findActive(eventId).stream()
                .filter(p -> p.getStatus() == EventParticipant.Status.JOINED)
                .findFirst().orElseThrow().getUserId();
        eventService.leave(eventId, leaver);

        assertThat(participantRepo.countJoined(eventId))
                .as("the freed slot is filled, not left empty")
                .isEqualTo(CAPACITY);
        assertThat(participantRepo.countWaitlisted(eventId)).isEqualTo(4);

        assertThat(participantRepo.findActiveFor(eventId, firstWaitlisted).orElseThrow().getStatus())
                .as("the person at the front of the queue got the slot")
                .isEqualTo(EventParticipant.Status.JOINED);

        // Remaining waitlist renumbered with no hole at position 1.
        List<Integer> positions = participantRepo.findActive(eventId).stream()
                .filter(p -> p.getStatus() == EventParticipant.Status.WAITLISTED)
                .map(EventParticipant::getPosition).sorted().toList();
        assertThat(positions).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("the same user cannot occupy two slots")
    void doubleJoinIsRejected() {
        Long userId = joinerIds.get(0);
        eventService.join(eventId, userId);

        assertThat(participantRepo.countJoined(eventId)).isEqualTo(1);

        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> eventService.join(eventId, userId))
                .isInstanceOf(app.scrimmate.common.ApiException.class)
                .hasMessageContaining("already");

        assertThat(participantRepo.countJoined(eventId)).isEqualTo(1);
    }

    private User createUser(String email, String name) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("$2a$12$notarealhash");
        u.setDisplayName(name);
        u.setRole(User.Role.USER);
        // Joining requires a verified email (VerificationService.requireVerified).
        u.setEmailVerified(true);
        u.setWaiverVersionAccepted(1);
        u.setWaiverAcceptedAt(Instant.now());
        return userRepo.save(u);
    }
}

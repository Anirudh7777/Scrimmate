package app.scrimmate.config;

import app.scrimmate.event.Event;
import app.scrimmate.event.EventParticipant;
import app.scrimmate.event.EventParticipantRepository;
import app.scrimmate.event.EventRepository;
import app.scrimmate.ground.Ground;
import app.scrimmate.ground.GroundRepository;
import app.scrimmate.ground.GroundService;
import app.scrimmate.ground.GroundSport;
import app.scrimmate.ground.GroundSportRepository;
import app.scrimmate.sport.Sport;
import app.scrimmate.sport.SportFormat;
import app.scrimmate.sport.SportFormatRepository;
import app.scrimmate.sport.SportRepository;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import app.scrimmate.waiver.WaiverService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Demo accounts, real venues, and a live schedule of games.
 *
 * <p>Two reasons this exists. First, a sign-up wall loses most people arriving
 * from a portfolio link, so there are ready-made logins printed on the login
 * page — including an admin, because the moderation queue is the most
 * interesting screen and nobody would otherwise see it. Second, <b>an empty app
 * reads as a broken app</b>. A reviewer who lands on "no games found" concludes
 * nothing was built, so the seed fills the map with plausible games across all
 * six sports, at real Bay Area venues, spread over the next two weeks.
 *
 * <p>Everything is idempotent — restarting doesn't duplicate anything.
 * Disable entirely with {@code app.seed-demo-data=false}.
 */
@Component
@Order(100)
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    public static final String DEMO_EMAIL = "demo@scrimmate.app";
    public static final String DEMO_PASSWORD = "demo1234";
    public static final String ADMIN_EMAIL = "admin@scrimmate.app";
    public static final String ADMIN_PASSWORD = "admin1234";

    /** Fixed seed: the demo looks the same every time it is rebuilt. */
    private final Random random = new Random(42);

    private final UserRepository userRepo;
    private final SportRepository sportRepo;
    private final SportFormatRepository formatRepo;
    private final GroundRepository groundRepo;
    private final GroundSportRepository groundSportRepo;
    private final EventRepository eventRepo;
    private final EventParticipantRepository participantRepo;
    private final PasswordEncoder passwordEncoder;
    private final WaiverService waiverService;

    public DemoDataSeeder(UserRepository userRepo,
                          SportRepository sportRepo,
                          SportFormatRepository formatRepo,
                          GroundRepository groundRepo,
                          GroundSportRepository groundSportRepo,
                          EventRepository eventRepo,
                          EventParticipantRepository participantRepo,
                          PasswordEncoder passwordEncoder,
                          WaiverService waiverService) {
        this.userRepo = userRepo;
        this.sportRepo = sportRepo;
        this.formatRepo = formatRepo;
        this.groundRepo = groundRepo;
        this.groundSportRepo = groundSportRepo;
        this.eventRepo = eventRepo;
        this.participantRepo = participantRepo;
        this.passwordEncoder = passwordEncoder;
        this.waiverService = waiverService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (eventRepo.count() > 0) {
            log.info("Demo data already present — skipping seed");
            return;
        }

        int waiverVersion = waiverService.currentVersionNumber();

        User demo = ensureUser(DEMO_EMAIL, DEMO_PASSWORD, "Demo Player",
                User.Role.USER, "Fremont", waiverVersion);
        User admin = ensureUser(ADMIN_EMAIL, ADMIN_PASSWORD, "Demo Admin",
                User.Role.ADMIN, "Fremont", waiverVersion);

        List<User> players = seedPlayers(waiverVersion);
        players.add(demo);
        seedReliabilityHistories(players);

        List<Ground> grounds = seedGrounds(admin);
        seedEvents(grounds, players, demo);
        seedModerationQueue(demo);

        log.info("Demo data seeded: {} grounds, {} events, {} players",
                grounds.size(), eventRepo.count(), players.size());
    }

    // ------------------------------------------------------------------
    // Users
    // ------------------------------------------------------------------

    private User ensureUser(String email, String rawPassword, String displayName,
                            User.Role role, String city, int waiverVersion) {
        return userRepo.findByEmailIgnoreCase(email).orElseGet(() -> {
            User user = new User();
            user.setEmail(email);
            user.setPasswordHash(passwordEncoder.encode(rawPassword));
            user.setDisplayName(displayName);
            user.setRole(role);
            user.setHomeCity(city);
            user.setWaiverVersionAccepted(waiverVersion);
            user.setWaiverAcceptedAt(Instant.now());
            user.setWaiverAcceptedIp("127.0.0.1");
            return userRepo.save(user);
        });
    }

    private List<User> seedPlayers(int waiverVersion) {
        String[] names = {
                "Arjun Mehta", "Priya Raghavan", "Marcus Chen", "Sofia Alvarez",
                "Dev Patel", "Hannah Kim", "Omar Haddad", "Lena Fischer",
                "Rohit Sharma", "Grace Okafor", "Tomas Novak", "Aisha Rahman",
                "Ben Carter", "Yuki Tanaka", "Diego Santos", "Nina Kowalski",
        };
        List<User> players = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            String email = "player" + (i + 1) + "@scrimmate.app";
            players.add(ensureUser(email, "player" + (i + 1) + "pass", names[i],
                    User.Role.USER, "Fremont", waiverVersion));
        }
        return players;
    }

    /**
     * Gives the demo players a spread of attendance records.
     *
     * <p>Without this every account sits on the starting score and the
     * waitlist ordering looks identical to first-come-first-served, which
     * makes the whole feature invisible. The spread is deliberately realistic:
     * mostly reliable people, a couple of flaky ones, and some newcomers with
     * no history at all.
     */
    private void seedReliabilityHistories(List<User> players) {
        // {attended, noShows, lateCancels, earlyCancels}
        int[][] histories = {
                {24, 0, 1, 3},   // rock solid regular
                {18, 1, 0, 2},
                {12, 0, 0, 1},
                {9, 1, 1, 0},
                {31, 2, 1, 5},   // long record, absorbs the odd miss
                {6, 0, 0, 0},
                {4, 2, 1, 0},    // patchy
                {15, 0, 2, 1},
                {2, 3, 2, 0},    // genuinely unreliable
                {21, 1, 0, 4},
                {0, 0, 0, 0},    // brand new
                {7, 1, 0, 1},
                {13, 0, 1, 2},
                {1, 0, 0, 0},    // one game in
                {28, 1, 2, 6},
                {0, 1, 0, 0},    // one no-show, nothing else — recoverable
        };

        for (int i = 0; i < players.size(); i++) {
            User player = players.get(i);
            int[] h = histories[i % histories.length];

            player.setGamesAttended(h[0]);
            player.setGamesNoShow(h[1]);
            player.setGamesLateCancel(h[2]);
            player.setGamesEarlyCancel(h[3]);
            player.setReliabilityScore(
                    app.scrimmate.reliability.ReliabilityService.computeScore(h[0], h[1], h[2]));
            player.setReliabilityUpdatedAt(Instant.now());
            userRepo.save(player);
        }
        log.info("Seeded reliability histories for {} players", players.size());
    }

    // ------------------------------------------------------------------
    // Grounds — real Bay Area venues
    // ------------------------------------------------------------------

    private record GroundSpec(String name, String city, double lat, double lng,
                              String address, String[] sports, boolean lights,
                              boolean parking, boolean restrooms, boolean free,
                              String description) {}

    private List<Ground> seedGrounds(User approver) {
        GroundSpec[] specs = {
            new GroundSpec("Central Park — Lake Elizabeth", "Fremont", 37.5485, -121.9886,
                    "40000 Paseo Padre Pkwy",
                    new String[]{"basketball", "tennis", "football"}, true, true, true, true,
                    "Big open park. Courts get busy after 6pm on weekdays, quieter early mornings."),
            new GroundSpec("Irvington Community Park", "Fremont", 37.5200, -121.9650,
                    "41885 Blacow Rd",
                    new String[]{"cricket", "football"}, false, true, true, true,
                    "Large open field, popular for weekend box cricket. Bring your own stumps."),
            new GroundSpec("Warm Springs Community Park", "Fremont", 37.4880, -121.9310,
                    "47300 Fernald St",
                    new String[]{"basketball", "tennis", "pickleball"}, true, true, true, true,
                    "Four tennis courts, two of them lined for pickleball."),
            new GroundSpec("Cal State East Bay Rec Fields", "Hayward", 37.6570, -122.0570,
                    "25800 Carlos Bee Blvd",
                    new String[]{"football", "basketball", "badminton"}, true, true, true, false,
                    "Campus facilities. Community access outside class hours; check the desk."),
            new GroundSpec("Hayward Memorial Park Courts", "Hayward", 37.6688, -122.0808,
                    "24176 Mission Blvd",
                    new String[]{"tennis", "pickleball", "basketball"}, true, true, true, true,
                    "Recently resurfaced. Six courts, rarely all full."),
            new GroundSpec("Milpitas Sports Center", "Milpitas", 37.4320, -121.8990,
                    "1325 E Calaveras Blvd",
                    new String[]{"badminton", "basketball"}, true, true, true, false,
                    "Indoor hall with eight badminton courts. Drop-in sessions most evenings."),
            new GroundSpec("Union City Sports Park", "Union City", 37.5930, -122.0430,
                    "31224 Union City Blvd",
                    new String[]{"cricket", "football"}, true, true, true, true,
                    "Full-size pitches with floodlights. The best local option after dark."),
            new GroundSpec("Quarry Lakes Regional Park", "Fremont", 37.5700, -122.0100,
                    "2100 Isherwood Way",
                    new String[]{"football", "cricket"}, false, true, true, false,
                    "Parking fee on weekends. Wide open grass, no marked pitches."),
            new GroundSpec("Mission San Jose Courts", "Fremont", 37.5320, -121.9180,
                    "41717 Palm Ave",
                    new String[]{"basketball", "tennis"}, false, true, false, true,
                    "Two full basketball courts. Popular pickup spot on weekend mornings."),
            new GroundSpec("Sunnyvale Baylands Park", "Sunnyvale", 37.4100, -122.0000,
                    "999 E Caribbean Dr",
                    new String[]{"cricket", "football", "pickleball"}, false, true, true, false,
                    "Big grassy areas. Cricket setup on the eastern field most weekends."),
            new GroundSpec("Newark Community Center", "Newark", 37.5297, -122.0402,
                    "35501 Cedar Blvd",
                    new String[]{"badminton", "basketball", "pickleball"}, true, true, true, false,
                    "Indoor gym. Badminton nets up Tuesday and Thursday evenings."),
            new GroundSpec("Central Park Tennis Complex", "Santa Clara", 37.3520, -121.9560,
                    "969 Kiely Blvd",
                    new String[]{"tennis", "pickleball"}, true, true, true, false,
                    "Well maintained, reservations recommended at peak times."),
        };

        List<Ground> saved = new ArrayList<>();
        for (GroundSpec spec : specs) {
            Ground ground = new Ground();
            ground.setName(spec.name());
            ground.setDescription(spec.description());
            ground.setAddressLine(spec.address());
            ground.setCity(spec.city());
            ground.setRegion("California");
            ground.setCountry("United States");
            ground.setLocation(GroundService.point(spec.lat(), spec.lng()));
            ground.setHasLighting(spec.lights());
            ground.setHasParking(spec.parking());
            ground.setHasRestrooms(spec.restrooms());
            ground.setHasWater(spec.restrooms());
            ground.setFree(spec.free());
            ground.setCostNote(spec.free() ? null : "Small drop-in fee — check with the venue");
            ground.setStatus(Ground.Status.APPROVED);
            ground.setSubmittedByUserId(approver.getId());
            ground.setReviewedByUserId(approver.getId());
            ground.setReviewedAt(Instant.now());
            Ground persisted = groundRepo.save(ground);

            for (String slug : spec.sports()) {
                sportRepo.findBySlug(slug).ifPresent(sport -> {
                    GroundSport link = new GroundSport();
                    link.setGroundId(persisted.getId());
                    link.setSportId(sport.getId());
                    link.setCourtCount(1 + random.nextInt(4));
                    link.setStatus(GroundSport.Status.APPROVED);
                    link.setIndoor(spec.name().contains("Center"));
                    groundSportRepo.save(link);
                });
            }
            saved.add(persisted);
        }
        return saved;
    }

    // ------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------

    private record EventSpec(String sportSlug, String title, int daysAhead, int hour,
                             String skill, double cost, String notes) {}

    private void seedEvents(List<Ground> grounds, List<User> players, User demo) {
        EventSpec[] specs = {
            new EventSpec("football", "Sunday morning 5-a-side", 2, 9, "ALL_WELCOME", 5,
                    "Bring a dark and a light shirt. We usually go for coffee after."),
            new EventSpec("football", "Thursday evening 7-a-side", 4, 19, "INTERMEDIATE", 8,
                    "Regular group, been running two years. Decent standard but friendly."),
            new EventSpec("football", "Casual kickabout — all levels", 1, 17, "BEGINNER", 0,
                    "Genuinely relaxed. First time playing? Come along."),
            new EventSpec("cricket", "Box cricket, 6-a-side", 3, 8, "ALL_WELCOME", 10,
                    "Tape ball. We have bats and stumps, just bring yourself."),
            new EventSpec("cricket", "Weekend tape-ball match", 6, 7, "INTERMEDIATE", 12,
                    "Proper 8-a-side. Start early to beat the heat."),
            new EventSpec("badminton", "Doubles drop-in", 1, 19, "ALL_WELCOME", 6,
                    "Courts booked for two hours. Rotating doubles, everyone plays."),
            new EventSpec("badminton", "Intermediate doubles", 5, 20, "INTERMEDIATE", 6,
                    "Rallies rather than smashes-only. Bring your own racket."),
            new EventSpec("badminton", "Beginner-friendly session", 8, 18, "BEGINNER", 5,
                    "Two spare rackets available. Happy to run through basics."),
            new EventSpec("basketball", "5v5 pickup run", 2, 18, "INTERMEDIATE", 0,
                    "Winners stay on. Usually three or four teams rotating."),
            new EventSpec("basketball", "3v3 half court", 1, 8, "ALL_WELCOME", 0,
                    "Early start, done by 9:30. Good before-work run."),
            new EventSpec("basketball", "Saturday morning hoops", 5, 10, "BEGINNER", 0,
                    "Very casual. Shooting around first, games after."),
            new EventSpec("tennis", "Doubles social", 3, 17, "ALL_WELCOME", 8,
                    "Two courts booked. We rotate partners every set."),
            new EventSpec("tennis", "Competitive doubles", 7, 9, "ADVANCED", 10,
                    "Solid standard — consistent serves and rallies expected."),
            new EventSpec("pickleball", "Pickleball open play", 1, 18, "ALL_WELCOME", 5,
                    "Paddles available to borrow. Great if you've never tried it."),
            new EventSpec("pickleball", "Evening doubles", 4, 19, "INTERMEDIATE", 5,
                    "Regular Thursday group. Four courts, rotating."),
            new EventSpec("pickleball", "Weekend morning session", 6, 9, "BEGINNER", 5,
                    "Slow-paced and friendly. We'll teach you the rules."),
            new EventSpec("football", "Late-night floodlit game", 9, 21, "INTERMEDIATE", 10,
                    "Under lights at Union City. Surprisingly good turnout."),
            new EventSpec("cricket", "Nets practice", 10, 18, "ALL_WELCOME", 8,
                    "Batting and bowling practice rather than a match."),
            new EventSpec("basketball", "Midweek run", 8, 19, "INTERMEDIATE", 0,
                    "Consistent group. Show up on time, we start promptly."),
            new EventSpec("tennis", "Singles ladder", 11, 8, "INTERMEDIATE", 8,
                    "Informal ladder — play whoever's free."),
        };

        for (EventSpec spec : specs) {
            Optional<Sport> maybeSport = sportRepo.findBySlug(spec.sportSlug());
            if (maybeSport.isEmpty()) continue;
            Sport sport = maybeSport.get();

            // Pick a ground that actually supports this sport.
            List<Ground> candidates = grounds.stream()
                    .filter(g -> groundSportRepo.existsByGroundIdAndSportIdAndStatus(
                            g.getId(), sport.getId(), GroundSport.Status.APPROVED))
                    .toList();
            if (candidates.isEmpty()) continue;
            Ground ground = candidates.get(random.nextInt(candidates.size()));

            SportFormat format = formatRepo.findBySportIdAndDefaultFormatTrue(sport.getId())
                    .orElse(null);
            int capacity = format != null ? format.getTotalPlayers() : sport.getDefaultMaxPlayers();

            User host = players.get(random.nextInt(players.size()));

            Instant start = Instant.now()
                    .plus(spec.daysAhead(), ChronoUnit.DAYS)
                    .truncatedTo(ChronoUnit.DAYS)
                    .plus(spec.hour(), ChronoUnit.HOURS);

            Event event = new Event();
            event.setTitle(spec.title());
            event.setSportId(sport.getId());
            event.setSportFormatId(format == null ? null : format.getId());
            event.setGroundId(ground.getId());
            event.setHostUserId(host.getId());
            event.setStartsAt(start);
            event.setEndsAt(start.plus(sport.getTypicalDurationMinutes(), ChronoUnit.MINUTES));
            event.setCapacity(capacity);
            event.setMinPlayers(Math.max(2, capacity / 2));
            event.setSkillLevel(Event.SkillLevel.valueOf(spec.skill()));
            event.setCostPerHead(BigDecimal.valueOf(spec.cost()));
            event.setCurrency("USD");
            event.setNotes(spec.notes());
            // One beginner session runs first-come-first-served, so both
            // waitlist policies are visible in the demo.
            event.setPriorityMode(spec.skill().equals("BEGINNER")
                    ? Event.PriorityMode.FIRST_COME
                    : Event.PriorityMode.RELIABILITY);
            event.setStatus(Event.Status.OPEN);
            Event saved = eventRepo.save(event);

            addParticipant(saved.getId(), host.getId(), EventParticipant.Status.JOINED, null);
            sportRepo.incrementEventCount(sport.getId());

            // Fill each game partway so the feed shows a realistic mix of
            // nearly-full, half-full and wide-open games — including one that
            // is deliberately full so the waitlist path is visible.
            int target = spec.title().contains("5-a-side") && spec.daysAhead() == 2
                    ? capacity                                   // one full game
                    : 1 + random.nextInt(Math.max(1, capacity - 1));

            List<User> shuffled = new ArrayList<>(players);
            java.util.Collections.shuffle(shuffled, random);
            int added = 1;
            for (User player : shuffled) {
                if (added >= target) break;
                if (player.getId().equals(host.getId())) continue;
                addParticipant(saved.getId(), player.getId(),
                        EventParticipant.Status.JOINED, null);
                added++;
            }

            if (added >= capacity) {
                saved.setStatus(Event.Status.FULL);
                eventRepo.save(saved);
            }
        }

        // Put the demo user into a couple of games so "My games" isn't empty.
        List<Event> all = eventRepo.findAll();
        for (int i = 0; i < Math.min(3, all.size()); i++) {
            Event e = all.get(i);
            if (participantRepo.findActiveFor(e.getId(), demo.getId()).isPresent()) continue;
            if (e.getHostUserId().equals(demo.getId())) continue;
            if (participantRepo.countJoined(e.getId()) < e.getCapacity()) {
                addParticipant(e.getId(), demo.getId(), EventParticipant.Status.JOINED, null);
            }
        }
    }

    private void addParticipant(Long eventId, Long userId,
                                EventParticipant.Status status, Integer position) {
        EventParticipant p = new EventParticipant();
        p.setEventId(eventId);
        p.setUserId(userId);
        p.setStatus(status);
        p.setPosition(position);
        participantRepo.save(p);
    }

    // ------------------------------------------------------------------
    // Moderation queue
    // ------------------------------------------------------------------

    /**
     * An empty admin queue reads as "nothing built here". These three each
     * exercise a different reviewer action: a clean approve, an obvious fuzzy
     * duplicate to merge, and junk to reject.
     */
    private void seedModerationQueue(User submitter) {
        submitPendingSport(submitter, "Volleyball", "volleyball",
                Sport.Category.TEAM_BALL, 6, 12, 60);

        // pg_trgm scores this ~0.58 against "football", so the queue shows a
        // duplicate warning and offers a one-click merge.
        submitPendingSport(submitter, "Foot Ball", "foot-ball",
                Sport.Category.TEAM_BALL, 10, 22, 90);

        submitPendingSport(submitter, "Competitive Napping", "competitive-napping",
                Sport.Category.OTHER, 2, 8, 120);

        seedPendingGround(submitter);
    }

    private void submitPendingSport(User submitter, String name, String slug,
                                    Sport.Category category, int min, int max, int minutes) {
        if (sportRepo.findBySlug(slug).isPresent()) return;

        Sport sport = new Sport();
        sport.setName(name);
        sport.setSlug(slug);
        sport.setCategory(category);
        sport.setDefaultMinPlayers(min);
        sport.setDefaultMaxPlayers(max);
        sport.setTypicalDurationMinutes(minutes);
        sport.setStatus(Sport.Status.PENDING);
        sport.setSeeded(false);
        sport.setSubmittedByUserId(submitter.getId());
        sportRepo.save(sport);
    }

    /**
     * Placed ~35m from the approved Central Park courts, inside the 75m
     * duplicate radius, so the ground queue demonstrates its proximity warning
     * rather than showing a bare pin.
     */
    private void seedPendingGround(User submitter) {
        Ground ground = new Ground();
        ground.setName("Lake Elizabeth Courts (north side)");
        ground.setDescription("The courts by the north car park. Not sure if these are already listed.");
        ground.setAddressLine("40000 Paseo Padre Pkwy");
        ground.setCity("Fremont");
        ground.setRegion("California");
        ground.setCountry("United States");
        ground.setLocation(GroundService.point(37.54880, -121.98895));
        ground.setHasLighting(true);
        ground.setHasParking(true);
        ground.setFree(true);
        ground.setStatus(Ground.Status.PENDING);
        ground.setSubmittedByUserId(submitter.getId());
        Ground saved = groundRepo.save(ground);

        sportRepo.findBySlug("basketball").ifPresent(sport -> {
            GroundSport link = new GroundSport();
            link.setGroundId(saved.getId());
            link.setSportId(sport.getId());
            link.setCourtCount(2);
            link.setStatus(GroundSport.Status.APPROVED);
            groundSportRepo.save(link);
        });
    }
}

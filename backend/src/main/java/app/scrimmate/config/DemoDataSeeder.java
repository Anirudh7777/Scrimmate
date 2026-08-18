package app.scrimmate.config;

import app.scrimmate.sport.Sport;
import app.scrimmate.sport.SportRepository;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import app.scrimmate.waiver.WaiverService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Demo accounts and a seeded moderation queue.
 *
 * <p>A sign-up wall loses most people who arrive from a portfolio link, so the
 * app ships with two ready-to-use logins whose credentials are printed on the
 * login page. The admin one matters most: the moderation queue is the most
 * interesting screen here and nobody would otherwise see it.
 *
 * <p>Hashes are generated at startup rather than hardcoded in a migration, so
 * the bcrypt cost stays in sync with {@code SecurityConfig} and no credential
 * material sits in version control.
 *
 * <p>Disable in production with {@code app.seed-demo-data=false}.
 */
@Component
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    static final String DEMO_EMAIL = "demo@scrimmate.app";
    static final String DEMO_PASSWORD = "demo1234";
    static final String ADMIN_EMAIL = "admin@scrimmate.app";
    static final String ADMIN_PASSWORD = "admin1234";

    private final UserRepository userRepo;
    private final SportRepository sportRepo;
    private final PasswordEncoder passwordEncoder;
    private final WaiverService waiverService;

    public DemoDataSeeder(UserRepository userRepo,
                          SportRepository sportRepo,
                          PasswordEncoder passwordEncoder,
                          WaiverService waiverService) {
        this.userRepo = userRepo;
        this.sportRepo = sportRepo;
        this.passwordEncoder = passwordEncoder;
        this.waiverService = waiverService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int waiverVersion = waiverService.currentVersionNumber();

        User demo = ensureUser(DEMO_EMAIL, DEMO_PASSWORD, "Demo Player",
                User.Role.USER, "Fremont", waiverVersion);
        ensureUser(ADMIN_EMAIL, ADMIN_PASSWORD, "Demo Admin",
                User.Role.ADMIN, "Fremont", waiverVersion);

        seedModerationQueue(demo);
    }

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
            User saved = userRepo.save(user);
            log.info("Seeded {} account: {}", role, email);
            return saved;
        });
    }

    /**
     * An empty admin queue is a terrible demo — it reads as "nothing built here".
     * We seed three submissions that each exercise a different reviewer action:
     * a clean approve, an obvious fuzzy duplicate to merge, and a junk entry
     * to reject.
     */
    private void seedModerationQueue(User submitter) {
        submitPending(submitter, "Volleyball", "volleyball",
                Sport.Category.TEAM_BALL, 6, 12, 60);

        // Deliberate near-miss: pg_trgm scores this ~0.58 against "football",
        // so the queue shows a duplicate warning and offers a merge.
        submitPending(submitter, "Foot Ball", "foot-ball",
                Sport.Category.TEAM_BALL, 10, 22, 90);

        submitPending(submitter, "Competitive Napping", "competitive-napping",
                Sport.Category.OTHER, 2, 8, 120);
    }

    private void submitPending(User submitter, String name, String slug,
                               Sport.Category category, int min, int max, int minutes) {
        if (sportRepo.findBySlug(slug).isPresent()) {
            return;
        }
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
        log.info("Seeded pending sport for the moderation queue: {}", name);
    }
}

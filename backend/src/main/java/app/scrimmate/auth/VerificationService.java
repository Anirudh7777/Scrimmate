package app.scrimmate.auth;

import app.scrimmate.common.ApiException;
import app.scrimmate.config.AppProperties;
import app.scrimmate.mail.Mailer;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Email verification.
 *
 * <p>Worth being clear about what this does and doesn't buy. It proves the
 * address is reachable and stops typos and casual throwaways. It does not
 * prove identity — a disposable-inbox service defeats it in seconds. It is
 * hygiene, not a trust boundary, and the reliability score is what actually
 * makes an account worth keeping.
 *
 * <p>Verification gates <b>joining and hosting</b>, not browsing. Someone
 * arriving from a link can look around freely; the wall only appears when they
 * are about to commit to being somewhere physical with other people.
 */
@Service
public class VerificationService {

    private static final Logger log = LoggerFactory.getLogger(VerificationService.class);

    private static final Duration TOKEN_TTL = Duration.ofHours(48);
    private static final Duration RESEND_COOLDOWN = Duration.ofMinutes(2);
    private static final int MAX_RESENDS = 5;

    private final SecureRandom random = new SecureRandom();
    private final UserRepository userRepo;
    private final Mailer mailer;
    private final AppProperties props;

    public VerificationService(UserRepository userRepo, Mailer mailer, AppProperties props) {
        this.userRepo = userRepo;
        this.mailer = mailer;
        this.props = props;
    }

    /** Issues a token and emails the link. Called on registration. */
    @Transactional
    public String issueAndSend(User user) {
        String token = newToken();
        user.setVerificationToken(token);
        user.setVerificationExpiresAt(Instant.now().plus(TOKEN_TTL));
        user.setVerificationSentAt(Instant.now());
        userRepo.save(user);

        String link = props.publicWebUrl() + "/verify?token=" + token;
        mailer.send(user.getEmail(), "Confirm your ScrimMate email", """
                Hi %s,

                Confirm your email address to start joining games:

                %s

                This link expires in 48 hours. If you didn't create a ScrimMate
                account, you can ignore this — no account will be activated.

                — ScrimMate
                """.formatted(user.getDisplayName(), link));

        // Returned so the dev flow can surface it in the UI. Never returned to
        // the client when a real mailer is configured — see AuthService.
        return token;
    }

    /**
     * Confirms a token.
     *
     * <p>Deliberately idempotent-ish: verifying an already-verified account
     * succeeds quietly rather than erroring, because double-clicking a link in
     * an email client is normal behaviour and should not produce a scary page.
     */
    @Transactional
    public User verify(String token) {
        if (token == null || token.isBlank()) {
            throw ApiException.badRequest("Missing verification token");
        }

        Optional<User> found = userRepo.findByVerificationToken(token);
        if (found.isEmpty()) {
            throw ApiException.badRequest(
                    "That verification link isn't valid. It may already have been used — "
                  + "try signing in.");
        }

        User user = found.get();

        if (user.getVerificationExpiresAt() != null
                && user.getVerificationExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest(
                    "That link has expired. Sign in and we'll send you a fresh one.");
        }

        user.setEmailVerified(true);
        user.setVerificationToken(null);       // single use
        user.setVerificationExpiresAt(null);
        userRepo.save(user);

        log.info("Email verified for user {}", user.getId());
        return user;
    }

    @Transactional
    public void resend(Long userId) {
        User user = userRepo.findById(userId).orElseThrow(() -> ApiException.notFound("User"));

        if (user.isEmailVerified()) {
            throw ApiException.badRequest("Your email is already confirmed");
        }
        if (user.getVerificationResendCount() >= MAX_RESENDS) {
            throw ApiException.badRequest(
                    "Too many attempts. Get in touch if the email isn't arriving.");
        }
        if (user.getVerificationSentAt() != null
                && Duration.between(user.getVerificationSentAt(), Instant.now())
                        .compareTo(RESEND_COOLDOWN) < 0) {
            throw ApiException.badRequest("We just sent one — give it a couple of minutes.");
        }

        user.setVerificationResendCount(user.getVerificationResendCount() + 1);
        issueAndSend(user);
    }

    /**
     * The gate. Called before joining or hosting.
     *
     * <p>Google accounts skip it: Google already verified the address, and
     * asking someone to confirm an email they just proved they control is
     * friction with no security value.
     */
    public void requireVerified(User user) {
        if (user.isEmailVerified() || user.isGoogleAccount()) {
            return;
        }
        throw ApiException.forbidden(
                "Confirm your email address before joining or hosting a game. "
              + "Check your inbox, or request a new link from your profile.");
        }

    public boolean isDevMailMode() {
        return mailer.isDevMode();
    }

    /** 32 bytes of CSPRNG entropy, URL-safe. Not guessable, not enumerable. */
    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

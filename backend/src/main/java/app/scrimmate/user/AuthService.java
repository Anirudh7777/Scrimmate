package app.scrimmate.user;

import app.scrimmate.common.ApiException;
import app.scrimmate.security.JwtService;
import app.scrimmate.user.AuthDtos.*;
import app.scrimmate.waiver.WaiverService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepo;
    private final RefreshTokenRepository refreshRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final WaiverService waiverService;
    private final app.scrimmate.auth.VerificationService verificationService;
    private final app.scrimmate.auth.GoogleAuthService googleAuthService;

    public AuthService(UserRepository userRepo,
                       RefreshTokenRepository refreshRepo,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       WaiverService waiverService,
                       app.scrimmate.auth.VerificationService verificationService,
                       app.scrimmate.auth.GoogleAuthService googleAuthService) {
        this.userRepo = userRepo;
        this.refreshRepo = refreshRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.waiverService = waiverService;
        this.verificationService = verificationService;
        this.googleAuthService = googleAuthService;
    }

    @Transactional
    public TokenResponse register(RegisterRequest req, String ipAddress) {
        String email = req.email().trim().toLowerCase();

        if (userRepo.existsByEmailIgnoreCase(email)) {
            // Deliberately vague: enumerating registered emails is a privacy leak.
            throw ApiException.conflict("That email cannot be used to register");
        }

        int currentWaiver = waiverService.currentVersionNumber();
        if (req.acceptedWaiverVersion() != currentWaiver) {
            throw ApiException.badRequest(
                    "Please accept the current waiver (version " + currentWaiver + ")");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setDisplayName(req.displayName().trim());
        user.setHomeCity(req.homeCity());
        user.setRole(User.Role.USER);
        user.setWaiverVersionAccepted(currentWaiver);
        user.setWaiverAcceptedAt(Instant.now());
        user.setWaiverAcceptedIp(ipAddress);

        User saved = userRepo.save(user);
        log.info("Registered user id={}", saved.getId());

        /*
         * Tokens are issued immediately, before the email is confirmed. The
         * account is usable for browsing right away and only hits a wall at
         * the point of joining or hosting — see VerificationService.
         * requireVerified. Making signup a dead end until an email arrives is
         * the fastest way to lose someone who came from a link.
         */
        verificationService.issueAndSend(saved);

        return issueTokens(saved, currentWaiver);
    }

    /**
     * Sign in (or sign up) with Google.
     *
     * <p>Account linking is by Google's {@code sub} claim first, falling back
     * to email. The fallback is what lets someone who registered with a
     * password later sign in with Google on the same address and land in the
     * same account rather than a confusing duplicate — but it is only safe
     * because Google asserts the address is verified, which is checked before
     * the link is made.
     */
    @Transactional
    public TokenResponse signInWithGoogle(GoogleSignInRequest req, String ipAddress) {
        var identity = googleAuthService.verify(req.idToken());

        if (!identity.emailVerified()) {
            throw ApiException.unauthorized(
                    "That Google account's email isn't confirmed with Google yet");
        }

        int currentWaiver = waiverService.currentVersionNumber();

        // 1. Known Google identity.
        var bySubject = userRepo.findByGoogleSubject(identity.subject());
        if (bySubject.isPresent()) {
            User user = bySubject.get();
            requireActive(user);
            return issueTokens(user, currentWaiver);
        }

        // 2. Existing password account on the same (Google-verified) address.
        var byEmail = userRepo.findByEmailIgnoreCase(identity.email());
        if (byEmail.isPresent()) {
            User user = byEmail.get();
            requireActive(user);

            user.setGoogleSubject(identity.subject());
            user.setEmailVerified(true);
            // authProvider stays PASSWORD: they can still use their password,
            // and now Google as well. Flipping it would silently lock them out
            // of the credential they originally chose.
            if (user.getAvatarUrl() == null && identity.pictureUrl() != null) {
                user.setAvatarUrl(identity.pictureUrl());
            }
            userRepo.save(user);

            log.info("Linked Google identity to existing user id={}", user.getId());
            return issueTokens(user, currentWaiver);
        }

        // 3. Brand new account. The waiver still has to be accepted explicitly
        //    — signing in with Google is not consent to a liability waiver.
        if (req.acceptedWaiverVersion() == null || req.acceptedWaiverVersion() != currentWaiver) {
            throw ApiException.waiverRequired(
                    "Accept the current waiver (version " + currentWaiver + ") to finish signing up");
        }

        User user = new User();
        user.setEmail(identity.email());
        user.setPasswordHash(null);                      // no password on a Google-only account
        user.setDisplayName(identity.name());
        user.setAvatarUrl(identity.pictureUrl());
        user.setRole(User.Role.USER);
        user.setAuthProvider(User.AuthProvider.GOOGLE);
        user.setGoogleSubject(identity.subject());
        user.setEmailVerified(true);                     // Google already proved it
        user.setWaiverVersionAccepted(currentWaiver);
        user.setWaiverAcceptedAt(Instant.now());
        user.setWaiverAcceptedIp(ipAddress);

        User saved = userRepo.save(user);
        log.info("Registered user id={} via Google", saved.getId());

        return issueTokens(saved, currentWaiver);
    }

    private void requireActive(User user) {
        if (!user.isActive()) {
            throw ApiException.unauthorized("That account is no longer active");
        }
    }

    @Transactional
    public VerificationStatusResponse verifyEmail(String token) {
        User user = verificationService.verify(token);
        return new VerificationStatusResponse(true,
                "Email confirmed — you can join games now, " + user.getDisplayName() + ".",
                null);
    }

    @Transactional
    public VerificationStatusResponse resendVerification(Long userId) {
        verificationService.resend(userId);
        return new VerificationStatusResponse(false,
                verificationService.isDevMailMode()
                        ? "No mail server is configured, so the link was printed to the API logs."
                        : "Sent — check your inbox.",
                null);
    }

    public AuthConfigResponse authConfig() {
        return new AuthConfigResponse(
                googleAuthService.isEnabled(),
                googleAuthService.isEnabled() ? googleAuthService.clientId() : null,
                verificationService.isDevMailMode(),
                waiverService.currentVersionNumber());
    }

    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = userRepo.findByEmailIgnoreCase(req.email())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));

        /*
         * A Google-only account has no password hash. BCryptPasswordEncoder
         * returns false on a null hash rather than throwing, but relying on
         * that is fragile, and the resulting "invalid email or password" is
         * actively misleading to someone who has never set a password. Handle
         * it explicitly and tell them which button to press.
         */
        if (user.getPasswordHash() == null) {
            throw ApiException.unauthorized(
                    "That account signs in with Google — use the Google button instead.");
        }

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            // Same message as the not-found case, so timing aside we do not
            // confirm whether an account exists.
            throw ApiException.unauthorized("Invalid email or password");
        }

        if (!user.isActive()) {
            throw ApiException.forbidden("This account has been deactivated");
        }

        return issueTokens(user, waiverService.currentVersionNumber());
    }

    /**
     * Rotating refresh: the presented token is revoked and a new one issued.
     * If a revoked token is presented again, that is a replay — we revoke the
     * user's entire token family rather than just rejecting the request.
     */
    @Transactional
    public TokenResponse refresh(String rawRefreshToken) {
        String hash = jwtService.hashRefreshToken(rawRefreshToken);

        RefreshToken stored = refreshRepo.findByTokenHash(hash)
                .orElseThrow(() -> ApiException.unauthorized("Invalid refresh token"));

        if (stored.getRevokedAt() != null) {
            log.warn("Refresh token replay detected for user id={} — revoking all sessions",
                    stored.getUserId());
            refreshRepo.revokeAllForUser(stored.getUserId(), Instant.now());
            throw ApiException.unauthorized("Session expired, please sign in again");
        }

        if (stored.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.unauthorized("Session expired, please sign in again");
        }

        User user = userRepo.findById(stored.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> ApiException.unauthorized("Account unavailable"));

        stored.setRevokedAt(Instant.now());
        refreshRepo.save(stored);

        return issueTokens(user, waiverService.currentVersionNumber());
    }

    @Transactional
    public void logout(Long userId) {
        refreshRepo.revokeAllForUser(userId, Instant.now());
    }

    private TokenResponse issueTokens(User user, int currentWaiverVersion) {
        String accessToken = jwtService.generateAccessToken(user);
        String rawRefresh = jwtService.generateRefreshTokenValue();

        RefreshToken token = new RefreshToken();
        token.setUserId(user.getId());
        token.setTokenHash(jwtService.hashRefreshToken(rawRefresh));
        token.setExpiresAt(Instant.now().plus(jwtService.refreshTtl()));
        refreshRepo.save(token);

        return TokenResponse.of(
                accessToken,
                rawRefresh,
                jwtService.accessTtlSeconds(),
                UserResponse.from(user, currentWaiverVersion));
    }
}

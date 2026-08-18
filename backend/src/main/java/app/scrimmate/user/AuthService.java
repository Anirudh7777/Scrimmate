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

    public AuthService(UserRepository userRepo,
                       RefreshTokenRepository refreshRepo,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       WaiverService waiverService) {
        this.userRepo = userRepo;
        this.refreshRepo = refreshRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.waiverService = waiverService;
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

        return issueTokens(saved, currentWaiver);
    }

    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = userRepo.findByEmailIgnoreCase(req.email())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));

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

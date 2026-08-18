package app.scrimmate.security;

import app.scrimmate.config.AppProperties;
import app.scrimmate.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {

    private final SecretKey key;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        byte[] secretBytes = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException(
                    "app.jwt.secret must be at least 32 bytes for HS256. "
                  + "Generate one with: openssl rand -base64 48");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plus(Duration.ofMinutes(props.jwt().accessTtlMinutes()));

        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .issuer(props.jwt().issuer())
                .claim("email", user.getEmail())
                .claim("name", user.getDisplayName())
                .claim("role", user.getRole().name())
                .claim("waiver", user.getWaiverVersionAccepted())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(key)
                .compact();
    }

    /**
     * Refresh tokens are opaque random strings, not JWTs — they must be
     * revocable, and a self-contained JWT cannot be revoked before expiry.
     * We store only a SHA-256 hash, so a database leak does not hand an
     * attacker usable tokens.
     */
    public String generateRefreshTokenValue() {
        byte[] randomBytes = new byte[48];
        new java.security.SecureRandom().nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    public String hashRefreshToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public Optional<Claims> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(props.jwt().issuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.of(claims);
        } catch (JwtException | IllegalArgumentException e) {
            // Expired, tampered, wrong issuer, malformed — all mean "not authenticated".
            return Optional.empty();
        }
    }

    public Duration refreshTtl() {
        return Duration.ofDays(props.jwt().refreshTtlDays());
    }

    public long accessTtlSeconds() {
        return Duration.ofMinutes(props.jwt().accessTtlMinutes()).toSeconds();
    }
}

package app.scrimmate.auth;

import app.scrimmate.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Verifies a Google ID token and extracts the claims we trust.
 *
 * <h2>Why the tokeninfo endpoint</h2>
 *
 * The textbook approach is to fetch Google's JWKS and validate the JWT
 * signature locally — no network call on the hot path, and no dependency on
 * Google's endpoint staying up. That is the right choice at scale.
 *
 * <p>This uses Google's {@code tokeninfo} endpoint instead, which validates
 * the token server-side and returns the claims. The trade is one outbound
 * HTTPS call per sign-in in exchange for zero new dependencies and no key
 * rotation logic to get wrong. At the volume this app will ever see, a
 * few-hundred-millisecond call at login is invisible, and the failure mode of
 * a subtly wrong hand-rolled JWT validator is far worse than the latency.
 * Documented rather than hidden, because it is a real trade-off and the sort
 * of thing worth being able to defend.
 *
 * <h2>What is actually checked</h2>
 *
 * Google validating the signature is necessary but not sufficient. The
 * {@code aud} claim must match <i>our</i> client ID — a token minted for a
 * different application is perfectly valid and completely unacceptable here.
 * Skipping that check is the classic OAuth confused-deputy hole.
 */
@Service
public class GoogleAuthService {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);
    private static final String TOKENINFO = "https://oauth2.googleapis.com/tokeninfo?id_token=";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String clientId;

    public GoogleAuthService(@Value("${app.google.client-id:}") String clientId) {
        this.clientId = clientId;
    }

    /** Google sign-in is simply off when no client ID is configured. */
    public boolean isEnabled() {
        return clientId != null && !clientId.isBlank();
    }

    public String clientId() {
        return clientId;
    }

    public record GoogleIdentity(String subject, String email, boolean emailVerified,
                                 String name, String pictureUrl) {}

    public GoogleIdentity verify(String idToken) {
        if (!isEnabled()) {
            throw ApiException.badRequest("Google sign-in isn't configured on this server");
        }
        if (idToken == null || idToken.isBlank()) {
            throw ApiException.badRequest("Missing Google credential");
        }

        JsonNode claims = fetchClaims(idToken);

        // --- The checks that matter ------------------------------------

        String audience = claims.path("aud").asText("");
        if (!clientId.equals(audience)) {
            // Token was issued for a different app. Valid signature, wrong door.
            log.warn("Rejected Google token with aud={} (expected {})", audience, clientId);
            throw ApiException.unauthorized("That Google sign-in wasn't issued for this app");
        }

        String issuer = claims.path("iss").asText("");
        if (!issuer.equals("accounts.google.com") && !issuer.equals("https://accounts.google.com")) {
            throw ApiException.unauthorized("Unexpected token issuer");
        }

        // tokeninfo rejects expired tokens outright, but check anyway rather
        // than trusting a remote service to have done it.
        long expiresAt = claims.path("exp").asLong(0);
        if (expiresAt > 0 && expiresAt < System.currentTimeMillis() / 1000) {
            throw ApiException.unauthorized("That Google sign-in has expired — try again");
        }

        String subject = claims.path("sub").asText(null);
        String email = claims.path("email").asText(null);
        if (subject == null || email == null) {
            throw ApiException.unauthorized("Google didn't return an email for that account");
        }

        boolean emailVerified = claims.path("email_verified").asBoolean(false)
                || "true".equals(claims.path("email_verified").asText());

        return new GoogleIdentity(
                subject,
                email.toLowerCase(),
                emailVerified,
                claims.path("name").asText(email.split("@")[0]),
                claims.path("picture").asText(null));
    }

    private JsonNode fetchClaims(String idToken) {
        try {
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(TOKENINFO + URLEncoder.encode(idToken, StandardCharsets.UTF_8)))
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw ApiException.unauthorized("Google couldn't verify that sign-in");
            }
            return mapper.readTree(response.body());

        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Google token verification failed", e);
            throw ApiException.unauthorized("Couldn't reach Google to verify that sign-in");
        }
    }
}

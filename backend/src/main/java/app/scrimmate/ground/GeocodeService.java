package app.scrimmate.ground;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Optional;

/**
 * Address → coordinates, via OpenStreetMap's Nominatim.
 *
 * <p>Two things matter here. First, Nominatim's usage policy expects a real
 * User-Agent and no more than one request per second, so every lookup is cached
 * in our own table and repeated addresses never leave the building. Second —
 * and more importantly — <b>geocoding is a convenience, not a dependency</b>.
 * The submission flow lets the user drag a pin on the map, and those exact
 * coordinates are what we store. If Nominatim is down, blocked, or rate-limits
 * us, ground submission still works.
 */
@Service
public class GeocodeService {

    private static final Logger log = LoggerFactory.getLogger(GeocodeService.class);
    private static final String USER_AGENT = "ScrimMate/0.1 (portfolio project; contact via GitHub)";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final JdbcTemplate jdbc;

    /** Crude throttle so we honour the 1 req/sec policy. */
    private volatile long lastCallEpochMs = 0;

    public GeocodeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record GeocodeResult(double latitude, double longitude, String displayName) {}

    public Optional<GeocodeResult> geocode(String address) {
        if (address == null || address.isBlank()) {
            return Optional.empty();
        }
        String normalized = address.trim().toLowerCase();
        String hash = sha256(normalized);

        Optional<GeocodeResult> cached = readCache(hash);
        if (cached.isPresent()) {
            jdbc.update("UPDATE geocode_cache SET hit_count = hit_count + 1, "
                      + "last_used_at = now() WHERE query_hash = ?", hash);
            return cached;
        }

        Optional<GeocodeResult> fetched = callNominatim(normalized);
        fetched.ifPresent(r -> writeCache(hash, normalized, r));
        return fetched;
    }

    private Optional<GeocodeResult> readCache(String hash) {
        try {
            return jdbc.query(
                    "SELECT latitude, longitude, display_name FROM geocode_cache WHERE query_hash = ?",
                    rs -> rs.next()
                            ? Optional.of(new GeocodeResult(
                                    rs.getDouble("latitude"),
                                    rs.getDouble("longitude"),
                                    rs.getString("display_name")))
                            : Optional.empty(),
                    hash);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private void writeCache(String hash, String query, GeocodeResult result) {
        try {
            jdbc.update("""
                    INSERT INTO geocode_cache (query_hash, query_text, latitude, longitude, display_name)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (query_hash) DO NOTHING
                    """, hash, query, result.latitude(), result.longitude(), result.displayName());
        } catch (Exception e) {
            log.warn("Could not cache geocode result", e);
        }
    }

    private Optional<GeocodeResult> callNominatim(String address) {
        try {
            throttle();
            String url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q="
                    + URLEncoder.encode(address, StandardCharsets.UTF_8);

            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Nominatim returned {}", response.statusCode());
                return Optional.empty();
            }

            JsonNode arr = mapper.readTree(response.body());
            if (!arr.isArray() || arr.isEmpty()) {
                return Optional.empty();
            }
            JsonNode first = arr.get(0);
            return Optional.of(new GeocodeResult(
                    first.get("lat").asDouble(),
                    first.get("lon").asDouble(),
                    first.path("display_name").asText(null)));

        } catch (Exception e) {
            // Never fatal: the client supplies coordinates from the map pin.
            log.warn("Geocoding failed for '{}': {}", address, e.getMessage());
            return Optional.empty();
        }
    }

    private synchronized void throttle() throws InterruptedException {
        long since = System.currentTimeMillis() - lastCallEpochMs;
        if (since < 1100) {
            Thread.sleep(1100 - since);
        }
        lastCallEpochMs = System.currentTimeMillis();
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

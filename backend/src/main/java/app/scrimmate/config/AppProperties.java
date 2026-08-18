package app.scrimmate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration. Beats scattering @Value annotations across the codebase
 * and gives us fail-fast startup when something is missing.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Moderation moderation) {

    public record Jwt(
            String secret,
            long accessTtlMinutes,
            long refreshTtlDays,
            String issuer
    ) {}

    public record Cors(String allowedOrigins) {
        public String[] originArray() {
            return allowedOrigins.split("\\s*,\\s*");
        }
    }

    public record Moderation(
            double duplicateGroundRadiusMetres,
            double sportSimilarityThreshold
    ) {}
}

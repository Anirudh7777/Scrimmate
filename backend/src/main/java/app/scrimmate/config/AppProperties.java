package app.scrimmate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration. Beats scattering @Value annotations across the codebase
 * and gives us fail-fast startup when something is missing.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Cors cors,
        Moderation moderation,
        Waitlist waitlist,
        /**
         * Where the browser reaches the frontend. Used to build links that
         * leave the application — verification emails, mainly — which cannot
         * be relative and cannot be derived from the request, since a request
         * arriving through a proxy reports the proxy's host rather than the
         * one the user typed.
         */
        String publicWebUrl
) {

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

    /**
     * Waitlist ordering. See
     * {@code EventParticipantRepository#findWaitlistByPriority} for why an
     * aging term exists at all — briefly, ranking purely by reliability starves
     * the people who most need games to rebuild their score.
     */
    public record Waitlist(
            /** Priority points earned per hour spent waiting. */
            double agingPointsPerHour,
            /** Ceiling on the aging bonus, so waiting can never trump everything. */
            double agingMaxPoints
    ) {}
}

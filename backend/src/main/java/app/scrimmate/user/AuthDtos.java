package app.scrimmate.user;

import jakarta.validation.constraints.*;

import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255)
            String email,

            @NotBlank
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
            String password,

            @NotBlank @Size(min = 2, max = 100)
            String displayName,

            @Size(max = 120)
            String homeCity,

            /*
             * The waiver is an explicit, unchecked-by-default box on the client.
             * We require the version number rather than a boolean so the record
             * says WHAT was agreed to, not just that something was.
             */
            @NotNull(message = "You must accept the liability waiver to create an account")
            Integer acceptedWaiverVersion,

            @AssertTrue(message = "You must confirm you are 18 or older")
            Boolean confirmedAdult
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record TokenResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresInSeconds,
            UserResponse user
    ) {
        public static TokenResponse of(String access, String refresh, long ttl, UserResponse user) {
            return new TokenResponse(access, refresh, "Bearer", ttl, user);
        }
    }

    public record UserResponse(
            Long id,
            String email,
            String displayName,
            String avatarUrl,
            String role,
            String homeCity,
            Integer waiverVersionAccepted,
            Instant waiverAcceptedAt,
            boolean waiverUpToDate,
            boolean emailVerified,
            String authProvider,
            int reliabilityScore,
            String reliabilityBand,
            int gamesAttended
    ) {
        public static UserResponse from(User u, int currentWaiverVersion) {
            return new UserResponse(
                    u.getId(),
                    u.getEmail(),
                    u.getDisplayName(),
                    u.getAvatarUrl(),
                    u.getRole().name(),
                    u.getHomeCity(),
                    u.getWaiverVersionAccepted(),
                    u.getWaiverAcceptedAt(),
                    u.hasAcceptedWaiver(currentWaiverVersion),
                    // A Google account's address is already proven, so it
                    // counts as verified without a second confirmation step.
                    u.isEmailVerified() || u.isGoogleAccount(),
                    u.getAuthProvider().name(),
                    u.getReliabilityScore(),
                    app.scrimmate.reliability.ReliabilityService.band(u.getReliabilityScore()),
                    u.getGamesAttended()
            );
        }
    }

    /** Sign in with a Google ID token obtained by the browser. */
    public record GoogleSignInRequest(
            @NotBlank String idToken,
            /*
             * Only consulted when this Google identity has no local account
             * yet. An existing user has already accepted the waiver, and
             * silently re-accepting on their behalf would defeat the point of
             * recording who accepted what and when.
             */
            Integer acceptedWaiverVersion
    ) {}

    /** What the login page needs to decide whether to draw the Google button. */
    public record AuthConfigResponse(
            boolean googleEnabled,
            String googleClientId,
            boolean devMailMode,
            int currentWaiverVersion
    ) {}

    public record VerificationStatusResponse(
            boolean verified,
            String message,
            /**
             * Populated only when mail is being logged rather than sent, so the
             * dev flow doesn't require an inbox. Never set in production.
             */
            String devVerificationLink
    ) {}
}

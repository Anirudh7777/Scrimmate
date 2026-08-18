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
            boolean waiverUpToDate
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
                    u.hasAcceptedWaiver(currentWaiverVersion)
            );
        }
    }
}

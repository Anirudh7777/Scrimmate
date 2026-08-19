package app.scrimmate.event;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class EventDtos {

    private EventDtos() {}

    public record ParticipantResponse(
            Long userId,
            String displayName,
            String avatarUrl,
            String status,
            Integer position,
            Instant joinedAt,
            boolean isHost,
            /**
             * Shown so you can see who you're actually turning up to play
             * with. Visible rather than hidden because a trust signal nobody
             * can see does no work.
             */
            int reliabilityScore
    ) {}

    public record EventResponse(
            Long id,
            String title,
            Long sportId,
            String sportName,
            Long sportFormatId,
            String formatName,
            Long groundId,
            String groundName,
            String groundCity,
            double groundLatitude,
            double groundLongitude,
            Double distanceMetres,
            Long hostUserId,
            String hostName,
            Instant startsAt,
            Instant endsAt,
            int capacity,
            int minPlayers,
            int joinedCount,
            int waitlistCount,
            int spotsLeft,
            String skillLevel,
            BigDecimal costPerHead,
            String currency,
            String notes,
            String status,
            String cancelledReason,
            /* Viewer-relative fields — null when nobody is signed in. */
            String myStatus,
            boolean isHost,
            List<ParticipantResponse> participants
    ) {}

    public record CreateEventRequest(
            @NotBlank @Size(min = 3, max = 160)
            String title,

            @NotNull Long sportId,

            Long sportFormatId,

            @NotNull Long groundId,

            @NotNull @Future(message = "The start time must be in the future")
            Instant startsAt,

            @NotNull Instant endsAt,

            @NotNull @Min(2) @Max(100)
            Integer capacity,

            @Min(2) @Max(100)
            Integer minPlayers,

            @Pattern(regexp = "BEGINNER|INTERMEDIATE|ADVANCED|ALL_WELCOME")
            String skillLevel,

            @DecimalMin("0.0") @DecimalMax("10000.0")
            BigDecimal costPerHead,

            @Pattern(regexp = "[A-Z]{3}")
            String currency,

            @Size(max = 2000)
            String notes
    ) {}

    public record UpdateEventRequest(
            @Size(min = 3, max = 160) String title,
            Instant startsAt,
            Instant endsAt,
            @Min(2) @Max(100) Integer capacity,
            @Pattern(regexp = "BEGINNER|INTERMEDIATE|ADVANCED|ALL_WELCOME") String skillLevel,
            @DecimalMin("0.0") BigDecimal costPerHead,
            @Size(max = 2000) String notes
    ) {}

    public record CancelEventRequest(@Size(max = 500) String reason) {}

    /** Distinguishes a confirmed spot from a waitlist place. */
    public record JoinResult(
            String status,        // JOINED | WAITLISTED
            Integer waitlistPosition,
            String message,
            EventResponse event
    ) {}

    public record RemoveParticipantRequest(@NotNull Long userId, @Size(max = 300) String reason) {}

    // --- Attendance & reliability --------------------------------------

    public record AttendanceEntry(
            @NotNull Long userId,
            @Pattern(regexp = "ATTENDED|NO_SHOW|EXCUSED",
                     message = "Mark someone attended, a no-show, or excused")
            String attendance
    ) {}

    public record MarkAttendanceRequest(
            @NotEmpty @jakarta.validation.Valid List<AttendanceEntry> entries
    ) {}

    public record AttendanceRow(
            Long userId,
            String displayName,
            String avatarUrl,
            String attendance,
            int reliabilityScore,
            boolean isHost
    ) {}
}

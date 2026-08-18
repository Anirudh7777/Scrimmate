package app.scrimmate.sport;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class SportDtos {

    private SportDtos() {}

    public record FormatResponse(
            Long id,
            String name,
            Integer playersPerSide,
            int totalPlayers,
            boolean isDefault
    ) {
        public static FormatResponse from(SportFormat f) {
            return new FormatResponse(f.getId(), f.getName(), f.getPlayersPerSide(),
                    f.getTotalPlayers(), f.isDefaultFormat());
        }
    }

    public record SportResponse(
            Long id,
            String name,
            String slug,
            String iconKey,
            String category,
            int defaultMinPlayers,
            int defaultMaxPlayers,
            int typicalDurationMinutes,
            String status,
            boolean isSeeded,
            int eventCount,
            List<FormatResponse> formats
    ) {
        public static SportResponse from(Sport s, List<SportFormat> formats) {
            return new SportResponse(
                    s.getId(), s.getName(), s.getSlug(), s.getIconKey(),
                    s.getCategory().name(), s.getDefaultMinPlayers(), s.getDefaultMaxPlayers(),
                    s.getTypicalDurationMinutes(), s.getStatus().name(), s.isSeeded(),
                    s.getEventCount(),
                    formats.stream().map(FormatResponse::from).toList());
        }
    }

    public record CreateSportRequest(
            @NotBlank @Size(min = 2, max = 80)
            String name,

            @Pattern(regexp = "RACQUET|TEAM_BALL|BAT_AND_BALL|OTHER",
                     message = "category must be one of RACQUET, TEAM_BALL, BAT_AND_BALL, OTHER")
            String category,

            @Min(1) @Max(100)
            Integer defaultMinPlayers,

            @Min(2) @Max(100)
            Integer defaultMaxPlayers,

            @Min(10) @Max(600)
            Integer typicalDurationMinutes
    ) {}

    /**
     * Deliberately distinguishes three outcomes so the client can react well:
     * an exact/alias hit is silent success, a fuzzy hit warns but proceeds,
     * and a clean submission just goes to the queue.
     */
    public record SubmitSportResult(
            String outcome,          // RESOLVED_EXISTING | CREATED_PENDING
            SportResponse sport,
            String message,
            List<SimilarSport> possibleDuplicates
    ) {}

    public record SimilarSport(Long id, String name, String slug, double similarity) {}

    public record CreateFormatRequest(
            @NotBlank @Size(min = 1, max = 60) String name,
            @Min(1) @Max(50) Integer playersPerSide,
            @NotNull @Min(2) @Max(100) Integer totalPlayers
    ) {}

    // --- Admin ---

    public record PendingSportResponse(
            Long id,
            String name,
            String slug,
            String category,
            int defaultMinPlayers,
            int defaultMaxPlayers,
            int typicalDurationMinutes,
            Long submittedByUserId,
            String submittedByName,
            Instant createdAt,
            List<SimilarSport> possibleDuplicates
    ) {}

    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {}

    public record MergeRequest(
            @NotNull Long targetSportId,
            @Size(max = 500) String reason
    ) {}

    public record MergeResult(
            Long mergedSportId,
            Long targetSportId,
            String aliasCreated,
            int eventsRepointed,
            int userSportsRepointed,
            int formatsRepointed
    ) {}
}

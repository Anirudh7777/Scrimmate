package app.scrimmate.reliability;

import java.time.Instant;

public final class ReliabilityDtos {

    private ReliabilityDtos() {}

    public record ReliabilityResponse(
            int score,
            String band,
            int gamesAttended,
            int noShows,
            int lateCancels,
            /** Shown for transparency precisely because it costs nothing. */
            int earlyCancels,
            int totalCounted,
            String explanation,
            Instant updatedAt
    ) {}

    /**
     * How the score is calculated, served to the UI so the rules can be read
     * rather than guessed at. A score that decides who gets a game and can't be
     * inspected is one people will assume is rigged.
     */
    public record ScoringRulesResponse(
            int startingScore,
            String startingScoreNote,
            int lateCancelHours,
            java.util.List<RuleLine> rules,
            String waitlistNote
    ) {}

    public record RuleLine(String action, String effect, String detail) {}
}

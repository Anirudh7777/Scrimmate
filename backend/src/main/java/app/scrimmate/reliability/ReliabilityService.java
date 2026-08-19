package app.scrimmate.reliability;

import app.scrimmate.event.Event;
import app.scrimmate.event.EventParticipant;
import app.scrimmate.event.EventParticipantRepository;
import app.scrimmate.user.User;
import app.scrimmate.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Turns attendance history into a 0–100 reliability score.
 *
 * <h2>Why not just attended / committed</h2>
 *
 * A raw percentage is badly behaved at low sample sizes. A player who has
 * turned up once has a perfect 100% and outranks someone who has turned up 47
 * times out of 50 — which is obviously wrong, and in a system where the score
 * decides who gets off a waitlist, actively unfair. Worse, a single no-show on
 * a new account produces 0%, which is close to unrecoverable and reads as
 * punitive to exactly the newcomers you want to keep.
 *
 * <p>So the score is a <b>Bayesian estimate</b>: every player starts with a
 * few phantom games at a middling rate, and real results pull the estimate
 * away from that prior as evidence accumulates.
 *
 * <pre>
 *   score = (attended + PRIOR_WEIGHT × PRIOR_RATE) / (commitments + PRIOR_WEIGHT)
 * </pre>
 *
 * With {@code PRIOR_RATE = 0.80} and {@code PRIOR_WEIGHT = 4}:
 *
 * <pre>
 *   brand new account ................ 80    (trusted enough to get games)
 *   1 attended, 0 missed ............. 84    (rewarded, not crowned)
 *   0 attended, 1 no-show ............ 64    (stung, not exiled)
 *   10 attended, 0 missed ............ 94
 *   47 attended, 3 no-shows .......... 89    (a long good record absorbs a bad day)
 *   0 attended, 5 no-shows ........... 36    (a real pattern, clearly shown)
 * </pre>
 *
 * The curve is deliberately steep early and flat late: your first few games
 * move the number a lot, your fiftieth barely moves it. That matches how trust
 * actually works, and it means one bad week cannot erase a year of showing up.
 *
 * <h2>What counts against you</h2>
 *
 * Only <b>no-shows</b> and <b>late cancellations</b>. Cancelling early is free,
 * and that is a deliberate product decision rather than leniency: the whole
 * point of a waitlist is that a freed slot gets refilled, and a system that
 * penalises all cancellation teaches people to stay silently signed up for
 * games they know they will miss. That is strictly worse for everyone than an
 * honest cancellation two days out. Punish the behaviour that wastes a slot,
 * not the behaviour that releases one.
 *
 * <p>A late cancellation counts as a half-miss — it did waste the slot, but the
 * person told you, which is worth something.
 */
@Service
public class ReliabilityService {

    private static final Logger log = LoggerFactory.getLogger(ReliabilityService.class);

    /** Where a brand-new account starts: trusted, but not maximally. */
    public static final double PRIOR_RATE = 0.80;

    /**
     * How many phantom games the prior is worth. Higher = more evidence needed
     * to move the score. Four is tuned so roughly ten real games dominate.
     */
    public static final double PRIOR_WEIGHT = 4.0;

    /** A late cancellation is half a miss — it wasted the slot, but honestly. */
    public static final double LATE_CANCEL_WEIGHT = 0.5;

    /** Cancel with more notice than this and it costs you nothing at all. */
    public static final Duration LATE_CANCEL_THRESHOLD = Duration.ofHours(12);

    private final UserRepository userRepo;
    private final EventParticipantRepository participantRepo;

    public ReliabilityService(UserRepository userRepo,
                              EventParticipantRepository participantRepo) {
        this.userRepo = userRepo;
        this.participantRepo = participantRepo;
    }

    // ------------------------------------------------------------------
    // The formula
    // ------------------------------------------------------------------

    /**
     * Pure function — no database, no clock. Everything about the score that
     * is worth arguing over lives in these four lines, which is exactly why
     * they are testable in isolation.
     */
    public static int computeScore(int attended, int noShows, int lateCancels) {
        double misses = noShows + (lateCancels * LATE_CANCEL_WEIGHT);
        double commitments = attended + misses;

        double estimate = (attended + PRIOR_WEIGHT * PRIOR_RATE)
                        / (commitments + PRIOR_WEIGHT);

        return (int) Math.round(Math.max(0.0, Math.min(1.0, estimate)) * 100);
    }

    /** Human-readable band, used for UI copy and for grouping in explanations. */
    public static String band(int score) {
        if (score >= 90) return "Excellent";
        if (score >= 80) return "Good";
        if (score >= 65) return "Mixed";
        if (score >= 45) return "Poor";
        return "Unreliable";
    }

    /**
     * How many consecutive attended games it would take to climb back to a
     * target score. Shown to people below par so the number feels like
     * something they can fix rather than a permanent mark.
     */
    public static int gamesToReach(int attended, int noShows, int lateCancels, int target) {
        for (int extra = 1; extra <= 100; extra++) {
            if (computeScore(attended + extra, noShows, lateCancels) >= target) {
                return extra;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // Applying outcomes
    // ------------------------------------------------------------------

    @Transactional
    public void recordAttendance(Long userId, EventParticipant.Attendance outcome) {
        User user = userRepo.findById(userId).orElse(null);
        if (user == null) {
            return;
        }

        switch (outcome) {
            case ATTENDED -> user.setGamesAttended(user.getGamesAttended() + 1);
            case NO_SHOW -> user.setGamesNoShow(user.getGamesNoShow() + 1);
            case LATE_CANCEL -> user.setGamesLateCancel(user.getGamesLateCancel() + 1);
            case EARLY_CANCEL -> user.setGamesEarlyCancel(user.getGamesEarlyCancel() + 1);
            // PENDING and EXCUSED never move the score.
            default -> { return; }
        }

        applyScore(user);
        userRepo.save(user);
    }

    private void applyScore(User user) {
        int score = computeScore(
                user.getGamesAttended(), user.getGamesNoShow(), user.getGamesLateCancel());
        user.setReliabilityScore(score);
        user.setReliabilityUpdatedAt(Instant.now());
    }

    /**
     * Classifies a withdrawal by how much notice was given.
     *
     * <p>Note this is the <i>only</i> place the 12-hour line is drawn, so the
     * threshold can be tuned in one spot rather than hunted through the join
     * and leave paths.
     */
    public EventParticipant.Attendance classifyCancellation(Event event, Instant now) {
        Duration notice = Duration.between(now, event.getStartsAt());
        if (notice.isNegative()) {
            // Walking away after kick-off is a no-show wearing a polite hat.
            return EventParticipant.Attendance.NO_SHOW;
        }
        return notice.compareTo(LATE_CANCEL_THRESHOLD) < 0
                ? EventParticipant.Attendance.LATE_CANCEL
                : EventParticipant.Attendance.EARLY_CANCEL;
    }

    /**
     * Rebuilds a user's counters from their actual participation rows.
     *
     * <p>The counters on {@code users} are a denormalised cache so waitlist
     * ordering doesn't aggregate history on every read. Caches drift; this is
     * the repair. Exposed to admins and used by tests.
     */
    @Transactional
    public ReliabilityDtos.ReliabilityResponse recalculate(Long userId) {
        User user = userRepo.findById(userId).orElseThrow();

        List<EventParticipant> history = participantRepo.findByUserId(userId);

        int attended = 0;
        int noShow = 0;
        int lateCancel = 0;
        int earlyCancel = 0;

        for (EventParticipant p : history) {
            switch (p.getAttendance()) {
                case ATTENDED -> attended++;
                case NO_SHOW -> noShow++;
                case LATE_CANCEL -> lateCancel++;
                case EARLY_CANCEL -> earlyCancel++;
                default -> { }
            }
        }

        user.setGamesAttended(attended);
        user.setGamesNoShow(noShow);
        user.setGamesLateCancel(lateCancel);
        user.setGamesEarlyCancel(earlyCancel);
        applyScore(user);
        userRepo.save(user);

        log.info("Recalculated reliability for user {}: {} ({}A/{}N/{}L)",
                userId, user.getReliabilityScore(), attended, noShow, lateCancel);

        return describe(user);
    }

    @Transactional(readOnly = true)
    public ReliabilityDtos.ReliabilityResponse describe(Long userId) {
        return describe(userRepo.findById(userId).orElseThrow());
    }

    public ReliabilityDtos.ReliabilityResponse describe(User user) {
        int score = user.getReliabilityScore();
        int attended = user.getGamesAttended();
        int noShow = user.getGamesNoShow();
        int lateCancel = user.getGamesLateCancel();
        int total = attended + noShow + lateCancel;

        String explanation;
        if (total == 0) {
            explanation = "You're new — everyone starts at " + (int) (PRIOR_RATE * 100)
                    + ". Turn up to a few games and this climbs.";
        } else if (score >= 90) {
            explanation = "You show up. You'll be near the front of any waitlist.";
        } else if (score >= 80) {
            explanation = "Solid record. A few more games and you'll be in the top band.";
        } else {
            int needed = gamesToReach(attended, noShow, lateCancel, 80);
            explanation = needed > 0
                    ? "Attend " + needed + " more " + (needed == 1 ? "game" : "games")
                      + " in a row to get back above 80."
                    : "Keep attending to rebuild this.";
        }

        return new ReliabilityDtos.ReliabilityResponse(
                score, band(score), attended, noShow, lateCancel,
                user.getGamesEarlyCancel(), total, explanation,
                user.getReliabilityUpdatedAt());
    }
}

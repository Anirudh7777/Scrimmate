package app.scrimmate.reliability;

import app.scrimmate.config.AppProperties;
import app.scrimmate.reliability.ReliabilityDtos.*;
import app.scrimmate.security.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reliability")
@Tag(name = "Reliability", description = "Attendance record and how it affects waitlist priority")
public class ReliabilityController {

    private final ReliabilityService reliabilityService;
    private final AppProperties props;

    public ReliabilityController(ReliabilityService reliabilityService, AppProperties props) {
        this.reliabilityService = reliabilityService;
        this.props = props;
    }

    @GetMapping("/me")
    @Operation(summary = "Your reliability score, with a plain-language explanation")
    public ReliabilityResponse me(@AuthenticationPrincipal AppUserPrincipal principal) {
        return reliabilityService.describe(principal.getUserId());
    }

    @PostMapping("/me/recalculate")
    @Operation(summary = "Rebuild your score from your actual attendance history",
               description = "The counters are a denormalised cache; this repairs drift.")
    public ReliabilityResponse recalculate(@AuthenticationPrincipal AppUserPrincipal principal) {
        return reliabilityService.recalculate(principal.getUserId());
    }

    @GetMapping("/rules")
    @Operation(summary = "How the score works",
               description = "Served rather than hardcoded in the UI so the rules can't drift "
                           + "out of sync with the implementation.")
    public ScoringRulesResponse rules() {
        int hours = (int) ReliabilityService.LATE_CANCEL_THRESHOLD.toHours();

        return new ScoringRulesResponse(
                (int) (ReliabilityService.PRIOR_RATE * 100),
                "Everyone starts here. It isn't a penalty — it's a starting position "
              + "that a few games will move.",
                hours,
                List.of(
                        new RuleLine("Turn up", "Score goes up",
                                "The biggest gains are in your first few games; after that "
                              + "each one moves the number less."),
                        new RuleLine("Cancel more than " + hours + "h ahead", "No effect at all",
                                "Cancelling early is what lets someone on the waitlist take "
                              + "your place, so it costs you nothing. Do it."),
                        new RuleLine("Cancel within " + hours + "h", "Counts as half a miss",
                                "Too late to refill the slot — but you told people, which counts."),
                        new RuleLine("Don't turn up", "Counts as a full miss",
                                "The only heavily penalised outcome. Someone else could have played."),
                        new RuleLine("Host doesn't mark attendance", "No effect at all",
                                "Nobody is penalised because a host forgot.")
                ),
                "Hosts can rank their waitlist by reliability. When they do, a higher score "
              + "moves you up — but time spent waiting also earns priority, up to "
              + (int) props.waitlist().agingMaxPoints() + " points, so a lower score never "
              + "means being stuck behind the regulars forever."
        );
    }
}

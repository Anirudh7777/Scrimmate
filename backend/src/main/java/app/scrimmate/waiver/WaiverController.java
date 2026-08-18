package app.scrimmate.waiver;

import app.scrimmate.security.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/waiver")
@Tag(name = "Waiver", description = "Versioned liability waiver")
public class WaiverController {

    private final WaiverService waiverService;

    public WaiverController(WaiverService waiverService) {
        this.waiverService = waiverService;
    }

    public record WaiverResponse(int version, String bodyMarkdown, Instant effectiveFrom) {}
    public record AcceptRequest(@NotNull Integer version) {}
    public record AcceptResponse(int acceptedVersion, Instant acceptedAt) {}

    @GetMapping("/current")
    @Operation(summary = "Fetch the current waiver text (public — shown at sign-up)")
    public WaiverResponse current() {
        WaiverVersion w = waiverService.currentWaiver();
        return new WaiverResponse(w.getVersion(), w.getBodyMarkdown(), w.getEffectiveFrom());
    }

    @PostMapping("/accept")
    @Operation(summary = "Accept the current waiver (used when a new version is published)")
    public ResponseEntity<AcceptResponse> accept(@AuthenticationPrincipal AppUserPrincipal principal,
                                                  @RequestBody AcceptRequest request,
                                                  HttpServletRequest httpRequest) {
        waiverService.accept(principal.getUserId(), request.version(), clientIp(httpRequest));
        return ResponseEntity.ok(new AcceptResponse(request.version(), Instant.now()));
    }

    /** Honours X-Forwarded-For, since we sit behind a proxy in production. */
    public static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

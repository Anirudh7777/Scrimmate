package app.scrimmate.sport;

import app.scrimmate.security.AppUserPrincipal;
import app.scrimmate.sport.SportDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sports")
@Tag(name = "Sports", description = "The sports catalog — seeded, community-extensible")
public class SportController {

    private final SportService sportService;

    public SportController(SportService sportService) {
        this.sportService = sportService;
    }

    @GetMapping
    @Operation(summary = "Approved sports, plus your own pending submissions")
    public List<SportResponse> list(@AuthenticationPrincipal AppUserPrincipal principal) {
        return sportService.listVisibleTo(principal == null ? null : principal.getUserId());
    }

    @GetMapping("/popular")
    @Operation(summary = "Sports ordered by how much they are actually played near a point")
    public List<SportResponse> popular(@RequestParam double lat,
                                        @RequestParam double lng,
                                        @RequestParam(defaultValue = "25") double radiusKm) {
        return sportService.listPopularNear(lat, lng, radiusKm);
    }

    @GetMapping("/{id}/formats")
    @Operation(summary = "Play formats for a sport (drives the capacity auto-fill)")
    public List<FormatResponse> formats(@PathVariable Long id) {
        return sportService.formatsFor(id);
    }

    @PostMapping
    @Operation(summary = "Propose a new sport",
               description = "Resolves silently to an existing sport if the name is a known "
                           + "variant or alias. Otherwise creates a PENDING sport that you can "
                           + "use immediately, and that appears in everyone's filters once "
                           + "a moderator approves it.")
    public ResponseEntity<SubmitSportResult> submit(
            @Valid @RequestBody CreateSportRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {

        SubmitSportResult result = sportService.submit(request, principal.getUserId());
        HttpStatus status = "CREATED_PENDING".equals(result.outcome())
                ? HttpStatus.CREATED
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(result);
    }

    @PostMapping("/{id}/formats")
    @Operation(summary = "Add a missing play format to a sport (e.g. 9-a-side)")
    public ResponseEntity<FormatResponse> addFormat(
            @PathVariable Long id,
            @Valid @RequestBody CreateFormatRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sportService.addFormat(id, request, principal.getUserId()));
    }
}

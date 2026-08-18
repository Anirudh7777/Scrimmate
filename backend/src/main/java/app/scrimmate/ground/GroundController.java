package app.scrimmate.ground;

import app.scrimmate.ground.GroundDtos.*;
import app.scrimmate.security.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/grounds")
@Tag(name = "Grounds", description = "Community-scouted venues, moderated before they appear")
public class GroundController {

    private final GroundService groundService;

    public GroundController(GroundService groundService) {
        this.groundService = groundService;
    }

    @GetMapping
    @Operation(summary = "Approved grounds near a point, sorted by real distance")
    public List<GroundResponse> nearby(@RequestParam double lat,
                                        @RequestParam double lng,
                                        @RequestParam(defaultValue = "25") double radiusKm,
                                        @RequestParam(required = false) Long sportId) {
        return groundService.nearby(lat, lng, radiusKm, sportId);
    }

    @GetMapping("/mine")
    @Operation(summary = "Grounds you submitted, with their review status")
    public List<GroundResponse> mine(@AuthenticationPrincipal AppUserPrincipal principal) {
        return groundService.mySubmissions(principal.getUserId());
    }

    @GetMapping("/{id}")
    @Operation(summary = "A single ground")
    public GroundResponse byId(@PathVariable Long id,
                                @RequestParam(required = false) Double lat,
                                @RequestParam(required = false) Double lng) {
        return groundService.byId(id, lat, lng);
    }

    @PostMapping
    @Operation(summary = "Submit a new ground for review",
               description = "Runs a PostGIS proximity check against approved grounds and flags "
                           + "possible duplicates for the moderator. Coordinates from the map pin "
                           + "take precedence over geocoding the address.")
    public ResponseEntity<SubmitGroundResult> submit(
            @Valid @RequestBody CreateGroundRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groundService.submit(request, principal.getUserId()));
    }
}

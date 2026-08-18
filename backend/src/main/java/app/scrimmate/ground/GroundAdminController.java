package app.scrimmate.ground;

import app.scrimmate.ground.GroundDtos.*;
import app.scrimmate.security.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/grounds")
@Tag(name = "Admin: Grounds", description = "Moderation queue for submitted venues")
public class GroundAdminController {

    private final GroundAdminService adminService;

    public GroundAdminController(GroundAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/pending")
    @Operation(summary = "Grounds awaiting review, each with nearby-duplicate warnings")
    public List<PendingGroundResponse> pending() {
        return adminService.pendingQueue();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a ground — it can now be searched and host events")
    public GroundResponse approve(@PathVariable Long id,
                                   @AuthenticationPrincipal AppUserPrincipal admin) {
        return adminService.approve(id, admin.getUserId());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a ground, with a reason shown to the submitter")
    public GroundResponse reject(@PathVariable Long id,
                                  @Valid @RequestBody RejectGroundRequest request,
                                  @AuthenticationPrincipal AppUserPrincipal admin) {
        return adminService.reject(id, request.reason(), admin.getUserId());
    }
}

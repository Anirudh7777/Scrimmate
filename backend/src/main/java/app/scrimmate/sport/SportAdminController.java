package app.scrimmate.sport;

import app.scrimmate.security.AppUserPrincipal;
import app.scrimmate.sport.SportDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/sports")
@Tag(name = "Admin: Sports", description = "Moderation queue for community-submitted sports")
public class SportAdminController {

    private final SportAdminService adminService;

    public SportAdminController(SportAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/pending")
    @Operation(summary = "Review queue, each entry scored against the approved catalog")
    public List<PendingSportResponse> pending() {
        return adminService.pendingQueue();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a sport — it now appears in everyone's filters")
    public SportResponse approve(@PathVariable Long id,
                                  @AuthenticationPrincipal AppUserPrincipal admin) {
        return adminService.approve(id, admin.getUserId());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a sport, with a reason shown to the submitter")
    public SportResponse reject(@PathVariable Long id,
                                 @Valid @RequestBody RejectRequest request,
                                 @AuthenticationPrincipal AppUserPrincipal admin) {
        return adminService.reject(id, request.reason(), admin.getUserId());
    }

    @PostMapping("/{id}/merge")
    @Operation(summary = "Fold a duplicate into its canonical sport",
               description = "Repoints every event and user preference, writes an alias so the "
                           + "same mistake resolves silently next time, and keeps the old row "
                           + "marked MERGED so existing links still work. This is the action "
                           + "that keeps the catalog clean over time.")
    public MergeResult merge(@PathVariable Long id,
                              @Valid @RequestBody MergeRequest request,
                              @AuthenticationPrincipal AppUserPrincipal admin) {
        return adminService.merge(id, request, admin.getUserId());
    }
}

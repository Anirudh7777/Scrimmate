package app.scrimmate.ground;

import app.scrimmate.admin.AuditService;
import app.scrimmate.common.ApiException;
import app.scrimmate.config.AppProperties;
import app.scrimmate.ground.GroundDtos.*;
import app.scrimmate.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GroundAdminService {

    private static final Logger log = LoggerFactory.getLogger(GroundAdminService.class);

    private final GroundRepository groundRepo;
    private final GroundService groundService;
    private final UserRepository userRepo;
    private final AuditService auditService;
    private final AppProperties props;

    public GroundAdminService(GroundRepository groundRepo,
                              GroundService groundService,
                              UserRepository userRepo,
                              AuditService auditService,
                              AppProperties props) {
        this.groundRepo = groundRepo;
        this.groundService = groundService;
        this.userRepo = userRepo;
        this.auditService = auditService;
        this.props = props;
    }

    /**
     * The review queue. Each pending ground is re-checked against approved
     * grounds at read time so the moderator sees "possible duplicate of X,
     * 22m away" rather than a bare name and a map pin.
     */
    @Transactional(readOnly = true)
    public List<PendingGroundResponse> pendingQueue() {
        double radius = props.moderation().duplicateGroundRadiusMetres();

        return groundRepo.findByStatusOrderByCreatedAtAsc(Ground.Status.PENDING).stream()
                .map(g -> {
                    List<NearbyGround> duplicates = groundRepo
                            .findApprovedWithin(g.latitude(), g.longitude(), radius).stream()
                            .filter(other -> !other.getId().equals(g.getId()))
                            .map(other -> new NearbyGround(
                                    other.getId(), other.getName(),
                                    GroundService.round1(Optional.ofNullable(
                                            groundRepo.distanceMetres(
                                                    other.getId(), g.latitude(), g.longitude()))
                                            .orElse(0.0))))
                            .toList();

                    String submitter = g.getSubmittedByUserId() == null ? null
                            : userRepo.findById(g.getSubmittedByUserId())
                                    .map(u -> u.getDisplayName()).orElse(null);

                    return new PendingGroundResponse(
                            groundService.toResponse(g, null), submitter, g.getCreatedAt(),
                            duplicates);
                })
                .toList();
    }

    @Transactional
    public GroundResponse approve(Long groundId, Long adminUserId) {
        Ground ground = loadPending(groundId);

        ground.setStatus(Ground.Status.APPROVED);
        ground.setReviewedByUserId(adminUserId);
        ground.setReviewedAt(Instant.now());
        ground.setRejectionReason(null);
        Ground saved = groundRepo.save(ground);

        auditService.record(adminUserId, "GROUND_APPROVED", "GROUND", groundId, null,
                Map.of("name", ground.getName()));
        log.info("Ground approved id={} by admin={}", groundId, adminUserId);

        return groundService.toResponse(saved, null);
    }

    @Transactional
    public GroundResponse reject(Long groundId, String reason, Long adminUserId) {
        Ground ground = loadPending(groundId);

        ground.setStatus(Ground.Status.REJECTED);
        ground.setReviewedByUserId(adminUserId);
        ground.setReviewedAt(Instant.now());
        // The reason is shown to the submitter so they can fix and resubmit.
        ground.setRejectionReason(reason);
        Ground saved = groundRepo.save(ground);

        auditService.record(adminUserId, "GROUND_REJECTED", "GROUND", groundId, reason,
                Map.of("name", ground.getName()));

        return groundService.toResponse(saved, null);
    }

    private Ground loadPending(Long groundId) {
        Ground ground = groundRepo.findById(groundId)
                .orElseThrow(() -> ApiException.notFound("Ground"));
        if (ground.getStatus() != Ground.Status.PENDING) {
            throw ApiException.conflict(
                    "That ground has already been reviewed (status: " + ground.getStatus() + ")");
        }
        return ground;
    }
}

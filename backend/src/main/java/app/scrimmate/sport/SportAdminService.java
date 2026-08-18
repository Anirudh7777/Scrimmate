package app.scrimmate.sport;

import app.scrimmate.admin.AuditService;
import app.scrimmate.common.ApiException;
import app.scrimmate.config.AppProperties;
import app.scrimmate.sport.SportDtos.*;
import app.scrimmate.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Moderation for the sports catalog.
 *
 * <p>The action that matters most here is {@link #merge}, and it is the one
 * most implementations forget to build. Approve/reject alone cannot fix a
 * catalog that already contains both "Football" and "Foot Ball" — you need a
 * way to fold one into the other without orphaning the events that already
 * point at the duplicate.
 */
@Service
public class SportAdminService {

    private static final Logger log = LoggerFactory.getLogger(SportAdminService.class);

    private final SportRepository sportRepo;
    private final SportAliasRepository aliasRepo;
    private final SportFormatRepository formatRepo;
    private final UserRepository userRepo;
    private final SportService sportService;
    private final AuditService auditService;
    private final AppProperties props;

    @PersistenceContext
    private EntityManager em;

    public SportAdminService(SportRepository sportRepo,
                             SportAliasRepository aliasRepo,
                             SportFormatRepository formatRepo,
                             UserRepository userRepo,
                             SportService sportService,
                             AuditService auditService,
                             AppProperties props) {
        this.sportRepo = sportRepo;
        this.aliasRepo = aliasRepo;
        this.formatRepo = formatRepo;
        this.userRepo = userRepo;
        this.sportService = sportService;
        this.auditService = auditService;
        this.props = props;
    }

    /**
     * The review queue. Each pending sport is re-scored against the approved
     * catalog at read time, so the admin sees "87% similar to Volleyball"
     * rather than a bare name with no context.
     */
    @Transactional(readOnly = true)
    public List<PendingSportResponse> pendingQueue() {
        double threshold = props.moderation().sportSimilarityThreshold();

        return sportRepo.findByStatusOrderByCreatedAtAsc(Sport.Status.PENDING).stream()
                .map(s -> {
                    List<SimilarSport> similar = sportRepo
                            .findSimilarApproved(s.getSlug(), threshold).stream()
                            .filter(other -> !other.getId().equals(s.getId()))
                            .map(other -> new SimilarSport(
                                    other.getId(), other.getName(), other.getSlug(),
                                    round3(Optional.ofNullable(sportRepo.similarityBetween(
                                            other.getSlug(), s.getSlug())).orElse(0.0))))
                            .toList();

                    String submitterName = s.getSubmittedByUserId() == null ? null
                            : userRepo.findById(s.getSubmittedByUserId())
                                    .map(u -> u.getDisplayName())
                                    .orElse(null);

                    return new PendingSportResponse(
                            s.getId(), s.getName(), s.getSlug(), s.getCategory().name(),
                            s.getDefaultMinPlayers(), s.getDefaultMaxPlayers(),
                            s.getTypicalDurationMinutes(),
                            s.getSubmittedByUserId(), submitterName, s.getCreatedAt(),
                            similar);
                })
                .toList();
    }

    @Transactional
    public SportResponse approve(Long sportId, Long adminUserId) {
        Sport sport = loadPending(sportId);

        sport.setStatus(Sport.Status.APPROVED);
        sport.setReviewedByUserId(adminUserId);
        sport.setReviewedAt(Instant.now());
        sport.setRejectionReason(null);
        Sport saved = sportRepo.save(sport);

        auditService.record(adminUserId, "SPORT_APPROVED", "SPORT", sportId, null,
                Map.of("slug", sport.getSlug()));
        log.info("Sport approved id={} slug={} by admin={}", sportId, sport.getSlug(), adminUserId);

        return sportService.toResponse(saved);
    }

    @Transactional
    public SportResponse reject(Long sportId, String reason, Long adminUserId) {
        Sport sport = loadPending(sportId);

        sport.setStatus(Sport.Status.REJECTED);
        sport.setReviewedByUserId(adminUserId);
        sport.setReviewedAt(Instant.now());
        sport.setRejectionReason(reason);
        Sport saved = sportRepo.save(sport);

        auditService.record(adminUserId, "SPORT_REJECTED", "SPORT", sportId, reason,
                Map.of("slug", sport.getSlug()));

        return sportService.toResponse(saved);
    }

    /**
     * Fold a duplicate sport into its canonical entry.
     *
     * <p>Four things must happen atomically, and skipping any one of them
     * leaves the catalog in a worse state than before:
     * <ol>
     *   <li>Every event pointing at the duplicate is repointed at the target,
     *       otherwise those games vanish from every filter.</li>
     *   <li>Every user's sport preference is repointed (skipping rows that
     *       would collide with a preference they already have).</li>
     *   <li>An alias row is written, so the next person who types the same
     *       thing resolves silently and no admin is ever bothered again.</li>
     *   <li>The duplicate row is kept, marked MERGED with a pointer, so old
     *       links and bookmarks still resolve instead of 404ing.</li>
     * </ol>
     */
    @Transactional
    public MergeResult merge(Long sourceId, MergeRequest req, Long adminUserId) {
        if (sourceId.equals(req.targetSportId())) {
            throw ApiException.badRequest("A sport cannot be merged into itself");
        }

        Sport source = sportRepo.findById(sourceId)
                .orElseThrow(() -> ApiException.notFound("Sport"));
        Sport target = sportRepo.findById(req.targetSportId())
                .orElseThrow(() -> ApiException.notFound("Target sport"));

        if (source.isSeeded()) {
            // Stops an admin accidentally merging Football away into something else.
            throw ApiException.badRequest(
                    "Seeded sports cannot be merged. Merge the duplicate into "
                  + source.getName() + " instead.");
        }
        if (target.getStatus() != Sport.Status.APPROVED) {
            throw ApiException.badRequest("Can only merge into an approved sport");
        }

        // 1. Repoint events so no game is orphaned. Native SQL: the format is
        //    cleared because a format belongs to its sport and will not survive
        //    the move (a "Box cricket 6s" format is meaningless under Football).
        int eventsMoved = em.createNativeQuery(
                        "UPDATE events SET sport_id = :target, sport_format_id = NULL "
                      + "WHERE sport_id = :source")
                .setParameter("target", target.getId())
                .setParameter("source", source.getId())
                .executeUpdate();

        // 2. Repoint user preferences, skipping rows that would violate the
        //    (user_id, sport_id) unique constraint because the user already
        //    lists the target sport.
        int prefsMoved = em.createNativeQuery("""
                        UPDATE user_sports us
                        SET sport_id = :target
                        WHERE us.sport_id = :source
                          AND NOT EXISTS (
                              SELECT 1 FROM user_sports existing
                              WHERE existing.user_id = us.user_id
                                AND existing.sport_id = :target
                          )
                        """)
                .setParameter("target", target.getId())
                .setParameter("source", source.getId())
                .executeUpdate();

        // Any preference rows that would have collided are now redundant.
        em.createNativeQuery("DELETE FROM user_sports WHERE sport_id = :source")
                .setParameter("source", source.getId())
                .executeUpdate();

        // 3. Move any formats the duplicate had that the target lacks.
        int formatsMoved = 0;
        for (SportFormat f : formatRepo.findBySportIdOrderBySortOrderAsc(source.getId())) {
            if (!formatRepo.existsBySportIdAndNameIgnoreCase(target.getId(), f.getName())) {
                f.setSportId(target.getId());
                f.setDefaultFormat(false);
                formatRepo.save(f);
                formatsMoved++;
            } else {
                formatRepo.delete(f);
            }
        }

        // 4. Write the alias so this self-corrects next time, and keep the row.
        String aliasSlug = source.getSlug();
        if (!aliasRepo.existsByAliasSlug(aliasSlug)) {
            aliasRepo.save(new SportAlias(target.getId(), aliasSlug));
        }

        source.setStatus(Sport.Status.MERGED);
        source.setMergedIntoSportId(target.getId());
        source.setReviewedByUserId(adminUserId);
        source.setReviewedAt(Instant.now());
        source.setRejectionReason(req.reason());
        sportRepo.save(source);

        target.setEventCount(target.getEventCount() + source.getEventCount());
        sportRepo.save(target);

        auditService.record(adminUserId, "SPORT_MERGED", "SPORT", sourceId, req.reason(),
                Map.of("targetSportId", target.getId(),
                       "targetSlug", target.getSlug(),
                       "aliasCreated", aliasSlug,
                       "eventsRepointed", eventsMoved));

        log.info("Merged sport {} into {} — {} events, {} prefs, {} formats repointed",
                source.getSlug(), target.getSlug(), eventsMoved, prefsMoved, formatsMoved);

        return new MergeResult(sourceId, target.getId(), aliasSlug,
                eventsMoved, prefsMoved, formatsMoved);
    }

    private Sport loadPending(Long sportId) {
        Sport sport = sportRepo.findById(sportId)
                .orElseThrow(() -> ApiException.notFound("Sport"));
        if (sport.getStatus() != Sport.Status.PENDING) {
            throw ApiException.conflict(
                    "That sport has already been reviewed (status: " + sport.getStatus() + ")");
        }
        return sport;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}

package app.scrimmate.sport;

import app.scrimmate.common.ApiException;
import app.scrimmate.common.Slugs;
import app.scrimmate.config.AppProperties;
import app.scrimmate.sport.SportDtos.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The sports catalog.
 *
 * <p>Letting users add sports is the easy half. The hard half is keeping the
 * catalog clean six months later, once people have submitted "Foot Ball",
 * "soccer", "FOOTBALL" and "footy". Three layers of defence run in order on
 * every submission:
 *
 * <ol>
 *   <li><b>Slug normalisation</b> — "Foot Ball", "  football " and "fútbol"
 *       all collapse to the same slug, caught by an exact lookup.</li>
 *   <li><b>Alias table</b> — known synonyms ("soccer") resolve silently to the
 *       canonical sport. The user never sees an error; it simply works.</li>
 *   <li><b>pg_trgm similarity</b> — near-misses the first two layers cannot
 *       catch get flagged for an admin with a similarity score.</li>
 * </ol>
 *
 * <p>And when all three miss, the admin has a <b>merge</b> action, which folds
 * the duplicate into the canonical sport and writes a new alias so the same
 * mistake self-corrects next time.
 */
@Service
public class SportService {

    private static final Logger log = LoggerFactory.getLogger(SportService.class);

    private final SportRepository sportRepo;
    private final SportFormatRepository formatRepo;
    private final SportAliasRepository aliasRepo;
    private final AppProperties props;

    @PersistenceContext
    private EntityManager em;

    public SportService(SportRepository sportRepo,
                        SportFormatRepository formatRepo,
                        SportAliasRepository aliasRepo,
                        AppProperties props) {
        this.sportRepo = sportRepo;
        this.formatRepo = formatRepo;
        this.aliasRepo = aliasRepo;
        this.props = props;
    }

    // ------------------------------------------------------------------
    // Reads
    // ------------------------------------------------------------------

    /**
     * Approved sports, plus the caller's own pending submissions so they can
     * see their proposal is in flight rather than silently lost.
     */
    @Transactional(readOnly = true)
    public List<SportResponse> listVisibleTo(Long userId) {
        List<Sport> sports = new ArrayList<>(
                sportRepo.findByStatusOrderByEventCountDescNameAsc(Sport.Status.APPROVED));

        if (userId != null) {
            sportRepo.findByStatusOrderByCreatedAtAsc(Sport.Status.PENDING).stream()
                    .filter(s -> userId.equals(s.getSubmittedByUserId()))
                    .forEach(sports::add);
        }

        return withFormats(sports);
    }

    @Transactional(readOnly = true)
    public List<SportResponse> listPopularNear(double lat, double lng, double radiusKm) {
        return withFormats(sportRepo.findPopularNear(lat, lng, radiusKm * 1000));
    }

    @Transactional(readOnly = true)
    public Sport requireUsable(Long sportId, Long userId) {
        Sport sport = sportRepo.findById(sportId)
                .orElseThrow(() -> ApiException.notFound("Sport"));

        if (!sport.isUsableBy(userId)) {
            throw ApiException.badRequest(
                    "That sport is not available yet. It is awaiting moderator approval.");
        }
        return sport;
    }

    @Transactional(readOnly = true)
    public List<FormatResponse> formatsFor(Long sportId) {
        return formatRepo.findBySportIdOrderBySortOrderAsc(sportId).stream()
                .map(FormatResponse::from)
                .toList();
    }

    // ------------------------------------------------------------------
    // Submission — the three-layer dedup funnel
    // ------------------------------------------------------------------

    @Transactional
    public SubmitSportResult submit(CreateSportRequest req, Long userId) {
        String slug = Slugs.slugify(req.name());
        if (slug.isEmpty()) {
            throw ApiException.badRequest("That sport name contains no usable characters");
        }

        // --- Layer 1: exact slug match -------------------------------------
        Optional<Sport> exact = sportRepo.findBySlug(slug);
        if (exact.isPresent()) {
            Sport found = resolveThroughMerges(exact.get());
            return new SubmitSportResult(
                    "RESOLVED_EXISTING",
                    toResponse(found),
                    found.getName() + " is already on ScrimMate.",
                    List.of());
        }

        // --- Layer 2: known alias ------------------------------------------
        Optional<SportAlias> alias = aliasRepo.findByAliasSlug(slug);
        if (alias.isPresent()) {
            Sport target = sportRepo.findById(alias.get().getSportId())
                    .orElseThrow(() -> ApiException.notFound("Sport"));
            Sport resolved = resolveThroughMerges(target);
            // Silent success: no error, no "duplicate!" — it just works.
            return new SubmitSportResult(
                    "RESOLVED_EXISTING",
                    toResponse(resolved),
                    "We call that " + resolved.getName() + " here.",
                    List.of());
        }

        // --- Layer 3: fuzzy match, flagged but not blocking ------------------
        double threshold = props.moderation().sportSimilarityThreshold();
        List<SimilarSport> similar = sportRepo.findSimilarApproved(slug, threshold).stream()
                .map(s -> new SimilarSport(
                        s.getId(), s.getName(), s.getSlug(),
                        round3(Optional.ofNullable(
                                sportRepo.similarityBetween(s.getSlug(), slug)).orElse(0.0))))
                .toList();

        Sport sport = new Sport();
        sport.setName(Slugs.cleanDisplayName(req.name()));
        sport.setSlug(slug);
        sport.setCategory(parseCategory(req.category()));
        sport.setDefaultMinPlayers(orDefault(req.defaultMinPlayers(), 2));
        sport.setDefaultMaxPlayers(orDefault(req.defaultMaxPlayers(), 10));
        sport.setTypicalDurationMinutes(orDefault(req.typicalDurationMinutes(), 60));
        sport.setStatus(Sport.Status.PENDING);
        sport.setSeeded(false);
        sport.setSubmittedByUserId(userId);

        if (sport.getDefaultMaxPlayers() < sport.getDefaultMinPlayers()) {
            throw ApiException.badRequest("Maximum players cannot be lower than minimum players");
        }

        Sport saved = sportRepo.save(sport);
        log.info("Sport submitted id={} slug={} by user={} ({} possible duplicates)",
                saved.getId(), slug, userId, similar.size());

        String message = similar.isEmpty()
                ? saved.getName() + " has been submitted for review. You can use it right away — "
                    + "it will appear in everyone's filters once approved."
                : saved.getName() + " has been submitted for review. Note we already have "
                    + similar.get(0).name() + ", which looks similar.";

        return new SubmitSportResult("CREATED_PENDING", toResponse(saved), message, similar);
    }

    /** Lets a host add a missing format (e.g. "9-a-side") to an existing sport. */
    @Transactional
    public FormatResponse addFormat(Long sportId, CreateFormatRequest req, Long userId) {
        Sport sport = requireUsable(sportId, userId);

        if (formatRepo.existsBySportIdAndNameIgnoreCase(sport.getId(), req.name().trim())) {
            throw ApiException.conflict("That format already exists for " + sport.getName());
        }

        SportFormat format = new SportFormat();
        format.setSportId(sport.getId());
        format.setName(req.name().trim());
        format.setPlayersPerSide(req.playersPerSide());
        format.setTotalPlayers(req.totalPlayers());
        format.setDefaultFormat(false);
        format.setSortOrder(formatRepo.findBySportIdOrderBySortOrderAsc(sport.getId()).size() + 1);

        return FormatResponse.from(formatRepo.save(format));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Follows a merge chain to the canonical sport. Bounded to stop an
     * accidental cycle from spinning forever.
     */
    private Sport resolveThroughMerges(Sport sport) {
        Sport current = sport;
        int hops = 0;
        while (current.getStatus() == Sport.Status.MERGED
                && current.getMergedIntoSportId() != null
                && hops++ < 10) {
            Optional<Sport> next = sportRepo.findById(current.getMergedIntoSportId());
            if (next.isEmpty()) {
                break;
            }
            current = next.get();
        }
        return current;
    }

    List<SportResponse> withFormats(List<Sport> sports) {
        if (sports.isEmpty()) {
            return List.of();
        }
        List<Long> ids = sports.stream().map(Sport::getId).toList();
        Map<Long, List<SportFormat>> byS = formatRepo.findBySportIdInOrderBySortOrderAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(SportFormat::getSportId));

        return sports.stream()
                .map(s -> SportResponse.from(s, byS.getOrDefault(s.getId(), List.of())))
                .toList();
    }

    SportResponse toResponse(Sport sport) {
        return SportResponse.from(sport,
                formatRepo.findBySportIdOrderBySortOrderAsc(sport.getId()));
    }

    private static Sport.Category parseCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return Sport.Category.OTHER;
        }
        try {
            return Sport.Category.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Sport.Category.OTHER;
        }
    }

    private static int orDefault(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    // Exposed for the admin service.
    SportRepository sportRepo() { return sportRepo; }
    SportAliasRepository aliasRepo() { return aliasRepo; }
    SportFormatRepository formatRepo() { return formatRepo; }
    EntityManager entityManager() { return em; }
    AppProperties props() { return props; }
    Function<Sport, Sport> mergeResolver() { return this::resolveThroughMerges; }
}

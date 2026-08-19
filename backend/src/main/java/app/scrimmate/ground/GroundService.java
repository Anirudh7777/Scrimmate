package app.scrimmate.ground;

import app.scrimmate.common.ApiException;
import app.scrimmate.config.AppProperties;
import app.scrimmate.ground.GroundDtos.*;
import app.scrimmate.sport.Sport;
import app.scrimmate.sport.SportRepository;
import app.scrimmate.user.UserRepository;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class GroundService {

    private static final Logger log = LoggerFactory.getLogger(GroundService.class);

    /** SRID 4326 = WGS84, the coordinate system browsers and GPS report in. */
    private static final GeometryFactory GEO_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);

    private static final int MAX_SUBMISSIONS_PER_DAY = 10;

    private final GroundRepository groundRepo;
    private final GroundSportRepository groundSportRepo;
    private final SportRepository sportRepo;
    private final UserRepository userRepo;
    private final GeocodeService geocodeService;
    private final AppProperties props;

    public GroundService(GroundRepository groundRepo,
                         GroundSportRepository groundSportRepo,
                         SportRepository sportRepo,
                         UserRepository userRepo,
                         GeocodeService geocodeService,
                         AppProperties props) {
        this.groundRepo = groundRepo;
        this.groundSportRepo = groundSportRepo;
        this.sportRepo = sportRepo;
        this.userRepo = userRepo;
        this.geocodeService = geocodeService;
        this.props = props;
    }

    // ------------------------------------------------------------------
    // Reads
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<GroundResponse> nearby(double lat, double lng, double radiusKm, Long sportId) {
        List<Ground> grounds = groundRepo.findNearby(lat, lng, radiusKm * 1000, sportId);
        return toResponses(grounds, lat, lng);
    }

    @Transactional(readOnly = true)
    public GroundResponse byId(Long id, Double lat, Double lng) {
        Ground ground = groundRepo.findById(id)
                .orElseThrow(() -> ApiException.notFound("Ground"));
        Double distance = (lat != null && lng != null)
                ? groundRepo.distanceMetres(id, lat, lng) : null;
        return toResponse(ground, distance);
    }

    @Transactional(readOnly = true)
    public List<GroundResponse> mySubmissions(Long userId) {
        return toResponses(groundRepo.findBySubmittedByUserIdOrderByCreatedAtDesc(userId), null, null);
    }

    /** Approved grounds only — used by the event-creation picker. */
    @Transactional(readOnly = true)
    public Ground requireApproved(Long groundId) {
        Ground ground = groundRepo.findById(groundId)
                .orElseThrow(() -> ApiException.notFound("Ground"));
        if (!ground.isApproved()) {
            throw ApiException.badRequest(
                    "That ground is still awaiting approval and cannot host events yet.");
        }
        return ground;
    }

    // ------------------------------------------------------------------
    // Submission
    // ------------------------------------------------------------------

    @Transactional
    public SubmitGroundResult submit(CreateGroundRequest req, Long userId) {
        // Cheap spam control; the approval queue handles everything else.
        long recent = groundRepo.countRecentSubmissions(
                userId, Instant.now().minus(Duration.ofDays(1)));
        if (recent >= MAX_SUBMISSIONS_PER_DAY) {
            throw ApiException.badRequest(
                    "You've submitted a lot of grounds today. Try again tomorrow.");
        }

        double lat;
        double lng;
        if (req.latitude() != null && req.longitude() != null) {
            // Map pin wins — the user placed it on the actual court.
            lat = req.latitude();
            lng = req.longitude();
        } else {
            String address = buildAddressQuery(req);
            GeocodeService.GeocodeResult geo = geocodeService.geocode(address)
                    .orElseThrow(() -> ApiException.badRequest(
                            "We couldn't find that address. Drop a pin on the map instead."));
            lat = geo.latitude();
            lng = geo.longitude();
        }

        validateSports(req.sports());

        // Spatial duplicate check against approved grounds.
        double radius = props.moderation().duplicateGroundRadiusMetres();
        List<Ground> near = groundRepo.findApprovedWithin(lat, lng, radius);
        List<NearbyGround> duplicates = near.stream()
                .map(g -> new NearbyGround(g.getId(), g.getName(),
                        round1(Optional.ofNullable(
                                groundRepo.distanceMetres(g.getId(), lat, lng)).orElse(0.0))))
                .toList();

        Ground ground = new Ground();
        ground.setName(req.name().trim());
        ground.setDescription(req.description());
        ground.setAddressLine(req.addressLine());
        ground.setCity(req.city());
        ground.setRegion(req.region());
        ground.setCountry(req.country());
        ground.setPostalCode(req.postalCode());
        ground.setLocation(point(lat, lng));
        ground.setHasLighting(Boolean.TRUE.equals(req.hasLighting()));
        ground.setHasParking(Boolean.TRUE.equals(req.hasParking()));
        ground.setHasRestrooms(Boolean.TRUE.equals(req.hasRestrooms()));
        ground.setHasWater(Boolean.TRUE.equals(req.hasWater()));
        ground.setFree(req.isFree() == null || req.isFree());
        ground.setCostNote(req.costNote());
        ground.setOpeningHours(req.openingHours());
        ground.setPhotoUrls(req.photoUrls() == null
                ? new String[0] : req.photoUrls().toArray(String[]::new));
        ground.setStatus(Ground.Status.PENDING);
        ground.setSubmittedByUserId(userId);
        if (!duplicates.isEmpty()) {
            ground.setPossibleDuplicateOfId(duplicates.get(0).id());
        }

        Ground saved = groundRepo.save(ground);

        for (GroundSportEntry entry : req.sports()) {
            GroundSport gs = new GroundSport();
            gs.setGroundId(saved.getId());
            gs.setSportId(entry.sportId());
            gs.setCourtCount(entry.courtCount() == null ? 1 : entry.courtCount());
            gs.setSurfaceType(entry.surfaceType());
            gs.setIndoor(Boolean.TRUE.equals(entry.indoor()));
            gs.setNotes(entry.notes());
            gs.setStatus(GroundSport.Status.APPROVED);
            groundSportRepo.save(gs);
        }

        log.info("Ground submitted id={} by user={} ({} nearby duplicates)",
                saved.getId(), userId, duplicates.size());

        String message = duplicates.isEmpty()
                ? "Thanks! " + saved.getName() + " is queued for review. "
                    + "It'll be visible to everyone once a moderator approves it."
                : "Thanks! Note there's already a ground called " + duplicates.get(0).name()
                    + " about " + Math.round(duplicates.get(0).distanceMetres())
                    + "m away — a moderator will check whether they're the same place.";

        return new SubmitGroundResult(toResponse(saved, null), message, duplicates);
    }

    private void validateSports(List<GroundSportEntry> entries) {
        List<Long> ids = entries.stream().map(GroundSportEntry::sportId).toList();
        Map<Long, Sport> found = sportRepo.findAllById(ids).stream()
                .collect(Collectors.toMap(Sport::getId, s -> s));

        for (Long id : ids) {
            Sport sport = found.get(id);
            if (sport == null) {
                throw ApiException.badRequest("Unknown sport id: " + id);
            }
            if (sport.getStatus() == Sport.Status.REJECTED
                    || sport.getStatus() == Sport.Status.MERGED) {
                throw ApiException.badRequest(sport.getName() + " is not an active sport");
            }
        }
        if (ids.size() != ids.stream().distinct().count()) {
            throw ApiException.badRequest("The same sport is listed twice");
        }
    }

    private static String buildAddressQuery(CreateGroundRequest req) {
        return String.join(", ", java.util.stream.Stream.of(
                        req.addressLine(), req.city(), req.region(), req.postalCode(), req.country())
                .filter(s -> s != null && !s.isBlank())
                .toList());
    }

    // ------------------------------------------------------------------
    // Mapping
    // ------------------------------------------------------------------

    public static Point point(double lat, double lng) {
        // NOTE the order: PostGIS/JTS take (x, y) = (longitude, latitude).
        // Swapping these is the single most common bug in geo code.
        Point p = GEO_FACTORY.createPoint(new Coordinate(lng, lat));
        p.setSRID(4326);
        return p;
    }

    List<GroundResponse> toResponses(List<Ground> grounds, Double lat, Double lng) {
        if (grounds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = grounds.stream().map(Ground::getId).toList();
        Map<Long, List<GroundSport>> sportsByGround = groundSportRepo.findByGroundIdIn(ids)
                .stream().collect(Collectors.groupingBy(GroundSport::getGroundId));

        Map<Long, String> sportNames = sportRepo.findAllById(
                        sportsByGround.values().stream()
                                .flatMap(List::stream)
                                .map(GroundSport::getSportId)
                                .distinct()
                                .toList()).stream()
                .collect(Collectors.toMap(Sport::getId, Sport::getName));

        List<GroundResponse> out = new ArrayList<>(grounds.size());
        for (Ground g : grounds) {
            Double distance = (lat != null && lng != null)
                    ? round1(Optional.ofNullable(
                            groundRepo.distanceMetres(g.getId(), lat, lng)).orElse(0.0))
                    : null;
            out.add(buildResponse(g, distance,
                    sportsByGround.getOrDefault(g.getId(), List.of()), sportNames));
        }
        return out;
    }

    GroundResponse toResponse(Ground ground, Double distanceMetres) {
        List<GroundSport> links = groundSportRepo.findByGroundId(ground.getId());
        Map<Long, String> names = sportRepo.findAllById(
                        links.stream().map(GroundSport::getSportId).toList()).stream()
                .collect(Collectors.toMap(Sport::getId, Sport::getName));
        return buildResponse(ground, distanceMetres, links, names);
    }

    private GroundResponse buildResponse(Ground g, Double distance,
                                          List<GroundSport> links,
                                          Map<Long, String> sportNames) {
        List<GroundSportEntry> sports = links.stream()
                .map(l -> new GroundSportEntry(
                        l.getSportId(),
                        sportNames.get(l.getSportId()),
                        l.getCourtCount(),
                        l.getSurfaceType(),
                        l.isIndoor(),
                        l.getNotes()))
                .toList();

        return new GroundResponse(
                g.getId(), g.getName(), g.getDescription(), g.getAddressLine(),
                g.getCity(), g.getRegion(), g.getCountry(),
                g.latitude(), g.longitude(), distance,
                g.isHasLighting(), g.isHasParking(), g.isHasRestrooms(), g.isHasWater(),
                g.isFree(), g.getCostNote(), g.getOpeningHours(),
                g.getPhotoUrls() == null ? List.of() : Arrays.asList(g.getPhotoUrls()),
                g.getStatus().name(), g.getSubmittedByUserId(), g.getRejectionReason(),
                sports);
    }

    public static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    // Package-private accessors for the admin service.
    GroundRepository repo() { return groundRepo; }
    UserRepository users() { return userRepo; }
    AppProperties properties() { return props; }
}

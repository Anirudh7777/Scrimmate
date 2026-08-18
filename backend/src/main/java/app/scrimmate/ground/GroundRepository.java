package app.scrimmate.ground;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GroundRepository extends JpaRepository<Ground, Long> {

    List<Ground> findByStatusOrderByCreatedAtAsc(Ground.Status status);

    List<Ground> findBySubmittedByUserIdOrderByCreatedAtDesc(Long userId);

    /**
     * Spatial duplicate detection.
     *
     * <p>Catches someone submitting "Central Park Court 3" when an approved
     * ground already sits 40m away. {@code ST_DWithin} on a GEOGRAPHY column
     * takes metres directly and uses the GiST index, so this stays fast as the
     * table grows.
     */
    @Query(value = """
            SELECT g.*
            FROM grounds g
            WHERE g.status = 'APPROVED'
              AND ST_DWithin(g.location,
                             ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                             :radiusMetres)
            ORDER BY ST_Distance(g.location,
                                 ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)
            LIMIT 5
            """, nativeQuery = true)
    List<Ground> findApprovedWithin(@Param("lat") double lat,
                                    @Param("lng") double lng,
                                    @Param("radiusMetres") double radiusMetres);

    /** Distance in metres between a ground and a point — for display. */
    @Query(value = """
            SELECT ST_Distance(g.location,
                               ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)
            FROM grounds g WHERE g.id = :groundId
            """, nativeQuery = true)
    Double distanceMetres(@Param("groundId") Long groundId,
                          @Param("lat") double lat,
                          @Param("lng") double lng);

    /**
     * Approved grounds near a point, optionally filtered to one sport.
     *
     * <p>{@code :sportId} is explicitly cast: a bound Java {@code null} here
     * would otherwise leave PostgreSQL unable to infer the parameter type.
     */
    // EXISTS rather than a JOIN + DISTINCT: a ground supporting three sports
    // would otherwise appear three times, and DISTINCT would then force the
    // sort expression into the SELECT list — an extra column that breaks
    // Hibernate's entity mapping for a native query.
    @Query(value = """
            SELECT g.*
            FROM grounds g
            WHERE g.status = 'APPROVED'
              AND (CAST(:sportId AS bigint) IS NULL
                   OR EXISTS (SELECT 1 FROM ground_sports gs
                              WHERE gs.ground_id = g.id
                                AND gs.sport_id = CAST(:sportId AS bigint)
                                AND gs.status = 'APPROVED'))
              AND ST_DWithin(g.location,
                             ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision),
                                                     CAST(:lat AS double precision)), 4326)::geography,
                             CAST(:radiusMetres AS double precision))
            ORDER BY ST_Distance(g.location,
                                 ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision),
                                                         CAST(:lat AS double precision)), 4326)::geography)
            LIMIT 100
            """, nativeQuery = true)
    List<Ground> findNearby(@Param("lat") double lat,
                            @Param("lng") double lng,
                            @Param("radiusMetres") double radiusMetres,
                            @Param("sportId") Long sportId);

    @Query("SELECT COUNT(g) FROM Ground g WHERE g.submittedByUserId = :userId "
         + "AND g.createdAt > :since")
    long countRecentSubmissions(@Param("userId") Long userId,
                                @Param("since") java.time.Instant since);
}

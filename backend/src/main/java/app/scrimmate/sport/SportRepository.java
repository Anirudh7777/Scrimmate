package app.scrimmate.sport;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SportRepository extends JpaRepository<Sport, Long> {

    Optional<Sport> findBySlug(String slug);

    List<Sport> findByStatusOrderByEventCountDescNameAsc(Sport.Status status);

    List<Sport> findByStatusOrderByCreatedAtAsc(Sport.Status status);

    /**
     * Fuzzy duplicate detection via pg_trgm.
     *
     * <p>This is the third line of defence, after slug normalisation and the
     * alias table. It catches the cases those miss — "foot ball" scores 0.58
     * against "football", comfortably above the 0.4 threshold, while genuinely
     * different sports score well below it.
     *
     * <p>Backed by the GIN trigram index on {@code sports.slug}; without that
     * index this is a sequential scan of the whole catalog on every submission.
     */
    // NOTE: selects s.* only. Adding the similarity score as an extra column
    // here would break Hibernate's entity mapping for a native query — the
    // score is fetched separately via similarityBetween() when we need to
    // show the admin *how* close the match is.
    @Query(value = """
            SELECT s.*
            FROM sports s
            WHERE s.status = 'APPROVED'
              AND similarity(s.slug, :candidateSlug) > :threshold
            ORDER BY similarity(s.slug, :candidateSlug) DESC
            LIMIT 5
            """, nativeQuery = true)
    List<Sport> findSimilarApproved(@Param("candidateSlug") String candidateSlug,
                                    @Param("threshold") double threshold);

    /** Raw similarity score, used to show the admin *how* close a match is. */
    @Query(value = "SELECT similarity(:a, :b)", nativeQuery = true)
    Double similarityBetween(@Param("a") String a, @Param("b") String b);

    @Modifying
    @Query("UPDATE Sport s SET s.eventCount = s.eventCount + 1 WHERE s.id = :sportId")
    void incrementEventCount(@Param("sportId") Long sportId);

    /**
     * Sports ordered by how much they are actually played near a given point.
     * In the Bay Area this surfaces pickleball and basketball first; in
     * Hyderabad, cricket and badminton. Same code, locally relevant result.
     */
    @Query(value = """
            SELECT s.*
            FROM sports s
            LEFT JOIN (
                SELECT e.sport_id, COUNT(*) AS local_count
                FROM events e
                JOIN grounds g ON g.id = e.ground_id
                WHERE e.status = 'OPEN'
                  AND e.starts_at > now()
                  AND ST_DWithin(g.location,
                        ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                        :radiusMetres)
                GROUP BY e.sport_id
            ) local ON local.sport_id = s.id
            WHERE s.status = 'APPROVED'
            ORDER BY COALESCE(local.local_count, 0) DESC, s.event_count DESC, s.name ASC
            """, nativeQuery = true)
    List<Sport> findPopularNear(@Param("lat") double lat,
                                @Param("lng") double lng,
                                @Param("radiusMetres") double radiusMetres);
}

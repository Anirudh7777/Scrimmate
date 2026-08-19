package app.scrimmate.event;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long> {

    /**
     * <b>The lock that makes concurrent joins correct.</b>
     *
     * <p>{@code PESSIMISTIC_WRITE} issues {@code SELECT ... FOR UPDATE}, so the
     * second of two simultaneous joins blocks until the first commits and then
     * reads the true participant count. Without this, both transactions read
     * "9 of 10 taken", both insert, and eleven people show up to a ten-person
     * game.
     *
     * <p>The lock is per event row, so joins on unrelated games are unaffected.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Event e WHERE e.id = :id")
    Optional<Event> findByIdForUpdate(@Param("id") Long id);

    List<Event> findByHostUserIdOrderByStartsAtDesc(Long hostUserId);

    /**
     * The location feed. All filtering happens in the database — pulling rows
     * into Java to filter them would defeat the GiST index entirely.
     *
     * <p>Nullable parameters use the {@code (:param IS NULL OR ...)} idiom so a
     * single query serves every combination of filters.
     *
     * <p>Every nullable parameter is wrapped in an explicit {@code CAST}.
     * Without it, PostgreSQL cannot infer the type of a bound {@code NULL} in
     * this position and fails the whole statement with "could not determine
     * data type of parameter" — a failure that only shows up when a filter is
     * actually left blank, which is the common case.
     */
    @Query(value = """
            SELECT e.*
            FROM events e
            JOIN grounds g ON g.id = e.ground_id
            WHERE g.status = 'APPROVED'
              AND e.status IN ('OPEN', 'FULL')
              AND e.starts_at > now()
              AND (CAST(:sportId  AS bigint) IS NULL OR e.sport_id        = CAST(:sportId  AS bigint))
              AND (CAST(:formatId AS bigint) IS NULL OR e.sport_format_id = CAST(:formatId AS bigint))
              AND (CAST(:skill    AS text)   IS NULL
                   OR e.skill_level = CAST(:skill AS text)
                   OR e.skill_level = 'ALL_WELCOME')
              AND (CAST(:fromTime AS text) IS NULL
                   OR e.starts_at >= CAST(CAST(:fromTime AS text) AS timestamptz))
              AND (CAST(:toTime   AS text) IS NULL
                   OR e.starts_at <= CAST(CAST(:toTime   AS text) AS timestamptz))
              AND (CAST(:openOnly AS boolean) = FALSE OR e.status = 'OPEN')
              AND ST_DWithin(g.location,
                             ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision),
                                                     CAST(:lat AS double precision)), 4326)::geography,
                             CAST(:radiusMetres AS double precision))
            ORDER BY ST_Distance(g.location,
                                 ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision),
                                                         CAST(:lat AS double precision)), 4326)::geography),
                     e.starts_at
            LIMIT 200
            """, nativeQuery = true)
    List<Event> findFeed(@Param("lat") double lat,
                         @Param("lng") double lng,
                         @Param("radiusMetres") double radiusMetres,
                         @Param("sportId") Long sportId,
                         @Param("formatId") Long formatId,
                         @Param("skill") String skill,
                         @Param("fromTime") String fromTime,
                         @Param("toTime") String toTime,
                         @Param("openOnly") boolean openOnly);

    /** Distance from a point to an event's ground, in metres. */
    @Query(value = """
            SELECT ST_Distance(g.location,
                               ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)
            FROM events e JOIN grounds g ON g.id = e.ground_id
            WHERE e.id = :eventId
            """, nativeQuery = true)
    Double distanceMetres(@Param("eventId") Long eventId,
                          @Param("lat") double lat,
                          @Param("lng") double lng);

    /** Events the user has joined or is waitlisted for. */
    @Query("""
           SELECT e FROM Event e
           WHERE e.id IN (
               SELECT p.eventId FROM EventParticipant p
               WHERE p.userId = :userId AND p.status IN ('JOINED', 'WAITLISTED')
           )
           ORDER BY e.startsAt
           """)
    List<Event> findJoinedBy(@Param("userId") Long userId);

    // --- Used by the scheduled lifecycle job ---

    @Query("SELECT e FROM Event e WHERE e.status IN ('OPEN','FULL') AND e.endsAt < :now")
    List<Event> findFinishedButNotCompleted(@Param("now") Instant now);

    @Query("SELECT e FROM Event e WHERE e.status IN ('OPEN','FULL') AND e.startsAt < :cutoff")
    List<Event> findStartedButNotResolved(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("UPDATE Event e SET e.status = :status WHERE e.id = :id")
    void updateStatus(@Param("id") Long id, @Param("status") Event.Status status);

    /**
     * Finished games whose attendance window has closed without the host
     * marking anyone. Their participants get excused, never penalised.
     */
    @Query("SELECT e FROM Event e WHERE e.attendanceMarked = false "
         + "AND e.status <> 'CANCELLED' AND e.endsAt < :cutoff")
    List<Event> findAwaitingAttendanceClose(@Param("cutoff") Instant cutoff);
}

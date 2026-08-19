package app.scrimmate.event;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EventParticipantRepository extends JpaRepository<EventParticipant, Long> {

    /** Confirmed players only — this is the number compared against capacity. */
    @Query("SELECT COUNT(p) FROM EventParticipant p "
         + "WHERE p.eventId = :eventId AND p.status = 'JOINED'")
    int countJoined(@Param("eventId") Long eventId);

    @Query("SELECT COUNT(p) FROM EventParticipant p "
         + "WHERE p.eventId = :eventId AND p.status = 'WAITLISTED'")
    int countWaitlisted(@Param("eventId") Long eventId);

    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.status IN ('JOINED','WAITLISTED') ORDER BY p.status, p.position, p.joinedAt")
    List<EventParticipant> findActive(@Param("eventId") Long eventId);

    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId AND p.userId = :userId "
         + "AND p.status IN ('JOINED','WAITLISTED')")
    Optional<EventParticipant> findActiveFor(@Param("eventId") Long eventId,
                                             @Param("userId") Long userId);

    /** Any row for this pair, active or not — used to revive a LEFT row. */
    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId AND p.userId = :userId "
         + "ORDER BY p.joinedAt DESC")
    List<EventParticipant> findAnyFor(@Param("eventId") Long eventId,
                                      @Param("userId") Long userId);

    /** Next person in line, strictly first-come-first-served. */
    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.status = 'WAITLISTED' ORDER BY p.position ASC, p.joinedAt ASC LIMIT 1")
    Optional<EventParticipant> findNextWaitlisted(@Param("eventId") Long eventId);

    /**
     * The waitlist in <b>effective priority order</b> — reliability, plus an
     * aging bonus for time already spent waiting.
     *
     * <p>Ranking purely by reliability has an obvious failure mode: a player
     * with a middling score sits behind every regular forever and never gets
     * the games that would let them rebuild it. That is starvation, and it is
     * the same problem priority schedulers hit — solved the same way, by
     * letting waiting time accrue priority.
     *
     * <p>Each hour on the list is worth {@code AGING_RATE} points, capped at
     * {@code AGING_CAP}. The cap matters: without it, waiting long enough
     * would eventually beat any score, which would quietly turn the whole
     * thing back into a queue. With these values a 64-scorer overtakes a fresh
     * 84-scorer after about 40 hours of waiting — long enough that reliability
     * genuinely decides most promotions, short enough that nobody is stuck
     * behind the regulars indefinitely.
     *
     * <p>Sorting happens in SQL rather than Java because the alternative is
     * pulling the entire waitlist into memory on every promotion.
     */
    @Query(value = """
            SELECT p.*
            FROM event_participants p
            JOIN users u ON u.id = p.user_id
            WHERE p.event_id = :eventId
              AND p.status = 'WAITLISTED'
            ORDER BY
              (u.reliability_score
                 + LEAST(EXTRACT(EPOCH FROM (now() - p.joined_at)) / 3600.0
                         * CAST(:agingRate AS double precision),
                         CAST(:agingCap AS double precision))
              ) DESC,
              p.joined_at ASC
            """, nativeQuery = true)
    List<EventParticipant> findWaitlistByPriority(@Param("eventId") Long eventId,
                                                  @Param("agingRate") double agingRate,
                                                  @Param("agingCap") double agingCap);

    /** The waitlist in plain arrival order, for FIRST_COME events. */
    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.status = 'WAITLISTED' ORDER BY p.joinedAt ASC")
    List<EventParticipant> findWaitlistByArrival(@Param("eventId") Long eventId);

    List<EventParticipant> findByUserId(Long userId);

    /** Confirmed players of a finished game, for the host's attendance sheet. */
    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.status = 'JOINED' ORDER BY p.joinedAt")
    List<EventParticipant> findConfirmedForAttendance(@Param("eventId") Long eventId);

    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.attendance = 'PENDING' AND p.status IN ('JOINED','WAITLISTED')")
    List<EventParticipant> findPendingAttendance(@Param("eventId") Long eventId);

    @Query("SELECT COALESCE(MAX(p.position), 0) FROM EventParticipant p "
         + "WHERE p.eventId = :eventId AND p.status = 'WAITLISTED'")
    int maxWaitlistPosition(@Param("eventId") Long eventId);

    List<EventParticipant> findByEventIdInAndStatus(List<Long> eventIds,
                                                    EventParticipant.Status status);

    @Query("SELECT p.eventId FROM EventParticipant p WHERE p.userId = :userId "
         + "AND p.status IN ('JOINED','WAITLISTED')")
    List<Long> findActiveEventIdsForUser(@Param("userId") Long userId);
}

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

    /** Next person in line when a slot frees up. */
    @Query("SELECT p FROM EventParticipant p WHERE p.eventId = :eventId "
         + "AND p.status = 'WAITLISTED' ORDER BY p.position ASC, p.joinedAt ASC LIMIT 1")
    Optional<EventParticipant> findNextWaitlisted(@Param("eventId") Long eventId);

    @Query("SELECT COALESCE(MAX(p.position), 0) FROM EventParticipant p "
         + "WHERE p.eventId = :eventId AND p.status = 'WAITLISTED'")
    int maxWaitlistPosition(@Param("eventId") Long eventId);

    List<EventParticipant> findByEventIdInAndStatus(List<Long> eventIds,
                                                    EventParticipant.Status status);

    @Query("SELECT p.eventId FROM EventParticipant p WHERE p.userId = :userId "
         + "AND p.status IN ('JOINED','WAITLISTED')")
    List<Long> findActiveEventIdsForUser(@Param("userId") Long userId);
}

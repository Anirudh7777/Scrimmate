package app.scrimmate.event;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "event_participants")
public class EventParticipant {

    public enum Status { JOINED, WAITLISTED, LEFT, REMOVED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.JOINED;

    /** Waitlist ordering. Null for JOINED rows. */
    @Column(name = "position")
    private Integer position;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt = Instant.now();

    @Column(name = "left_at")
    private Instant leftAt;

    @Column(name = "removed_by_host", nullable = false)
    private boolean removedByHost = false;

    public boolean isActive() {
        return status == Status.JOINED || status == Status.WAITLISTED;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }

    public Instant getJoinedAt() { return joinedAt; }
    public void setJoinedAt(Instant joinedAt) { this.joinedAt = joinedAt; }

    public Instant getLeftAt() { return leftAt; }
    public void setLeftAt(Instant leftAt) { this.leftAt = leftAt; }

    public boolean isRemovedByHost() { return removedByHost; }
    public void setRemovedByHost(boolean removedByHost) { this.removedByHost = removedByHost; }
}

package app.scrimmate.event;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "event_participants")
public class EventParticipant {

    public enum Status { JOINED, WAITLISTED, LEFT, REMOVED }

    /**
     * What actually happened, as distinct from what was booked.
     *
     * <p>Only {@link #NO_SHOW} and {@link #LATE_CANCEL} count against a
     * player's reliability score. {@link #EARLY_CANCEL} is free on purpose —
     * penalising all cancellation teaches people to stay silently signed up
     * for games they know they'll miss, which wastes the slot entirely instead
     * of releasing it to the waitlist.
     */
    public enum Attendance {
        /** Not yet resolved: the game hasn't happened, or the host hasn't marked it. */
        PENDING,
        ATTENDED,
        /** Committed and didn't appear. The only heavily penalised outcome. */
        NO_SHOW,
        /** Withdrew inside the 12-hour window — counts as half a miss. */
        LATE_CANCEL,
        /** Withdrew with notice. Costs nothing. */
        EARLY_CANCEL,
        /** Host never marked it, or the game was cancelled. Never counts either way. */
        EXCUSED
    }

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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Attendance attendance = Attendance.PENDING;

    @Column(name = "attendance_marked_at")
    private Instant attendanceMarkedAt;

    @Column(name = "attendance_marked_by")
    private Long attendanceMarkedBy;

    public Attendance getAttendance() { return attendance; }
    public void setAttendance(Attendance attendance) { this.attendance = attendance; }

    public Instant getAttendanceMarkedAt() { return attendanceMarkedAt; }
    public void setAttendanceMarkedAt(Instant t) { this.attendanceMarkedAt = t; }

    public Long getAttendanceMarkedBy() { return attendanceMarkedBy; }
    public void setAttendanceMarkedBy(Long id) { this.attendanceMarkedBy = id; }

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

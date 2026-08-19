package app.scrimmate.event;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "events")
public class Event {

    public enum Status { OPEN, FULL, CANCELLED, COMPLETED }

    public enum SkillLevel { BEGINNER, INTERMEDIATE, ADVANCED, ALL_WELCOME }

    /**
     * How this event's waitlist is ordered.
     *
     * <p>{@link #RELIABILITY} suits a competitive game where a no-show ruins
     * the match. {@link #FIRST_COME} suits a beginners' session, where ranking
     * newcomers below regulars is the opposite of the point. The host decides,
     * because only the host knows which kind of game they're running.
     */
    public enum PriorityMode { RELIABILITY, FIRST_COME }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "sport_id", nullable = false)
    private Long sportId;

    @Column(name = "sport_format_id")
    private Long sportFormatId;

    @Column(name = "ground_id", nullable = false)
    private Long groundId;

    @Column(name = "host_user_id", nullable = false)
    private Long hostUserId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(nullable = false)
    private int capacity;

    @Column(name = "min_players", nullable = false)
    private int minPlayers = 2;

    @Enumerated(EnumType.STRING)
    @Column(name = "skill_level", nullable = false, length = 20)
    private SkillLevel skillLevel = SkillLevel.ALL_WELCOME;

    @Column(name = "cost_per_head", nullable = false, precision = 10, scale = 2)
    private BigDecimal costPerHead = BigDecimal.ZERO;

    @Column(nullable = false, length = 3)
    private String currency = "USD";

    @Column(columnDefinition = "text")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.OPEN;

    @Column(name = "cancelled_reason", columnDefinition = "text")
    private String cancelledReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority_mode", nullable = false, length = 20)
    private PriorityMode priorityMode = PriorityMode.RELIABILITY;

    @Column(name = "attendance_marked", nullable = false)
    private boolean attendanceMarked = false;

    public PriorityMode getPriorityMode() { return priorityMode; }
    public void setPriorityMode(PriorityMode m) { this.priorityMode = m; }

    public boolean isAttendanceMarked() { return attendanceMarked; }
    public void setAttendanceMarked(boolean v) { this.attendanceMarked = v; }

    /**
     * Optimistic-lock backstop. The join path takes a pessimistic row lock, so
     * this mainly guards concurrent edits from the host — but it costs nothing
     * and closes the window if a future code path forgets the FOR UPDATE.
     */
    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public boolean isJoinable() {
        return (status == Status.OPEN || status == Status.FULL)
                && startsAt.isAfter(Instant.now());
    }

    public boolean isPast() {
        return endsAt.isBefore(Instant.now());
    }

    // --- getters / setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Long getSportId() { return sportId; }
    public void setSportId(Long sportId) { this.sportId = sportId; }

    public Long getSportFormatId() { return sportFormatId; }
    public void setSportFormatId(Long sportFormatId) { this.sportFormatId = sportFormatId; }

    public Long getGroundId() { return groundId; }
    public void setGroundId(Long groundId) { this.groundId = groundId; }

    public Long getHostUserId() { return hostUserId; }
    public void setHostUserId(Long hostUserId) { this.hostUserId = hostUserId; }

    public Instant getStartsAt() { return startsAt; }
    public void setStartsAt(Instant startsAt) { this.startsAt = startsAt; }

    public Instant getEndsAt() { return endsAt; }
    public void setEndsAt(Instant endsAt) { this.endsAt = endsAt; }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }

    public int getMinPlayers() { return minPlayers; }
    public void setMinPlayers(int minPlayers) { this.minPlayers = minPlayers; }

    public SkillLevel getSkillLevel() { return skillLevel; }
    public void setSkillLevel(SkillLevel skillLevel) { this.skillLevel = skillLevel; }

    public BigDecimal getCostPerHead() { return costPerHead; }
    public void setCostPerHead(BigDecimal costPerHead) { this.costPerHead = costPerHead; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public String getCancelledReason() { return cancelledReason; }
    public void setCancelledReason(String r) { this.cancelledReason = r; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant t) { this.updatedAt = t; }
}

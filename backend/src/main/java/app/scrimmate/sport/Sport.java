package app.scrimmate.sport;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "sports")
public class Sport {

    public enum Status { PENDING, APPROVED, REJECTED, MERGED }

    public enum Category { RACQUET, TEAM_BALL, BAT_AND_BALL, OTHER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 80)
    private String name;

    /** Normalised form used for all duplicate detection. */
    @Column(nullable = false, unique = true, length = 80)
    private String slug;

    @Column(name = "icon_key", length = 40)
    private String iconKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Category category = Category.OTHER;

    @Column(name = "default_min_players", nullable = false)
    private int defaultMinPlayers = 2;

    @Column(name = "default_max_players", nullable = false)
    private int defaultMaxPlayers = 22;

    @Column(name = "typical_duration_minutes", nullable = false)
    private int typicalDurationMinutes = 60;

    @Column(name = "supports_indoor", nullable = false)
    private boolean supportsIndoor = true;

    @Column(name = "supports_outdoor", nullable = false)
    private boolean supportsOutdoor = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    /** The launch six. Protected from deletion and merging. */
    @Column(name = "is_seeded", nullable = false)
    private boolean seeded = false;

    @Column(name = "submitted_by_user_id")
    private Long submittedByUserId;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    @Column(name = "merged_into_sport_id")
    private Long mergedIntoSportId;

    @Column(name = "event_count", nullable = false)
    private int eventCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public boolean isApproved() {
        return status == Status.APPROVED;
    }

    /**
     * A pending sport is deliberately still usable by the person who proposed
     * it — blocking someone from creating their game for three days while they
     * wait on moderation would kill early adoption. It just does not appear in
     * the global filter list until approved.
     */
    public boolean isUsableBy(Long userId) {
        if (status == Status.APPROVED) {
            return true;
        }
        return status == Status.PENDING
                && submittedByUserId != null
                && submittedByUserId.equals(userId);
    }

    // --- getters / setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getIconKey() { return iconKey; }
    public void setIconKey(String iconKey) { this.iconKey = iconKey; }

    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }

    public int getDefaultMinPlayers() { return defaultMinPlayers; }
    public void setDefaultMinPlayers(int v) { this.defaultMinPlayers = v; }

    public int getDefaultMaxPlayers() { return defaultMaxPlayers; }
    public void setDefaultMaxPlayers(int v) { this.defaultMaxPlayers = v; }

    public int getTypicalDurationMinutes() { return typicalDurationMinutes; }
    public void setTypicalDurationMinutes(int v) { this.typicalDurationMinutes = v; }

    public boolean isSupportsIndoor() { return supportsIndoor; }
    public void setSupportsIndoor(boolean v) { this.supportsIndoor = v; }

    public boolean isSupportsOutdoor() { return supportsOutdoor; }
    public void setSupportsOutdoor(boolean v) { this.supportsOutdoor = v; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public boolean isSeeded() { return seeded; }
    public void setSeeded(boolean seeded) { this.seeded = seeded; }

    public Long getSubmittedByUserId() { return submittedByUserId; }
    public void setSubmittedByUserId(Long id) { this.submittedByUserId = id; }

    public Long getReviewedByUserId() { return reviewedByUserId; }
    public void setReviewedByUserId(Long id) { this.reviewedByUserId = id; }

    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant t) { this.reviewedAt = t; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String r) { this.rejectionReason = r; }

    public Long getMergedIntoSportId() { return mergedIntoSportId; }
    public void setMergedIntoSportId(Long id) { this.mergedIntoSportId = id; }

    public int getEventCount() { return eventCount; }
    public void setEventCount(int c) { this.eventCount = c; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant t) { this.updatedAt = t; }
}

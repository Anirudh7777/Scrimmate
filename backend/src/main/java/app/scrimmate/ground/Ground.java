package app.scrimmate.ground;

import jakarta.persistence.*;
import org.locationtech.jts.geom.Point;

import java.time.Instant;

@Entity
@Table(name = "grounds")
public class Ground {

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "address_line")
    private String addressLine;

    private String city;
    private String region;
    private String country;

    @Column(name = "postal_code", length = 24)
    private String postalCode;

    /**
     * GEOGRAPHY(POINT, 4326), not GEOMETRY — distances come back in metres on
     * a sphere, so a 10km radius is just {@code ST_DWithin(..., 10000)} with no
     * projection maths anywhere in the application.
     */
    @Column(nullable = false, columnDefinition = "geography(Point,4326)")
    private Point location;

    @Column(name = "has_lighting", nullable = false)
    private boolean hasLighting = false;

    @Column(name = "has_parking", nullable = false)
    private boolean hasParking = false;

    @Column(name = "has_restrooms", nullable = false)
    private boolean hasRestrooms = false;

    @Column(name = "has_water", nullable = false)
    private boolean hasWater = false;

    @Column(name = "is_free", nullable = false)
    private boolean free = true;

    @Column(name = "cost_note")
    private String costNote;

    @Column(name = "opening_hours")
    private String openingHours;

    @Column(name = "photo_urls", columnDefinition = "text[]")
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.ARRAY)
    private String[] photoUrls = new String[0];

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "submitted_by_user_id")
    private Long submittedByUserId;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    /** Set at submission by a proximity check against approved grounds. */
    @Column(name = "possible_duplicate_of_id")
    private Long possibleDuplicateOfId;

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

    public double latitude() {
        return location == null ? 0 : location.getY();
    }

    public double longitude() {
        return location == null ? 0 : location.getX();
    }

    // --- getters / setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getAddressLine() { return addressLine; }
    public void setAddressLine(String addressLine) { this.addressLine = addressLine; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }

    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }

    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }

    public Point getLocation() { return location; }
    public void setLocation(Point location) { this.location = location; }

    public boolean isHasLighting() { return hasLighting; }
    public void setHasLighting(boolean v) { this.hasLighting = v; }

    public boolean isHasParking() { return hasParking; }
    public void setHasParking(boolean v) { this.hasParking = v; }

    public boolean isHasRestrooms() { return hasRestrooms; }
    public void setHasRestrooms(boolean v) { this.hasRestrooms = v; }

    public boolean isHasWater() { return hasWater; }
    public void setHasWater(boolean v) { this.hasWater = v; }

    public boolean isFree() { return free; }
    public void setFree(boolean free) { this.free = free; }

    public String getCostNote() { return costNote; }
    public void setCostNote(String costNote) { this.costNote = costNote; }

    public String getOpeningHours() { return openingHours; }
    public void setOpeningHours(String openingHours) { this.openingHours = openingHours; }

    public String[] getPhotoUrls() { return photoUrls; }
    public void setPhotoUrls(String[] photoUrls) { this.photoUrls = photoUrls; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public Long getSubmittedByUserId() { return submittedByUserId; }
    public void setSubmittedByUserId(Long id) { this.submittedByUserId = id; }

    public Long getReviewedByUserId() { return reviewedByUserId; }
    public void setReviewedByUserId(Long id) { this.reviewedByUserId = id; }

    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant t) { this.reviewedAt = t; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String r) { this.rejectionReason = r; }

    public Long getPossibleDuplicateOfId() { return possibleDuplicateOfId; }
    public void setPossibleDuplicateOfId(Long id) { this.possibleDuplicateOfId = id; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant t) { this.updatedAt = t; }
}

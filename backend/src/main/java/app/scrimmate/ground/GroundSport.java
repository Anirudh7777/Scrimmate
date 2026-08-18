package app.scrimmate.ground;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Ground &lt;-&gt; Sport, many-to-many.
 *
 * <p>A school campus with a badminton hall, a basketball court and an open
 * field is ONE ground with three rows here, not three grounds. Court count and
 * surface belong on the relationship, not on the ground.
 */
@Entity
@Table(name = "ground_sports")
public class GroundSport {

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ground_id", nullable = false)
    private Long groundId;

    @Column(name = "sport_id", nullable = false)
    private Long sportId;

    @Column(name = "court_count", nullable = false)
    private int courtCount = 1;

    @Column(name = "surface_type", length = 40)
    private String surfaceType;

    @Column(name = "is_indoor", nullable = false)
    private boolean indoor = false;

    @Column(length = 255)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.APPROVED;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getGroundId() { return groundId; }
    public void setGroundId(Long groundId) { this.groundId = groundId; }

    public Long getSportId() { return sportId; }
    public void setSportId(Long sportId) { this.sportId = sportId; }

    public int getCourtCount() { return courtCount; }
    public void setCourtCount(int courtCount) { this.courtCount = courtCount; }

    public String getSurfaceType() { return surfaceType; }
    public void setSurfaceType(String surfaceType) { this.surfaceType = surfaceType; }

    public boolean isIndoor() { return indoor; }
    public void setIndoor(boolean indoor) { this.indoor = indoor; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }
}

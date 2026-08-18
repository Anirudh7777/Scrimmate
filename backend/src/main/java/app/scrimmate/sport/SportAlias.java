package app.scrimmate.sport;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Known synonyms that resolve silently rather than fragmenting the catalog.
 * Seeded with the obvious ones ("soccer" -> football) and grown automatically
 * every time an admin merges a duplicate.
 */
@Entity
@Table(name = "sport_aliases")
public class SportAlias {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sport_id", nullable = false)
    private Long sportId;

    @Column(name = "alias_slug", nullable = false, unique = true, length = 80)
    private String aliasSlug;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public SportAlias() {}

    public SportAlias(Long sportId, String aliasSlug) {
        this.sportId = sportId;
        this.aliasSlug = aliasSlug;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getSportId() { return sportId; }
    public void setSportId(Long sportId) { this.sportId = sportId; }

    public String getAliasSlug() { return aliasSlug; }
    public void setAliasSlug(String aliasSlug) { this.aliasSlug = aliasSlug; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }
}

package app.scrimmate.sport;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * How many people actually play.
 *
 * <p>"Football" as a filter is close to meaningless — 5-a-side and 11-a-side
 * are different commitments, venues and player counts. The format is the
 * filter people actually want, and it is what auto-fills event capacity.
 */
@Entity
@Table(name = "sport_formats")
public class SportFormat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sport_id", nullable = false)
    private Long sportId;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "players_per_side")
    private Integer playersPerSide;

    @Column(name = "total_players", nullable = false)
    private int totalPlayers;

    @Column(name = "is_default", nullable = false)
    private boolean defaultFormat = false;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getSportId() { return sportId; }
    public void setSportId(Long sportId) { this.sportId = sportId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public Integer getPlayersPerSide() { return playersPerSide; }
    public void setPlayersPerSide(Integer v) { this.playersPerSide = v; }

    public int getTotalPlayers() { return totalPlayers; }
    public void setTotalPlayers(int v) { this.totalPlayers = v; }

    public boolean isDefaultFormat() { return defaultFormat; }
    public void setDefaultFormat(boolean v) { this.defaultFormat = v; }

    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int v) { this.sortOrder = v; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant t) { this.createdAt = t; }
}

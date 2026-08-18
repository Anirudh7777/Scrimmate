package app.scrimmate.user;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

    public enum Role { USER, ADMIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    private String phone;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.USER;

    // Coarse home area only — we never persist a location history.
    @Column(name = "home_city")
    private String homeCity;

    @Column(name = "home_region")
    private String homeRegion;

    @Column(name = "home_country")
    private String homeCountry;

    @Column(name = "waiver_version_accepted")
    private Integer waiverVersionAccepted;

    @Column(name = "waiver_accepted_at")
    private Instant waiverAcceptedAt;

    @Column(name = "waiver_accepted_ip", length = 64)
    private String waiverAcceptedIp;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    /** True when the user has accepted at least the given waiver version. */
    public boolean hasAcceptedWaiver(int requiredVersion) {
        return waiverVersionAccepted != null && waiverVersionAccepted >= requiredVersion;
    }

    // --- getters / setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public String getHomeCity() { return homeCity; }
    public void setHomeCity(String homeCity) { this.homeCity = homeCity; }

    public String getHomeRegion() { return homeRegion; }
    public void setHomeRegion(String homeRegion) { this.homeRegion = homeRegion; }

    public String getHomeCountry() { return homeCountry; }
    public void setHomeCountry(String homeCountry) { this.homeCountry = homeCountry; }

    public Integer getWaiverVersionAccepted() { return waiverVersionAccepted; }
    public void setWaiverVersionAccepted(Integer v) { this.waiverVersionAccepted = v; }

    public Instant getWaiverAcceptedAt() { return waiverAcceptedAt; }
    public void setWaiverAcceptedAt(Instant t) { this.waiverAcceptedAt = t; }

    public String getWaiverAcceptedIp() { return waiverAcceptedIp; }
    public void setWaiverAcceptedIp(String ip) { this.waiverAcceptedIp = ip; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}

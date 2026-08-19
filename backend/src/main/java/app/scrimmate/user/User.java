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

    // --- Email verification -------------------------------------------

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "verification_token", length = 64)
    private String verificationToken;

    @Column(name = "verification_expires_at")
    private Instant verificationExpiresAt;

    @Column(name = "verification_sent_at")
    private Instant verificationSentAt;

    @Column(name = "verification_resend_count", nullable = false)
    private int verificationResendCount = 0;

    // --- Sign-in method -----------------------------------------------

    public enum AuthProvider { PASSWORD, GOOGLE }

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_provider", nullable = false, length = 20)
    private AuthProvider authProvider = AuthProvider.PASSWORD;

    /**
     * Google's immutable {@code sub} claim — not the email. A Google account's
     * address can change; {@code sub} never does, so linking on email would
     * eventually point at the wrong person.
     */
    @Column(name = "google_subject", length = 64)
    private String googleSubject;

    // --- Reliability ---------------------------------------------------

    @Column(name = "reliability_score", nullable = false)
    private int reliabilityScore = 80;

    @Column(name = "games_attended", nullable = false)
    private int gamesAttended = 0;

    @Column(name = "games_no_show", nullable = false)
    private int gamesNoShow = 0;

    @Column(name = "games_late_cancel", nullable = false)
    private int gamesLateCancel = 0;

    @Column(name = "games_early_cancel", nullable = false)
    private int gamesEarlyCancel = 0;

    @Column(name = "reliability_updated_at")
    private Instant reliabilityUpdatedAt;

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

    /** Signed in with Google, so there is no password to check. */
    public boolean isGoogleAccount() {
        return authProvider == AuthProvider.GOOGLE || googleSubject != null;
    }

    // --- getters / setters ---

    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean v) { this.emailVerified = v; }

    public String getVerificationToken() { return verificationToken; }
    public void setVerificationToken(String t) { this.verificationToken = t; }

    public Instant getVerificationExpiresAt() { return verificationExpiresAt; }
    public void setVerificationExpiresAt(Instant t) { this.verificationExpiresAt = t; }

    public Instant getVerificationSentAt() { return verificationSentAt; }
    public void setVerificationSentAt(Instant t) { this.verificationSentAt = t; }

    public int getVerificationResendCount() { return verificationResendCount; }
    public void setVerificationResendCount(int c) { this.verificationResendCount = c; }

    public AuthProvider getAuthProvider() { return authProvider; }
    public void setAuthProvider(AuthProvider p) { this.authProvider = p; }

    public String getGoogleSubject() { return googleSubject; }
    public void setGoogleSubject(String s) { this.googleSubject = s; }

    public int getReliabilityScore() { return reliabilityScore; }
    public void setReliabilityScore(int s) { this.reliabilityScore = s; }

    public int getGamesAttended() { return gamesAttended; }
    public void setGamesAttended(int n) { this.gamesAttended = n; }

    public int getGamesNoShow() { return gamesNoShow; }
    public void setGamesNoShow(int n) { this.gamesNoShow = n; }

    public int getGamesLateCancel() { return gamesLateCancel; }
    public void setGamesLateCancel(int n) { this.gamesLateCancel = n; }

    public int getGamesEarlyCancel() { return gamesEarlyCancel; }
    public void setGamesEarlyCancel(int n) { this.gamesEarlyCancel = n; }

    public Instant getReliabilityUpdatedAt() { return reliabilityUpdatedAt; }
    public void setReliabilityUpdatedAt(Instant t) { this.reliabilityUpdatedAt = t; }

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

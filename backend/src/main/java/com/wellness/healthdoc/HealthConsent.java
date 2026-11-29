package com.wellness.healthdoc;

import com.wellness.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * The user's explicit permission to process health documents. One row per user (shared primary key).
 * Flaw worth knowing: only the LATEST state is kept. A real compliance trail would be an append-only log of
 * grants and revocations, so you can prove what the user agreed to and when.
 */
@Entity
@Table(name = "health_consent")
public class HealthConsent {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "granted_at", nullable = false)
    private LocalDateTime grantedAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    protected HealthConsent() {}

    public HealthConsent(AppUser user, LocalDateTime now) {
        this.user = user;
        this.grantedAt = now;
    }

    public void grant(LocalDateTime now) {
        this.grantedAt = now;
        this.revokedAt = null;
    }

    public void revoke(LocalDateTime now) {
        if (revokedAt == null) {
            revokedAt = now; // revoking twice keeps the first revocation time
        }
    }

    public boolean isActive() { return revokedAt == null; }
    public Long getUserId() { return userId; }
    public LocalDateTime getGrantedAt() { return grantedAt; }
    public LocalDateTime getRevokedAt() { return revokedAt; }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof HealthConsent c && userId != null && userId.equals(c.userId));
    }

    @Override
    public int hashCode() { return getClass().hashCode(); }
}

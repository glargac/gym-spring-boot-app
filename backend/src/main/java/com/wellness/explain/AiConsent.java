package com.wellness.explain;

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
 * Permission to send a minimal description of the user's plan to an AI provider. One row per user.
 * It mirrors HealthConsent on purpose: they are different PURPOSES with different texts and can be given or withdrawn
 * independently. (The code is duplicated; a shared base class is the obvious refactor once there is a third purpose.)
 */
@Entity
@Table(name = "ai_consent")
public class AiConsent {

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

    protected AiConsent() {}

    public AiConsent(AppUser user, LocalDateTime now) {
        this.user = user;
        this.grantedAt = now;
    }

    public void grant(LocalDateTime now) {
        this.grantedAt = now;
        this.revokedAt = null;
    }

    public void revoke(LocalDateTime now) {
        if (revokedAt == null) {
            revokedAt = now;
        }
    }

    public boolean isActive() { return revokedAt == null; }
    public LocalDateTime getGrantedAt() { return grantedAt; }
    public LocalDateTime getRevokedAt() { return revokedAt; }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof AiConsent c && userId != null && userId.equals(c.userId));
    }

    @Override
    public int hashCode() { return getClass().hashCode(); }
}

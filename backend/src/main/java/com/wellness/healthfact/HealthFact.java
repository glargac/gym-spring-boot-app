package com.wellness.healthfact;

import com.wellness.healthdoc.HealthDocument;
import com.wellness.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Health data: no generated toString, never logged, owner-only. */
@Entity
@Table(name = "health_fact")
public class HealthFact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    /** Null for a fact the user typed in. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id")
    private HealthDocument document;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FactCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "body_area", length = 20)
    private BodyArea bodyArea;

    @Column(nullable = false, length = 120)
    private String label;

    @Column(length = 255)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FactStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FactSource source;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected HealthFact() {}

    private HealthFact(AppUser user, HealthDocument document, FactCategory category, BodyArea bodyArea, String label,
                       String detail, FactStatus status, FactSource source, LocalDateTime createdAt) {
        this.user = user;
        this.document = document;
        this.category = category;
        this.bodyArea = bodyArea;
        this.label = label;
        this.detail = detail;
        this.status = status;
        this.source = source;
        this.createdAt = createdAt;
    }

    /** Named factories say WHICH of the two ways a fact is born, and which status each starts in. */
    public static HealthFact proposed(AppUser user, HealthDocument document, ProposedFact fact, LocalDateTime now) {
        return new HealthFact(user, document, fact.category(), fact.bodyArea(), fact.label(), fact.detail(),
                FactStatus.PROPOSED, FactSource.EXTRACTED, now);
    }

    /** The user typed it themselves, so there is nothing to double-check: it starts CONFIRMED. */
    public static HealthFact manual(AppUser user, FactCategory category, BodyArea bodyArea, String label, String detail,
                                    LocalDateTime now) {
        return new HealthFact(user, null, category, bodyArea, label, detail, FactStatus.CONFIRMED, FactSource.MANUAL, now);
    }

    public void edit(FactCategory category, BodyArea bodyArea, String label, String detail) {
        this.category = category;
        this.bodyArea = bodyArea;
        this.label = label;
        this.detail = detail;
    }

    /** Allowed from PROPOSED or REJECTED (the user changed their mind). Confirming twice is harmless. */
    public void confirm() {
        this.status = FactStatus.CONFIRMED;
    }

    /** Allowed from PROPOSED or CONFIRMED (withdrawing a confirmation). */
    public void reject() {
        this.status = FactStatus.REJECTED;
    }

    public Long getId() { return id; }
    public HealthDocument getDocument() { return document; }
    public FactCategory getCategory() { return category; }
    public BodyArea getBodyArea() { return bodyArea; }
    public String getLabel() { return label; }
    public String getDetail() { return detail; }
    public FactStatus getStatus() { return status; }
    public FactSource getSource() { return source; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof HealthFact f && id != null && id.equals(f.id));
    }

    @Override
    public int hashCode() { return getClass().hashCode(); }
}

package com.wellness.healthdoc;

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

/** Health data: never log its text, never expose it to anyone but its owner. */
@Entity
@Table(name = "health_document")
public class HealthDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus status;

    @Column(name = "extracted_text", length = 100_000)
    private String extractedText;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    // Set by the application (through an injected Clock), so the object already has it in the 202 response.
    // The DB default stays as a safety net for rows inserted by hand.
    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private LocalDateTime uploadedAt;

    protected HealthDocument() {}

    public HealthDocument(AppUser user, String originalFilename, long sizeBytes, LocalDateTime uploadedAt) {
        this.user = user;
        this.uploadedAt = uploadedAt;
        this.originalFilename = originalFilename;
        this.sizeBytes = sizeBytes;
        this.status = DocumentStatus.PROCESSING;
    }

    public void markExtracted(String text) {
        this.status = DocumentStatus.TEXT_EXTRACTED;
        this.extractedText = text;
        this.errorMessage = null;
    }

    public void markFailed(String reason) {
        this.status = DocumentStatus.FAILED;
        this.extractedText = null;
        this.errorMessage = reason.length() > 255 ? reason.substring(0, 255) : reason;
    }

    public Long getId() { return id; }
    /** Lazy: only read it inside a transaction. */
    public AppUser getUser() { return user; }
    public String getOriginalFilename() { return originalFilename; }
    public long getSizeBytes() { return sizeBytes; }
    public DocumentStatus getStatus() { return status; }
    public String getExtractedText() { return extractedText; }
    public String getErrorMessage() { return errorMessage; }
    public LocalDateTime getUploadedAt() { return uploadedAt; }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof HealthDocument d && id != null && id.equals(d.id));
    }

    @Override
    public int hashCode() { return getClass().hashCode(); }

    // No toString on purpose: a generated one would print the health text.
}

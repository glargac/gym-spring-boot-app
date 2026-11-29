package com.wellness.healthfact;

import java.time.LocalDateTime;

/** What the API returns. documentId/documentFilename are null for a fact the user typed in. */
public record FactView(Long id, Long documentId, String documentFilename, FactSource source, FactCategory category,
                       BodyArea bodyArea, String bodyAreaName, String label, String detail, FactStatus status,
                       LocalDateTime createdAt) {

    /** Call inside a transaction: the document is lazy and open-in-view is off. */
    static FactView from(HealthFact f) {
        var document = f.getDocument();
        return new FactView(f.getId(), document == null ? null : document.getId(),
                document == null ? null : document.getOriginalFilename(), f.getSource(), f.getCategory(),
                f.getBodyArea(), f.getBodyArea() == null ? null : f.getBodyArea().displayName(), f.getLabel(),
                f.getDetail(), f.getStatus(), f.getCreatedAt());
    }
}

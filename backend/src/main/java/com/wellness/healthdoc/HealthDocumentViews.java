package com.wellness.healthdoc;

import java.time.LocalDateTime;

/** Read models. The list shows summaries (no text); the text comes only from the single-document endpoint. */
public final class HealthDocumentViews {

    private HealthDocumentViews() {}

    public record Summary(Long id, String filename, long sizeBytes, DocumentStatus status, String errorMessage,
                          LocalDateTime uploadedAt, int characters) {

        static Summary from(HealthDocument d) {
            int characters = d.getExtractedText() == null ? 0 : d.getExtractedText().length();
            return new Summary(d.getId(), d.getOriginalFilename(), d.getSizeBytes(), d.getStatus(),
                    d.getErrorMessage(), d.getUploadedAt(), characters);
        }
    }

    public record Detail(Summary summary, String extractedText) {

        static Detail from(HealthDocument d) {
            return new Detail(Summary.from(d), d.getExtractedText());
        }
    }
}

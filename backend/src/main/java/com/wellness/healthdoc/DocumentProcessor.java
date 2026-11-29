package com.wellness.healthdoc;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Does the slow part (text extraction) off the request thread.
 *
 * Why a SEPARATE bean from HealthDocumentService: @Async works through a Spring proxy, and a method called from
 * inside its own class bypasses the proxy (self-invocation), so it would silently run synchronously.
 */
@Component
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);

    private final List<TextExtractor> extractors; // injected sorted by @Order
    private final HealthDocumentRepository documents;
    private final TransactionTemplate transaction;

    public DocumentProcessor(List<TextExtractor> extractors, HealthDocumentRepository documents,
                             TransactionTemplate transaction) {
        this.extractors = extractors;
        this.documents = documents;
        this.transaction = transaction;
    }

    @Async("documentExecutor")
    public void process(Long documentId, byte[] content) {
        String text = null;
        String failure = null;

        // The slow work runs OUTSIDE any transaction, so a database connection is not held while a PDF is parsed.
        try {
            TextExtractor extractor = extractors.stream().filter(e -> e.supports(content)).findFirst()
                    .orElseThrow(() -> new ExtractionException("Unsupported file type"));
            text = extractor.extract(content);
        } catch (ExtractionException e) {
            failure = e.getMessage();
        } catch (RuntimeException e) {
            // Log the type and the document id only: an exception message or stack trace could contain health text.
            log.warn("Extraction crashed for document {} ({})", documentId, e.getClass().getSimpleName());
            failure = "The document could not be processed";
        }

        String finalText = text;
        String finalFailure = failure;
        // Short transaction just to record the result. If the user deleted the document meanwhile, there is nothing to update.
        transaction.executeWithoutResult(status -> documents.findById(documentId).ifPresent(document -> {
            if (finalFailure == null) {
                document.markExtracted(finalText);
            } else {
                document.markFailed(finalFailure);
            }
        }));
    }
}

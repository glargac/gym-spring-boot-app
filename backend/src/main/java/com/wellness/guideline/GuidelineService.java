package com.wellness.guideline;

import com.wellness.catalog.DietTypeRepository;
import com.wellness.embedding.EmbeddingClient;
import com.wellness.embedding.EmbeddingDocument;
import com.wellness.embedding.EmbeddingException;
import com.wellness.healthdoc.ExtractionException;
import com.wellness.healthdoc.TextExtractor;
import com.wellness.web.ConflictException;
import com.wellness.web.DbErrors;
import com.wellness.web.InvalidFieldException;
import com.wellness.web.NotFoundException;
import com.wellness.web.ServiceUnavailableException;
import com.wellness.web.UnknownCodeException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** Ingestion: file -> text -> chunks -> vectors -> database. */
@Service
@Profile("postgres")
public class GuidelineService {

    static final int MAX_TITLE = 160;
    private static final Logger log = LoggerFactory.getLogger(GuidelineService.class);
    private static final String DUPLICATE = "A guideline with exactly this text is already stored";

    private final GuidelineRepository guidelines;
    private final DietTypeRepository dietTypes;
    private final List<TextExtractor> extractors;
    private final TextChunker chunker;
    private final EmbeddingClient embeddings;
    private final TransactionTemplate transaction;

    public GuidelineService(GuidelineRepository guidelines, DietTypeRepository dietTypes, List<TextExtractor> extractors,
                            TextChunker chunker, EmbeddingClient embeddings, TransactionTemplate transaction) {
        this.guidelines = guidelines;
        this.dietTypes = dietTypes;
        this.extractors = extractors;
        this.chunker = chunker;
        this.embeddings = embeddings;
        this.transaction = transaction;
    }

    /**
     * Not @Transactional on purpose: the embedding call can take seconds and no database connection may be held while
     * waiting. All the slow work comes first; one short transaction then stores the document and its chunks together.
     *
     * @param dietType code of the only diet this applies to; null or blank = every diet
     */
    public GuidelineSummary ingest(String title, String dietType, MultipartFile file) {
        String cleanTitle = title == null ? "" : title.replaceAll("\\s+", " ").strip();
        if (cleanTitle.isEmpty() || cleanTitle.length() > MAX_TITLE) {
            throw new InvalidFieldException("title", "A title of 1 to " + MAX_TITLE + " characters is required");
        }
        String diet = dietType == null || dietType.isBlank() ? null : dietType.strip();
        // A typo must be an error, never silently "every diet".
        if (diet != null && !dietTypes.existsById(diet)) {
            throw new UnknownCodeException("dietType", diet);
        }

        String text = extractText(file);
        String hash = sha256(text);
        // Cheap early answer that spends no embedding quota; the UNIQUE constraint below remains the real guard.
        if (guidelines.existsByContentHash(hash)) {
            throw new ConflictException(DUPLICATE);
        }
        if (!embeddings.isAvailable()) {
            throw new ServiceUnavailableException("No embedding model is configured, so guidelines cannot be added");
        }

        List<String> chunks = chunker.split(text);
        List<float[]> vectors = embed(cleanTitle, chunks);

        try {
            return transaction.execute(status -> {
                long id = guidelines.insertDocument(cleanTitle, diet, hash);
                guidelines.insertChunks(id, chunks, vectors, embeddings.model());
                return guidelines.findById(id).orElseThrow();
            });
        } catch (DataIntegrityViolationException e) {
            if (DbErrors.isUniqueViolation(e)) { // someone else stored the same text while we were embedding
                throw new ConflictException(DUPLICATE);
            }
            if (DbErrors.isForeignKeyViolation(e)) { // the diet type was deleted meanwhile
                throw new UnknownCodeException("dietType", diet);
            }
            throw e;
        }
    }

    public List<GuidelineSummary> list() {
        return guidelines.findAll();
    }

    public void delete(long id) {
        if (!guidelines.delete(id)) {
            throw new NotFoundException("Guideline " + id + " not found");
        }
    }

    private String extractText(MultipartFile file) {
        if (file.isEmpty()) {
            throw new InvalidFieldException("file", "The file is empty");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the uploaded file", e);
        }
        try {
            TextExtractor extractor = extractors.stream().filter(e -> e.supports(content)).findFirst()
                    .orElseThrow(() -> new ExtractionException(
                            "Unsupported file. Upload a PDF with selectable text or a UTF-8 .txt file"));
            return extractor.extract(content);
        } catch (ExtractionException e) {
            throw new InvalidFieldException("file", e.getMessage());
        }
    }

    private List<float[]> embed(String title, List<String> chunks) {
        try {
            return embeddings.embedDocuments(chunks.stream().map(c -> new EmbeddingDocument(title, c)).toList());
        } catch (EmbeddingException e) {
            log.warn("Guideline ingestion failed: {}", e.getMessage()); // messages are written to be safe to log
            throw new ServiceUnavailableException("The embedding service is not available right now. Nothing was stored");
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime provides SHA-256", e);
        }
    }
}

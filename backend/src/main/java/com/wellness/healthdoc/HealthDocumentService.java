package com.wellness.healthdoc;

import com.wellness.healthdoc.HealthDocumentViews.Detail;
import com.wellness.healthdoc.HealthDocumentViews.Summary;
import com.wellness.user.UserRepository;
import com.wellness.web.ConflictException;
import com.wellness.web.InvalidFieldException;
import com.wellness.web.NotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class HealthDocumentService {

    static final int MAX_DOCUMENTS_PER_USER = 10;

    private final HealthDocumentRepository documents;
    private final UserRepository users;
    private final ConsentService consent;
    private final DocumentProcessor processor;
    private final List<TextExtractor> extractors;
    private final Clock clock;

    public HealthDocumentService(HealthDocumentRepository documents, UserRepository users, ConsentService consent,
                                 DocumentProcessor processor, List<TextExtractor> extractors, Clock clock) {
        this.documents = documents;
        this.users = users;
        this.consent = consent;
        this.processor = processor;
        this.extractors = extractors;
        this.clock = clock;
    }

    /**
     * Not @Transactional on purpose: the row must be COMMITTED before the background worker looks for it.
     * Each repository call below runs in its own short transaction, and process() is started after the save returns.
     */
    public Summary upload(Long userId, MultipartFile file) {
        consent.requireActive(userId);
        if (file.isEmpty()) {
            throw new InvalidFieldException("file", "The file is empty");
        }
        if (documents.countByUserId(userId) >= MAX_DOCUMENTS_PER_USER) {
            throw new ConflictException("You can keep at most " + MAX_DOCUMENTS_PER_USER
                    + " health documents. Delete one first.");
        }

        byte[] content = read(file);
        // Reject unknown formats NOW (cheap, and the user gets an immediate answer); parsing happens in the background.
        if (extractors.stream().noneMatch(e -> e.supports(content))) {
            throw new InvalidFieldException("file", "Unsupported file. Upload a PDF with selectable text or a UTF-8 .txt file");
        }

        var user = users.findById(userId).orElseThrow(() -> new NotFoundException("User " + userId + " not found"));
        HealthDocument document = documents.save(new HealthDocument(user, safeName(file.getOriginalFilename()), content.length, LocalDateTime.now(clock)));

        try {
            processor.process(document.getId(), content);
        } catch (TaskRejectedException e) {
            // The bounded queue is full: say so honestly rather than leaving the document PROCESSING forever.
            document.markFailed("The server is busy. Please upload again in a moment");
            documents.save(document);
        }
        return Summary.from(document);
    }

    @Transactional(readOnly = true)
    public List<Summary> list(Long userId) {
        return documents.findByUserIdOrderByIdDesc(userId).stream().map(Summary::from).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(Long userId, Long documentId) {
        return Detail.from(find(userId, documentId));
    }

    @Transactional
    public void delete(Long userId, Long documentId) {
        documents.delete(find(userId, documentId));
    }

    /** "Delete everything": removes every document (and with it the extracted text) of this user. */
    @Transactional
    public void deleteAll(Long userId) {
        documents.deleteByUserId(userId);
    }

    private HealthDocument find(Long userId, Long documentId) {
        // 404 (not 403) for someone else's id: do not reveal that the document exists.
        return documents.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new NotFoundException("Document " + documentId + " not found"));
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the uploaded file", e);
        }
    }

    /** The name is only a label for the UI. Strip any path (browsers can send "C:\\fakepath\\x.pdf") and limit its length. */
    static String safeName(String original) {
        if (original == null || original.isBlank()) {
            return "document";
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).strip();
        if (name.isEmpty()) {
            return "document";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }
}

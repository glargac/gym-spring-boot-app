package com.wellness.healthfact;

import com.wellness.healthdoc.ConsentService;
import com.wellness.healthdoc.HealthDocument;
import com.wellness.healthdoc.HealthDocumentRepository;
import com.wellness.user.UserRepository;
import com.wellness.web.ConflictException;
import com.wellness.web.InvalidFieldException;
import com.wellness.web.NotFoundException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HealthFactService {

    static final int MAX_FACTS_PER_USER = 200;

    private final HealthFactRepository facts;
    private final HealthDocumentRepository documents;
    private final UserRepository users;
    private final ConsentService consent;
    private final List<FactExtractor> extractors; // every implementation, sorted by @Order
    private final Clock clock;

    public HealthFactService(HealthFactRepository facts, HealthDocumentRepository documents, UserRepository users,
                             ConsentService consent, List<FactExtractor> extractors, Clock clock) {
        this.facts = facts;
        this.documents = documents;
        this.users = users;
        this.consent = consent;
        this.extractors = extractors;
        this.clock = clock;
    }

    // ------------------------------------------------ proposals (called by the background worker) ------------------------------------------------

    /**
     * Runs every extractor on the document's text and stores the results as PROPOSED facts.
     * Several extractors may find the same thing, so results are merged by (category, area, label): the first one wins.
     * Anything this document already has (in ANY status) is skipped, so running it again never duplicates a fact or
     * brings back one the user rejected.
     */
    @Transactional
    public int proposeFor(Long documentId) {
        HealthDocument document = documents.findById(documentId).orElse(null);
        if (document == null || document.getExtractedText() == null) {
            return 0; // deleted meanwhile, or extraction failed: nothing to look at
        }
        Set<String> alreadyThere = new HashSet<>();
        for (HealthFact existing : facts.findByDocumentId(documentId)) {
            alreadyThere.add(key(existing.getCategory(), existing.getBodyArea(), existing.getLabel()));
        }
        Map<String, ProposedFact> merged = new LinkedHashMap<>();
        for (FactExtractor extractor : extractors) {
            for (ProposedFact fact : extractor.extract(document.getExtractedText())) {
                String key = key(fact.category(), fact.bodyArea(), fact.label());
                if (!alreadyThere.contains(key)) {
                    merged.putIfAbsent(key, fact);
                }
            }
        }
        LocalDateTime now = LocalDateTime.now(clock);
        var user = document.getUser();
        List<HealthFact> created = merged.values().stream().map(f -> HealthFact.proposed(user, document, f, now)).toList();
        facts.saveAll(created);
        return created.size();
    }

    /**
     * "Find facts again" for a document that is already stored (for example uploaded before this feature existed, or
     * after the extractor improved). Stale PROPOSALS are dropped and re-created; what the user already decided stays.
     */
    @Transactional
    public List<FactView> refresh(Long userId, Long documentId) {
        consent.requireActive(userId);
        documents.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new NotFoundException("Document " + documentId + " not found"));
        facts.deleteAll(facts.findByUserIdAndDocumentIdAndStatus(userId, documentId, FactStatus.PROPOSED));
        facts.flush();
        proposeFor(documentId);
        return facts.findByDocumentId(documentId).stream().map(FactView::from).toList();
    }

    private static String key(FactCategory category, BodyArea area, String label) {
        return category + "|" + area + "|" + label;
    }

    // ------------------------------------------------ what the user sees and decides ------------------------------------------------

    @Transactional(readOnly = true)
    public List<FactView> list(Long userId) {
        return facts.findByUserIdOrderByIdDesc(userId).stream().map(FactView::from).toList();
    }

    /** The facts a plan may use: ONLY the ones the user confirmed. The rules engine will call this. */
    @Transactional(readOnly = true)
    public List<HealthFact> confirmed(Long userId) {
        return facts.findByUserIdAndStatusOrderById(userId, FactStatus.CONFIRMED);
    }

    @Transactional
    public FactView add(Long userId, FactRequest request) {
        consent.requireActive(userId); // storing health data needs permission, even when the user types it
        validate(request);
        if (facts.countByUserId(userId) >= MAX_FACTS_PER_USER) {
            throw new ConflictException("You can keep at most " + MAX_FACTS_PER_USER + " health facts. Delete some first.");
        }
        var user = users.findById(userId).orElseThrow(() -> new NotFoundException("User " + userId + " not found"));
        HealthFact fact = HealthFact.manual(user, request.category(), request.bodyArea(), request.label().strip(),
                blankToNull(request.detail()), LocalDateTime.now(clock));
        return FactView.from(facts.save(fact));
    }

    @Transactional
    public FactView edit(Long userId, Long factId, FactRequest request) {
        validate(request);
        HealthFact fact = find(userId, factId);
        fact.edit(request.category(), request.bodyArea(), request.label().strip(), blankToNull(request.detail()));
        return FactView.from(fact);
    }

    @Transactional
    public FactView confirm(Long userId, Long factId) {
        HealthFact fact = find(userId, factId);
        fact.confirm();
        return FactView.from(fact);
    }

    @Transactional
    public FactView reject(Long userId, Long factId) {
        HealthFact fact = find(userId, factId);
        fact.reject();
        return FactView.from(fact);
    }

    /** "Confirm all" for one document: only its PROPOSED facts change; anything already rejected stays rejected. */
    @Transactional
    public List<FactView> confirmAllFrom(Long userId, Long documentId) {
        List<HealthFact> proposed = facts.findByUserIdAndDocumentIdAndStatus(userId, documentId, FactStatus.PROPOSED);
        proposed.forEach(HealthFact::confirm);
        return proposed.stream().map(FactView::from).toList();
    }

    @Transactional
    public void delete(Long userId, Long factId) {
        facts.delete(find(userId, factId));
    }

    @Transactional
    public void deleteAll(Long userId) {
        facts.deleteByUserId(userId);
    }

    private HealthFact find(Long userId, Long factId) {
        // 404 (not 403) for someone else's id: do not reveal that it exists.
        return facts.findByIdAndUserId(factId, userId).orElseThrow(() -> new NotFoundException("Fact " + factId + " not found"));
    }

    /** An injury without a body area could never protect anything, so it is refused here (choose GENERAL if unsure). */
    private static void validate(FactRequest request) {
        if (request.category() == FactCategory.INJURY && request.bodyArea() == null) {
            throw new InvalidFieldException("bodyArea", "An injury needs a body area (choose General if you are not sure)");
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}

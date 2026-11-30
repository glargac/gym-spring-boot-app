package com.wellness.explain;

import com.wellness.explain.ExplanationResponse.Source;
import com.wellness.guideline.GuidelineMatch;
import com.wellness.llm.LlmClient;
import com.wellness.llm.LlmException;
import com.wellness.plan.RecommendationService;
import com.wellness.web.ConflictException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns the (already safe) plan into a friendly explanation. The model WRITES, it never DECIDES: which exercises
 * are in the plan was settled by the rules engine before this class runs, and the answer is checked afterwards.
 *
 * Not @Transactional on purpose: the HTTP call to the provider can take seconds, and a database connection must not be
 * held while waiting for it. recommend() runs its own short read-only transaction and returns plain data.
 */
@Service
public class ExplanationService {

    private static final Logger log = LoggerFactory.getLogger(ExplanationService.class);
    private static final int MAX_ATTEMPTS = 2; // the first answer, plus one retry after a rejected one

    private final AiConsentService consent;
    private final ExplanationRateLimiter limiter;
    private final RecommendationService recommendations;
    private final PromptBuilder prompts;
    private final ExplanationValidator validator;
    private final TemplateExplainer template;
    private final LlmClient llm;
    private final GuidanceFinder guidanceFinder;

    public ExplanationService(AiConsentService consent, ExplanationRateLimiter limiter, RecommendationService recommendations,
                              PromptBuilder prompts, ExplanationValidator validator, TemplateExplainer template, LlmClient llm,
                              GuidanceFinder guidanceFinder) {
        this.consent = consent;
        this.limiter = limiter;
        this.recommendations = recommendations;
        this.prompts = prompts;
        this.validator = validator;
        this.template = template;
        this.llm = llm;
        this.guidanceFinder = guidanceFinder;
    }

    public ExplanationResponse explain(Long userId) {
        consent.requireActive(userId); // nothing leaves the app without the user's explicit yes, for THIS purpose

        ExplanationInput input = ExplanationInput.from(recommendations.recommend(userId));
        if (input.workoutName() == null && input.mealPlanName() == null) {
            throw new ConflictException("There is no plan to explain yet.");
        }

        if (!llm.isAvailable()) {
            return fallback(input, "No AI service is configured on this server, so this is a standard summary.");
        }
        limiter.acquire(userId); // only calls that really reach the provider count against the limit

        // After the limiter: searching also calls the provider. Once per request, so a retry reuses it.
        List<GuidelineMatch> guidance = guidanceFinder.find(userId, input);
        List<String> sources = guidance.stream().map(GuidelineMatch::title).distinct().toList();

        String reminder = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                String answer = llm.generate(prompts.build(input, guidance, reminder)).strip();
                List<String> problems = validator.validate(answer, input.removedNames());
                if (problems.isEmpty()) {
                    return new ExplanationResponse(answer, Source.AI, llm.name(), null, ExplanationResponse.DISCLAIMER, sources);
                }
                // Log only the generic problem list, never the answer or the prompt (health-derived text).
                log.info("AI explanation rejected on attempt {}: {}", attempt, problems);
                reminder = PromptBuilder.RETRY_REMINDER;
            } catch (LlmException e) {
                log.warn("AI explanation failed: {}", e.getMessage()); // messages are written to be safe to log
                return fallback(input, "The AI service is not available right now, so this is a standard summary.");
            }
        }
        return fallback(input, "The AI answer did not pass our safety checks, so this is a standard summary.");
    }

    private ExplanationResponse fallback(ExplanationInput input, String note) {
        return new ExplanationResponse(template.explain(input), Source.TEMPLATE, null, note, ExplanationResponse.DISCLAIMER, List.of());
    }
}

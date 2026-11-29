package com.wellness.safety;

import com.wellness.healthfact.BodyArea;
import com.wellness.healthfact.FactCategory;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The rules engine. It does not know about plans, HTTP or the database: given an exercise (or its absence) and the
 * user's CONFIRMED facts it says whether the exercise may stay. RecommendationService does the plumbing.
 */
@Component
public class SafetyEngine {

    /**
     * @param allowed   false = remove the exercise
     * @param checked   false = nothing was known about the exercise, so no rule could look at it
     * @param objections why it was removed (empty when allowed)
     */
    public record Verdict(boolean allowed, boolean checked, List<Objection> objections) {

        /** The reasons in words, for the plan. */
        public List<String> reasons() {
            return objections.stream().map(Objection::reason).toList();
        }

        /** The distinct body areas involved, in the order they were found. */
        public List<BodyArea> areas() {
            return objections.stream().map(Objection::area).distinct().toList();
        }
    }

    private final List<SafetyRule> rules; // every implementation, sorted by @Order

    public SafetyEngine(List<SafetyRule> rules) {
        this.rules = rules;
    }

    /**
     * @param profile null when the exercise has no profile ("unknown"). Unknown exercises are NOT removed (that would
     *                make a newly added exercise vanish for everyone) but they are reported as unchecked.
     */
    public Verdict evaluate(ExerciseProfile profile, List<SafetyFact> confirmedFacts) {
        if (profile == null) {
            return new Verdict(true, false, List.of());
        }
        List<Objection> objections = new ArrayList<>();
        for (SafetyRule rule : rules) {
            objections.addAll(rule.objections(profile, confirmedFacts));
        }
        return new Verdict(objections.isEmpty(), true, List.copyOf(objections));
    }

    /** True when at least one confirmed fact could actually remove something (otherwise "unchecked" is not worth mentioning). */
    public boolean hasEnforceableFacts(List<SafetyFact> confirmedFacts) {
        return confirmedFacts.stream().anyMatch(f -> isRestrictive(f) && f.hasSpecificArea());
    }

    /**
     * Confirmed injuries/restrictions that name no specific body area cannot be matched against exercises. Never
     * ignore them silently: say what was NOT applied so the user knows to check with a professional.
     */
    public List<String> unenforceable(List<SafetyFact> confirmedFacts) {
        return confirmedFacts.stream()
                .filter(f -> isRestrictive(f) && !f.hasSpecificArea())
                .map(f -> "Your confirmed fact \"" + f.label() + "\" has no specific body area, so it could not be applied to the "
                        + "exercises automatically. Please check the plan with a professional.")
                .toList();
    }

    private static boolean isRestrictive(SafetyFact fact) {
        return fact.category() == FactCategory.INJURY || fact.category() == FactCategory.RESTRICTION;
    }
}

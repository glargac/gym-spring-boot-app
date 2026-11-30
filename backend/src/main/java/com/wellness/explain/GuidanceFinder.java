package com.wellness.explain;

import com.wellness.guideline.GuidelineMatch;
import com.wellness.guideline.GuidelineRetriever;
import com.wellness.user.PreferenceService;
import com.wellness.user.PreferencesResponse;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Finds the general nutrition guidance that goes with a plan.
 *
 * The search text leaves the app (the embedding provider reads it), so it is built from three things only: the goal,
 * the diet and the meal descriptions written by the admin. No health facts, no body areas, no identity and none of the
 * user's free text (excluded foods).
 */
@Component
public class GuidanceFinder {

    private final PreferenceService preferences;
    private final GuidelineRetriever retriever;
    private final ExplanationValidator validator;

    public GuidanceFinder(PreferenceService preferences, GuidelineRetriever retriever, ExplanationValidator validator) {
        this.preferences = preferences;
        this.retriever = retriever;
        this.validator = validator;
    }

    public List<GuidelineMatch> find(Long userId, ExplanationInput plan) {
        if (plan.mealPlanName() == null) {
            return List.of(); // the guidance is about nutrition: without meals there is nothing to support
        }
        PreferencesResponse preference = preferences.get(userId);
        String query = "Nutrition guidance. Goal: " + words(preference.goalCode())
                + ". Diet: " + words(preference.dietTypeCode())
                + ". Meals: " + plan.meals().stream().map(ExplanationInput.Meal::description).collect(Collectors.joining("; "));

        return retriever.retrieve(query, preference.dietTypeCode()).stream()
                // A guideline naming a removed exercise must not reach the model: it would invite it back.
                .filter(g -> !validator.mentionsAny(g.title() + "\n" + g.content(), plan.removedNames()))
                .toList();
    }

    private static String words(String code) {
        return code.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}

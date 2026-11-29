package com.wellness.explain;

import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The explanation written by CODE: no AI, no network, always available. It is the fallback when there is no API key,
 * the provider fails, or the model's answer does not pass the validator, so the feature never simply breaks.
 */
@Component
public class TemplateExplainer {

    public String explain(ExplanationInput in) {
        StringBuilder text = new StringBuilder();
        if (in.workoutName() != null) {
            int exercises = in.days().stream().mapToInt(d -> d.exercises().size()).sum();
            text.append("Your workout is \"").append(in.workoutName()).append("\": ").append(in.daysPerWeek())
                    .append(" days a week with ").append(exercises).append(" exercises in total. ")
                    .append(in.days().stream().map(d -> "Day " + d.index() + " focuses on " + d.focus().toLowerCase(Locale.ROOT))
                            .collect(Collectors.joining(", "))).append(". ");
            if (in.removedCount() > 0) {
                text.append("To protect your ").append(String.join(", ", in.adjustedAreas()).toLowerCase(Locale.ROOT))
                        .append(", ").append(in.removedCount()).append(in.removedCount() == 1 ? " exercise was" : " exercises were")
                        .append(" taken out of the standard plan. Ask a qualified professional about suitable alternatives. ");
            }
        }
        if (in.mealPlanName() != null) {
            text.append("Your meal plan is \"").append(in.mealPlanName()).append("\"");
            if (in.targetKcal() != null) {
                text.append(", set to about ").append(in.targetKcal()).append(" kcal a day");
            }
            text.append(", spread over ").append(in.meals().size()).append(" meals. ");
        }
        return text.toString().strip();
    }
}

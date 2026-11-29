package com.wellness.safety;

import com.wellness.healthfact.FactCategory;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Same idea for a doctor's restriction ("avoid heavy spinal loading"): the matching exercises are removed. */
@Component
@Order(2)
public class RestrictionRule implements SafetyRule {

    @Override
    public List<Objection> objections(ExerciseProfile exercise, List<SafetyFact> confirmedFacts) {
        return confirmedFacts.stream()
                .filter(f -> f.category() == FactCategory.RESTRICTION && f.hasSpecificArea())
                .filter(f -> exercise.getStresses().contains(f.bodyArea()))
                .map(f -> new Objection(f.bodyArea(), "it loads your " + f.bodyArea().displayName().toLowerCase() + " and you confirmed the restriction: " + f.label()))
                .toList();
    }
}

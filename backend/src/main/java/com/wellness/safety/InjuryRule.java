package com.wellness.safety;

import com.wellness.healthfact.FactCategory;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** An exercise that loads the body area of a CONFIRMED injury is removed. Conservative: it does not judge severity. */
@Component
@Order(1)
public class InjuryRule implements SafetyRule {

    @Override
    public List<Objection> objections(ExerciseProfile exercise, List<SafetyFact> confirmedFacts) {
        return confirmedFacts.stream()
                .filter(f -> f.category() == FactCategory.INJURY && f.hasSpecificArea())
                .filter(f -> exercise.getStresses().contains(f.bodyArea()))
                .map(f -> new Objection(f.bodyArea(), "it loads your " + f.bodyArea().displayName().toLowerCase() + " and you confirmed: " + f.label()))
                .toList();
    }
}

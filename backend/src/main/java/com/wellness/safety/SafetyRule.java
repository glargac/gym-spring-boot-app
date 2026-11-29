package com.wellness.safety;

import java.util.List;

/**
 * Strategy: one safety rule. The engine receives every implementation (sorted by @Order) and an exercise is removed
 * as soon as ONE rule objects. A new rule (say, for a medical condition) is a new class and nothing else changes.
 *
 * Rules are deterministic code on purpose: unlike an instruction given to an LLM, a filter cannot be talked out of
 * its decision, and the same input always gives the same answer.
 */
public interface SafetyRule {

    /** The objections this rule has to the exercise (area + reason in words the user will read). Empty list = no objection. */
    List<Objection> objections(ExerciseProfile exercise, List<SafetyFact> confirmedFacts);
}

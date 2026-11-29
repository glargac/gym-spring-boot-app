package com.wellness.safety;

import com.wellness.healthfact.BodyArea;
import com.wellness.healthfact.FactCategory;

/**
 * The only part of a health fact the rules may look at. It is a plain value, not the JPA entity, so rules are pure
 * functions that can be unit-tested with no database, and the engine can never touch a fact by accident.
 * Only CONFIRMED facts are ever turned into a SafetyFact.
 */
public record SafetyFact(FactCategory category, BodyArea bodyArea, String label) {

    /** True when the fact names a concrete place a rule can match against exercises. GENERAL / missing cannot. */
    public boolean hasSpecificArea() {
        return bodyArea != null && bodyArea != BodyArea.GENERAL;
    }
}

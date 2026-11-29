package com.wellness.healthfact;

/**
 * What an extractor suggests. It is a plain value (no id, no status, no owner) because it has not been accepted by
 * anyone yet: turning it into a stored PROPOSED fact is the service's job.
 *
 * @param bodyArea may be null (a measurement such as blood pressure belongs to no body part)
 * @param detail   the evidence: the line or sentence it came from, so the user can judge it
 */
public record ProposedFact(FactCategory category, BodyArea bodyArea, String label, String detail) {
}

package com.wellness.healthfact;

import java.util.List;

/**
 * Strategy: one way of proposing facts from the text of a health document.
 * Today there is a rule-based implementation; an LLM-based one can be added later behind this same interface and the
 * service will run both and merge the answers. Whatever an extractor says is only a PROPOSAL: the user confirms it.
 */
public interface FactExtractor {

    /** Pure function of the text: no database, no network, easy to test. Returns an empty list when nothing is found. */
    List<ProposedFact> extract(String text);
}

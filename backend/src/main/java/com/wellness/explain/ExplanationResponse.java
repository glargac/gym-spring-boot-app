package com.wellness.explain;

import java.util.List;

/**
 * @param source     AI = written by a language model and approved by our checks; TEMPLATE = written by code
 * @param model      the model that wrote it (null for TEMPLATE)
 * @param note       why a TEMPLATE was used (null for AI); never contains technical details
 * @param disclaimer always shown by the client
 * @param sources    titles of the guidelines GIVEN to the model (not proof that it used them); empty for TEMPLATE
 */
public record ExplanationResponse(String text, Source source, String model, String note, String disclaimer,
                                  List<String> sources) {

    public enum Source { AI, TEMPLATE }

    static final String DISCLAIMER = "This is wellness guidance, not medical advice. Ask a doctor or another qualified "
            + "professional about any health concern.";
}

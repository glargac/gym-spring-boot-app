package com.wellness.llm;

/**
 * What is sent to the model. systemInstruction = the rules it must follow; userPrompt = the data to work on.
 * Keeping them apart matters: data is placed ONLY in the user part, so text inside the data cannot pose as an instruction.
 * The toString is overridden on purpose: the prompt contains health-derived plan data and must never end up in a log line.
 */
public record LlmRequest(String systemInstruction, String userPrompt) {

    @Override
    public String toString() {
        return "LlmRequest[...]";
    }
}

package com.wellness.explain;

/** The user has not agreed to send their plan to an AI provider. Reported as 409 so the client can show the consent step. */
public class AiConsentRequiredException extends RuntimeException {

    public AiConsentRequiredException() {
        super("Your permission to use an AI provider is required. Grant it first.");
    }
}

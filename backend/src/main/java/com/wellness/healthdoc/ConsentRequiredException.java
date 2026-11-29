package com.wellness.healthdoc;

/** Health data may only be processed after the user said yes. Reported as 409 so the client can show the consent step. */
public class ConsentRequiredException extends RuntimeException {

    public ConsentRequiredException() {
        super("Consent to process health documents is required. Grant it first.");
    }
}

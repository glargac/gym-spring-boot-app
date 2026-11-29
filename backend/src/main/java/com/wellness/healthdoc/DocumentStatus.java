package com.wellness.healthdoc;

/** PROCESSING is the state while the background worker extracts the text; clients poll until it changes. */
public enum DocumentStatus { PROCESSING, TEXT_EXTRACTED, FAILED }

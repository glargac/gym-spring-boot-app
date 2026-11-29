package com.wellness.web;

/** The user is asking too often (cost and abuse control). Reported as 429. */
public class TooManyRequestsException extends RuntimeException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}

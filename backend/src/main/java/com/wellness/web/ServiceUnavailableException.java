package com.wellness.web;

/** Something this request depends on (an external service, a missing configuration) is not there. Reported as 503. */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}

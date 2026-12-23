package com.souldealers.lastseen.shared;

/** The configured file storage cannot issue download URLs. Rendered as 503. */
public class FileAccessUnavailableException extends RuntimeException {

    public FileAccessUnavailableException(String message) {
        super(message);
    }
}

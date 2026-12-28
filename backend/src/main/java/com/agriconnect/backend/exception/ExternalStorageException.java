package com.agriconnect.backend.exception;

public class ExternalStorageException extends RuntimeException {

    public ExternalStorageException(String message) {
        super(message);
    }

    public ExternalStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}

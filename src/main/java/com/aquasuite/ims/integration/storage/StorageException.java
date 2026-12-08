package com.aquasuite.ims.integration.storage;

import lombok.Getter;

@Getter
public class StorageException extends RuntimeException {

    public enum FailureReason {
        INVALID_FILE,
        TOO_LARGE,
        STORAGE_UNAVAILABLE,
        IO_ERROR,
        NOT_FOUND
    }

    private final FailureReason reason;

    public StorageException(FailureReason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public StorageException(FailureReason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }
}

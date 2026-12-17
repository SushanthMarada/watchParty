package com.watchparty.contracts.errors;

public class WatchPartyException extends RuntimeException {
    private final ErrorCode errorCode;

    public WatchPartyException(ErrorCode errorCode, String message) {
        super("[" + (errorCode != null ? errorCode.name() : "ERROR") + "] " + message);
        this.errorCode = errorCode;
    }

    public WatchPartyException(ErrorCode errorCode, String message, Throwable cause) {
        super("[" + (errorCode != null ? errorCode.name() : "ERROR") + "] " + message, cause);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}

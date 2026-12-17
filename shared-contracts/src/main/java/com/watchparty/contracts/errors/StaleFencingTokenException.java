package com.watchparty.contracts.errors;

public class StaleFencingTokenException extends WatchPartyException {
    public StaleFencingTokenException(String message) {
        super(ErrorCode.ERR_STALE_OWNERSHIP_EPOCH, message);
    }
}

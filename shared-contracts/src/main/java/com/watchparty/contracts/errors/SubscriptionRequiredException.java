package com.watchparty.contracts.errors;

public class SubscriptionRequiredException extends WatchPartyException {
    public SubscriptionRequiredException(String message) {
        super(ErrorCode.ERR_SUBSCRIPTION_REQUIRED, message);
    }
}

package com.watchparty.contracts.errors;

public class UnauthorizedDeviceException extends WatchPartyException {
    public UnauthorizedDeviceException(String message) {
        super(ErrorCode.ERR_PRIMARY_DEVICE_REQUIRED, message);
    }

    public UnauthorizedDeviceException(ErrorCode code, String message) {
        super(code, message);
    }
}

package com.watchparty.contracts.errors;

public class RoomNotFoundException extends WatchPartyException {
    public RoomNotFoundException(String message) {
        super(ErrorCode.ERR_ROOM_NOT_FOUND, message);
    }
}

package com.watchparty.contracts.errors;

public class RoomCapacityExceededException extends WatchPartyException {
    public RoomCapacityExceededException(String message) {
        super(ErrorCode.ERR_ROOM_CAPACITY_EXCEEDED, message);
    }
}

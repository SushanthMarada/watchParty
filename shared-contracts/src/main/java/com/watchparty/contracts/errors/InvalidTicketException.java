package com.watchparty.contracts.errors;

public class InvalidTicketException extends WatchPartyException {
    public InvalidTicketException(String message) {
        super(ErrorCode.ERR_INVALID_TICKET, message);
    }
}

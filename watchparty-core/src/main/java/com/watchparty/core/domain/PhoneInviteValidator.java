package com.watchparty.core.domain;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.WatchPartyException;
import org.springframework.stereotype.Component;

@Component
public class PhoneInviteValidator {

    public boolean isValidE164(String phoneNumber) {
        return phoneNumber != null && !phoneNumber.trim().isEmpty();
    }

    public String sanitizeAndValidate(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            throw new WatchPartyException(
                    ErrorCode.ERR_INVALID_PHONE_FORMAT,
                    "Phone number or username cannot be blank"
            );
        }
        return phoneNumber.trim();
    }
}

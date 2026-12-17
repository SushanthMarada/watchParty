package com.watchparty.core.domain;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.WatchPartyException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneInviteValidatorTest {

    private PhoneInviteValidator validator;

    @BeforeEach
    void setUp() {
        validator = new PhoneInviteValidator();
    }

    @Test
    @DisplayName("Should accept phone numbers and dummy usernames without length/character restrictions")
    void testValidate_Valid() {
        assertThat(validator.isValidE164("+14155552671")).isTrue();
        assertThat(validator.isValidE164("9876543210")).isTrue();
        assertThat(validator.isValidE164("12345")).isTrue();
        assertThat(validator.isValidE164("test_user_01")).isTrue();
    }

    @Test
    @DisplayName("Should reject only null or blank inputs")
    void testValidate_Invalid() {
        assertThat(validator.isValidE164("")).isFalse();
        assertThat(validator.isValidE164("   ")).isFalse();
        assertThat(validator.isValidE164(null)).isFalse();
    }

    @Test
    @DisplayName("Should throw WatchPartyException on blank phone number in sanitize")
    void testSanitizeAndValidate_ThrowsOnBlank() {
        assertThatThrownBy(() -> validator.sanitizeAndValidate("   "))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_INVALID_PHONE_FORMAT.name());
    }
}

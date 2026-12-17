package com.watchparty.gateway.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.UserRole;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.InvalidTicketException;
import com.watchparty.contracts.models.ConnectionTicket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketValidatorTest {

    @Mock
    private ReactiveStringRedisTemplate redisTemplate;

    @Mock
    private ReactiveValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private TicketValidator ticketValidator;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        ticketValidator = new TicketValidator(redisTemplate, objectMapper);
    }

    @Test
    @DisplayName("Should successfully validate and consume valid connection ticket")
    void testValidateTicket_Success() throws Exception {
        ConnectionTicket ticket = ConnectionTicket.builder()
                .ticketId("tkt_valid_123")
                .userId("usr_part_2")
                .roomId("rm_101")
                .role(UserRole.PARTICIPANT)
                .deviceRole(DeviceRole.PRIMARY)
                .deviceId("dev_1")
                .issuedAt(System.currentTimeMillis())
                .expiresAt(System.currentTimeMillis() + 60000)
                .build();
        String json = objectMapper.writeValueAsString(ticket);

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete("ticket:tkt_valid_123")).thenReturn(Mono.just(json));

        StepVerifier.create(ticketValidator.validateAndConsumeTicket("rm_101", "tkt_valid_123"))
                .assertNext(consumedTicket -> {
                    assertThat(consumedTicket.getUserId()).isEqualTo("usr_part_2");
                    assertThat(consumedTicket.getRoomId()).isEqualTo("rm_101");
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("Should throw InvalidTicketException when ticket is missing or expired in Redis")
    void testValidateTicket_NotFound_Throws() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete("ticket:tkt_missing")).thenReturn(Mono.empty());

        StepVerifier.create(ticketValidator.validateAndConsumeTicket("rm_101", "tkt_missing"))
                .expectErrorMatches(throwable -> throwable instanceof InvalidTicketException &&
                        ((InvalidTicketException) throwable).getErrorCode() == ErrorCode.ERR_INVALID_TICKET)
                .verify();
    }
}

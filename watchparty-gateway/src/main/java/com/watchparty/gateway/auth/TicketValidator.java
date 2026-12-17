package com.watchparty.gateway.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.InvalidTicketException;
import com.watchparty.contracts.models.ConnectionTicket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class TicketValidator {

    private static final Logger log = LoggerFactory.getLogger(TicketValidator.class);
    private static final String TICKET_PREFIX = "ticket:%s";

    private final ReactiveStringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public TicketValidator(ReactiveStringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public Mono<ConnectionTicket> validateAndConsumeTicket(String roomId, String ticketId) {
        if (ticketId == null || ticketId.isBlank()) {
            return Mono.error(new InvalidTicketException("WebSocket connection ticket is required"));
        }

        String key = String.format(TICKET_PREFIX, ticketId);
        return redisTemplate.opsForValue().getAndDelete(key)
                .switchIfEmpty(Mono.error(new InvalidTicketException("Invalid or expired connection ticket: " + ticketId)))
                .flatMap(json -> {
                    try {
                        ConnectionTicket ticket = objectMapper.readValue(json, ConnectionTicket.class);
                        if (!ticket.getRoomId().equals(roomId)) {
                            return Mono.error(new InvalidTicketException("Ticket room mismatch"));
                        }
                        if (ticket.isExpired()) {
                            return Mono.error(new InvalidTicketException("Connection ticket has expired"));
                        }
                        return Mono.just(ticket);
                    } catch (Exception e) {
                        log.error("Failed to parse ticket JSON", e);
                        return Mono.error(new InvalidTicketException("Failed to decode ticket"));
                    }
                });
    }
}

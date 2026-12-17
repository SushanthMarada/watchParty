package com.watchparty.contracts;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.watchparty.contracts.dto.*;
import com.watchparty.contracts.enums.*;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.SubscriptionRequiredException;
import com.watchparty.contracts.events.*;
import com.watchparty.contracts.models.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SharedContractsTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
    }

    @Test
    @DisplayName("Should serialize and deserialize EventEnvelope with SyncStatePayload")
    void testEventEnvelopeSerialization() throws Exception {
        SyncStatePayload syncPayload = SyncStatePayload.builder()
                .contentId("mov_101")
                .playbackState(PlaybackState.PLAYING)
                .anchorOffset(124.5)
                .anchorEpoch(1718534400000L)
                .playbackRate(1.0)
                .sequenceNumber(42L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_1")
                .build();

        EventEnvelope<SyncStatePayload> envelope = EventEnvelope.of(
                "SYNC_STATE", "rm_101", "system", "dev_1", syncPayload
        );

        String json = objectMapper.writeValueAsString(envelope);
        assertThat(json).contains("\"type\":\"SYNC_STATE\"");
        assertThat(json).contains("\"anchorOffset\":124.5");

        EventEnvelope<?> deserialized = objectMapper.readValue(json, EventEnvelope.class);
        assertThat(deserialized.getType()).isEqualTo("SYNC_STATE");
        assertThat(deserialized.getRoomId()).isEqualTo("rm_101");
    }

    @Test
    @DisplayName("Should validate Late Joiner RoomHydratePayload has empty chat history")
    void testRoomHydratePayload_EmptyChatHistory() throws Exception {
        RoomHydratePayload hydrate = RoomHydratePayload.builder()
                .contentId("mov_dune_2")
                .playbackState(PlaybackState.PLAYING)
                .anchorOffset(245.5)
                .anchorEpoch(System.currentTimeMillis())
                .playbackRate(1.0)
                .sequenceNumber(10L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_1")
                .activeUsersCount(5)
                .chatHistory(List.of()) // No past chat for late joiners
                .build();

        assertThat(hydrate.getChatHistory()).isEmpty();
        String json = objectMapper.writeValueAsString(hydrate);
        assertThat(json).contains("\"chatHistory\":[]");
    }

    @Test
    @DisplayName("Should test ConnectionTicket expiration helper")
    void testConnectionTicket_Expiration() {
        ConnectionTicket activeTicket = ConnectionTicket.builder()
                .ticketId("tkt_1")
                .userId("usr_1")
                .roomId("rm_1")
                .role(UserRole.PARTICIPANT)
                .deviceId("dev_1")
                .issuedAt(System.currentTimeMillis())
                .expiresAt(System.currentTimeMillis() + 60000)
                .build();

        assertThat(activeTicket.isExpired()).isFalse();

        ConnectionTicket expiredTicket = ConnectionTicket.builder()
                .ticketId("tkt_2")
                .userId("usr_1")
                .roomId("rm_1")
                .issuedAt(System.currentTimeMillis() - 120000)
                .expiresAt(System.currentTimeMillis() - 60000)
                .build();

        assertThat(expiredTicket.isExpired()).isTrue();
    }

    @Test
    @DisplayName("Should verify exception error code mapping")
    void testExceptionErrorCode() {
        SubscriptionRequiredException ex = new SubscriptionRequiredException("Active subscription required");
        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.ERR_SUBSCRIPTION_REQUIRED);
        assertThat(ex.getMessage()).contains("Active subscription required");
        assertThat(ex.getMessage()).contains("ERR_SUBSCRIPTION_REQUIRED");
    }

    @Test
    @DisplayName("Should verify UserDeviceManifest count calculation")
    void testUserDeviceManifest() {
        UserDeviceManifest manifest = new UserDeviceManifest("usr_1", Set.of("dev_1", "dev_2"));
        assertThat(manifest.getDeviceCount()).isEqualTo(2);
    }
}

package com.watchparty.core.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.watchparty.contracts.dto.AdminRoomTelemetryResponse;
import com.watchparty.contracts.enums.PlaybackAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.ReactionType;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.LiveReactionPayload;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.events.SyncStatePayload;
import com.watchparty.contracts.models.SingleReaction;
import com.watchparty.contracts.models.UserDeviceManifest;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.service.AdminTelemetryService;
import com.watchparty.core.service.ChatService;
import com.watchparty.core.service.HostFailoverService;
import com.watchparty.core.service.PlaybackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InternalAndAdminControllerTest {

    private MockMvc internalMockMvc;
    private MockMvc adminMockMvc;
    private ObjectMapper objectMapper;

    @Mock private PlaybackService playbackService;
    @Mock private ChatService chatService;
    @Mock private HostFailoverService failoverService;
    @Mock private AdminTelemetryService adminTelemetryService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        InternalCommandController internalController = new InternalCommandController(playbackService, chatService, failoverService);
        AdminController adminController = new AdminController(adminTelemetryService);
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

        internalMockMvc = MockMvcBuilders.standaloneSetup(internalController).setControllerAdvice(exceptionHandler).build();
        adminMockMvc = MockMvcBuilders.standaloneSetup(adminController).setControllerAdvice(exceptionHandler).build();
    }

    @Test
    @DisplayName("POST /internal/api/v1/rooms/{id}/playback-command should process host command")
    void testInternalPlaybackCommand() throws Exception {
        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 1L, 1L);
        SyncStatePayload sync = SyncStatePayload.builder()
                .contentId("mov_1")
                .playbackState(PlaybackState.PLAYING)
                .anchorOffset(10.0)
                .anchorEpoch(System.currentTimeMillis())
                .sequenceNumber(1L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_1")
                .build();
        when(playbackService.processPlaybackCommand(eq("rm_101"), eq("usr_host_1"), eq("dev_1"), any())).thenReturn(sync);

        internalMockMvc.perform(post("/internal/api/v1/rooms/rm_101/playback-command")
                        .header("X-User-Id", "usr_host_1")
                        .header("X-Device-Id", "dev_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cmd)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playbackState").value("PLAYING"))
                .andExpect(jsonPath("$.anchorOffset").value(10.0));
    }

    @Test
    @DisplayName("POST /internal/api/v1/rooms/{id}/chat-message should process chat text")
    void testInternalChatMessage() throws Exception {
        ChatMessagePayload payload = new ChatMessagePayload(null, "usr_1", "Sam", "Hello World!", 0L);
        ChatMessagePayload saved = new ChatMessagePayload("msg_1", "usr_1", "Sam", "Hello World!", System.currentTimeMillis());
        when(chatService.processChatMessage(eq("rm_101"), eq("usr_1"), eq("Sam"), eq("Hello World!"))).thenReturn(saved);

        internalMockMvc.perform(post("/internal/api/v1/rooms/rm_101/chat-message")
                        .header("X-User-Id", "usr_1")
                        .header("X-User-Name", "Sam")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageId").value("msg_1"))
                .andExpect(jsonPath("$.text").value("Hello World!"));
    }

    @Test
    @DisplayName("POST /internal/api/v1/rooms/{id}/live-reactions should process reactions")
    void testInternalLiveReactions() throws Exception {
        LiveReactionPayload payload = new LiveReactionPayload("usr_1", List.of(new SingleReaction(ReactionType.FIRE, 2)), System.currentTimeMillis());

        internalMockMvc.perform(post("/internal/api/v1/rooms/rm_101/live-reactions")
                        .header("X-User-Id", "usr_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());

        verify(chatService, times(1)).processLiveReactions(eq("rm_101"), eq("usr_1"), any());
    }

    @Test
    @DisplayName("GET /api/v1/admin/rooms should return active rooms list")
    void testAdminListActiveRooms() throws Exception {
        RoomDocument room = RoomDocument.builder()
                .id("rm_101")
                .contentId("mov_1")
                .title("Dune")
                .hostUserId("usr_host_1")
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        when(adminTelemetryService.listActiveRooms()).thenReturn(List.of(room));

        adminMockMvc.perform(get("/api/v1/admin/rooms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("rm_101"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/rooms/{id}/telemetry should return device counts and RPM")
    void testAdminGetRoomTelemetry() throws Exception {
        UserDeviceManifest ud = new UserDeviceManifest("usr_host_1", Set.of("dev_1", "dev_2"));
        AdminRoomTelemetryResponse response = new AdminRoomTelemetryResponse(
                "rm_101", "mov_1", "Dune", RoomStatus.ACTIVE, "usr_host_1",
                "dev_1", "dev_2", 1, List.of(ud), 4.5, 120, Instant.now()
        );
        when(adminTelemetryService.inspectRoomTelemetry("rm_101")).thenReturn(response);

        adminMockMvc.perform(get("/api/v1/admin/rooms/rm_101/telemetry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value("rm_101"))
                .andExpect(jsonPath("$.totalUsers").value(1))
                .andExpect(jsonPath("$.reactionsPerUserPerMin").value(4.5))
                .andExpect(jsonPath("$.userDevices[0].deviceCount").value(2));
    }
}

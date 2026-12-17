package com.watchparty.core.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.watchparty.contracts.dto.*;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.SubscriptionRequiredException;
import com.watchparty.core.service.RoomService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RoomControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private RoomService roomService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        RoomController roomController = new RoomController(roomService);
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

        mockMvc = MockMvcBuilders.standaloneSetup(roomController)
                .setControllerAdvice(exceptionHandler)
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/rooms should return 201 when room is created")
    void testCreateRoom_Success() throws Exception {
        RoomCreateRequest req = new RoomCreateRequest("mov_dune", "Dune Party", 50);
        RoomCreateResponse res = new RoomCreateResponse("rm_101", "mov_dune", "Dune Party", "usr_host_1", 50, RoomStatus.ACTIVE, Instant.now());
        when(roomService.createRoom(eq("usr_host_1"), any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/rooms")
                        .header("X-User-Id", "usr_host_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roomId").value("rm_101"))
                .andExpect(jsonPath("$.hostUserId").value("usr_host_1"));
    }

    @Test
    @DisplayName("POST /api/v1/rooms should return 403 when user subscription is expired")
    void testCreateRoom_SubscriptionExpired_Returns403() throws Exception {
        RoomCreateRequest req = new RoomCreateRequest("mov_dune", "Dune Party", 50);
        when(roomService.createRoom(eq("usr_free_2"), any()))
                .thenThrow(new SubscriptionRequiredException("Active subscription required"));

        mockMvc.perform(post("/api/v1/rooms")
                        .header("X-User-Id", "usr_free_2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.ERR_SUBSCRIPTION_REQUIRED.name()));
    }

    @Test
    @DisplayName("POST /api/v1/rooms/{id}/join should return ticket and gateway URL")
    void testJoinRoom_ReturnsTicket() throws Exception {
        JoinRoomRequest req = new JoinRoomRequest("dev_ios_01", null, "inv_valid");
        JoinRoomResponse res = new JoinRoomResponse("rm_101", "usr_part_2", "tkt_123", "ws://localhost:8081/ws/room/rm_101", 60);
        when(roomService.joinRoom(eq("rm_101"), eq("usr_part_2"), any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/rooms/rm_101/join")
                        .header("X-User-Id", "usr_part_2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value("tkt_123"))
                .andExpect(jsonPath("$.wsGatewayUrl").value("ws://localhost:8081/ws/room/rm_101"));
    }

    @Test
    @DisplayName("POST /api/v1/rooms/{id}/devices/switch-primary should return updated epoch")
    void testSwitchPrimary_ReturnsSuccess() throws Exception {
        DeviceSwitchRequest req = new DeviceSwitchRequest("dev_mobile_02");
        DeviceSwitchResponse res = new DeviceSwitchResponse("SUCCESS", "rm_101", "usr_host_1", "dev_web_01", "dev_mobile_02", 2L, Instant.now());
        when(roomService.switchPrimaryDevice(eq("rm_101"), eq("usr_host_1"), any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/rooms/rm_101/devices/switch-primary")
                        .header("X-User-Id", "usr_host_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.currentPrimaryDevice").value("dev_mobile_02"))
                .andExpect(jsonPath("$.ownershipEpoch").value(2));
    }
}

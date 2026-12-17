package com.watchparty.core.service;

import com.watchparty.contracts.dto.DeviceSwitchRequest;
import com.watchparty.contracts.dto.DeviceSwitchResponse;
import com.watchparty.contracts.dto.InviteRequest;
import com.watchparty.contracts.dto.InviteResponse;
import com.watchparty.contracts.dto.JoinRoomRequest;
import com.watchparty.contracts.dto.JoinRoomResponse;
import com.watchparty.contracts.dto.RoomCreateRequest;
import com.watchparty.contracts.dto.RoomCreateResponse;
import com.watchparty.core.entity.RoomDocument;

public interface RoomService {

    RoomCreateResponse createRoom(String userId, RoomCreateRequest request);

    InviteResponse sendInvites(String roomId, String hostUserId, InviteRequest request);

    JoinRoomResponse joinRoom(String roomId, String userId, JoinRoomRequest request);

    void leaveRoom(String roomId, String userId, String deviceId);

    DeviceSwitchResponse switchPrimaryDevice(String roomId, String hostUserId, DeviceSwitchRequest request);

    RoomDocument getRoomOrThrow(String roomId);
}

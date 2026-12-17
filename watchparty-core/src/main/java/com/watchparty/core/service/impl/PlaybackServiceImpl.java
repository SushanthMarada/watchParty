package com.watchparty.core.service.impl;

import com.watchparty.core.service.PlaybackService;

import com.watchparty.contracts.enums.PlaybackAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.RoomNotFoundException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.events.SyncStatePayload;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostDeviceManager;
import com.watchparty.core.domain.PlaybackSyncEngine;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomRepository;
import org.springframework.stereotype.Service;

@Service
public class PlaybackServiceImpl implements PlaybackService {

    private final RoomRepository roomRepository;
    private final RedisStateRepository redisStateRepository;
    private final RedisEventPublisher eventPublisher;
    private final HostDeviceManager hostDeviceManager;
    private final PlaybackSyncEngine syncEngine;

    public PlaybackServiceImpl(RoomRepository roomRepository,
                           RedisStateRepository redisStateRepository,
                           RedisEventPublisher eventPublisher,
                           HostDeviceManager hostDeviceManager,
                           PlaybackSyncEngine syncEngine) {
        this.roomRepository = roomRepository;
        this.redisStateRepository = redisStateRepository;
        this.eventPublisher = eventPublisher;
        this.hostDeviceManager = hostDeviceManager;
        this.syncEngine = syncEngine;
    }

    @Override
    public SyncStatePayload processPlaybackCommand(String roomId, String senderUserId, String senderDeviceId, PlaybackCommandPayload command) {
        RoomDocument room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RoomNotFoundException("Room not found: " + roomId));

        // Validate sender is the Host
        if (!room.getHostUserId().equals(senderUserId)) {
            throw new WatchPartyException(ErrorCode.ERR_UNAUTHORIZED, "Only designated host has playback authority");
        }

        PlaybackStateVector currentVector = redisStateRepository.getRoomPlaybackState(roomId)
                .orElseThrow(() -> new RoomNotFoundException("Room playback state not found"));

        // Validate command originates from primary device
        hostDeviceManager.validatePrimaryDevice(senderDeviceId, currentVector.getPrimaryDeviceId());

        // Validate ownership epoch fencing token
        hostDeviceManager.validateEpoch(command.getOwnershipEpoch(), currentVector.getOwnershipEpoch());

        long now = System.currentTimeMillis();
        PlaybackState nextPlaybackState;
        double newAnchorOffset;

        if (command.getAction() == PlaybackAction.PLAY || command.getAction() == PlaybackAction.SEEK_AND_PLAY) {
            nextPlaybackState = PlaybackState.PLAYING;
            newAnchorOffset = command.getAnchorOffset();
        } else if (command.getAction() == PlaybackAction.PAUSE) {
            nextPlaybackState = PlaybackState.PAUSED;
            newAnchorOffset = syncEngine.calculateTargetPosition(currentVector, now);
        } else if (command.getAction() == PlaybackAction.SEEK) {
            nextPlaybackState = PlaybackState.PAUSED;
            newAnchorOffset = command.getAnchorOffset();
        } else if (command.getAction() == PlaybackAction.RATE_CHANGE) {
            nextPlaybackState = currentVector.getPlaybackState();
            newAnchorOffset = syncEngine.calculateTargetPosition(currentVector, now);
        } else {
            nextPlaybackState = PlaybackState.BUFFERING;
            newAnchorOffset = currentVector.getAnchorOffset();
        }

        double rate = command.getPlaybackRate() > 0 ? command.getPlaybackRate() : 1.0;
        long nextSeq = currentVector.getSequenceNumber() + 1L;

        // Update state vector
        currentVector.setPlaybackState(nextPlaybackState);
        currentVector.setAnchorOffset(newAnchorOffset);
        currentVector.setAnchorEpoch(now);
        currentVector.setPlaybackRate(rate);
        currentVector.setSequenceNumber(nextSeq);

        redisStateRepository.saveRoomPlaybackState(roomId, currentVector);

        // Build sync state payload
        SyncStatePayload syncPayload = SyncStatePayload.builder()
                .contentId(currentVector.getContentId())
                .playbackState(nextPlaybackState)
                .anchorOffset(newAnchorOffset)
                .anchorEpoch(now)
                .playbackRate(rate)
                .sequenceNumber(nextSeq)
                .ownershipEpoch(currentVector.getOwnershipEpoch())
                .hostUserId(senderUserId)
                .primaryDeviceId(senderDeviceId)
                .build();

        // Broadcast SYNC_STATE to all gateways
        EventEnvelope<SyncStatePayload> envelope = EventEnvelope.of("SYNC_STATE", roomId, senderUserId, senderDeviceId, syncPayload);
        eventPublisher.publishSyncEvent(roomId, envelope);

        return syncPayload;
    }
}

package com.watchparty.core.service;

import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.events.SyncStatePayload;

public interface PlaybackService {

    SyncStatePayload processPlaybackCommand(
            String roomId,
            String senderUserId,
            String senderDeviceId,
            PlaybackCommandPayload command
    );
}

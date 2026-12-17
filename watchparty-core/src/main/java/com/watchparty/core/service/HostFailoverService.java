package com.watchparty.core.service;

import com.watchparty.contracts.models.FailoverResolution;

public interface HostFailoverService {

    void handleHostDisconnect(String roomId, String hostUserId, String deviceId);

    FailoverResolution executeFailoverIfExpired(String roomId);
}

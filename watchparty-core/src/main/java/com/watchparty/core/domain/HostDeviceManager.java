package com.watchparty.core.domain;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.StaleFencingTokenException;
import com.watchparty.contracts.errors.UnauthorizedDeviceException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.models.HostDeviceManifest;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class HostDeviceManager {

    public static final int MAX_HOST_DEVICES = 2;
    public static final int MAX_PARTICIPANT_DEVICES = 2;

    /**
     * Validates that the command originates from the designated Primary device.
     */
    public void validatePrimaryDevice(String senderDeviceId, String primaryDeviceId) {
        if (senderDeviceId == null || !senderDeviceId.equals(primaryDeviceId)) {
            throw new UnauthorizedDeviceException(
                    ErrorCode.ERR_PRIMARY_DEVICE_REQUIRED,
                    "Playback control rejected: sender device '" + senderDeviceId + "' is not designated primary device ('" + primaryDeviceId + "')"
            );
        }
    }

    /**
     * Validates that the command contains the latest ownership epoch fencing token.
     */
    public void validateEpoch(long commandEpoch, long currentEpoch) {
        if (commandEpoch < currentEpoch) {
            throw new StaleFencingTokenException(
                    "Stale ownership fencing epoch: command epoch " + commandEpoch + " < authoritative epoch " + currentEpoch
            );
        }
    }

    /**
     * Switches the primary device authority and increments the ownership epoch.
     */
    public HostDeviceManifest switchPrimaryDevice(HostDeviceManifest currentManifest, String targetDeviceId) {
        if (currentManifest == null) {
            throw new WatchPartyException(ErrorCode.ERR_ROOM_NOT_FOUND, "Host device manifest not found");
        }

        String previousPrimary = currentManifest.getPrimaryDeviceId();
        long nextEpoch = currentManifest.getOwnershipEpoch() + 1L;

        return HostDeviceManifest.builder()
                .hostUserId(currentManifest.getHostUserId())
                .primaryDeviceId(targetDeviceId)
                .secondaryDeviceId(previousPrimary)
                .ownershipEpoch(nextEpoch)
                .build();
    }

    /**
     * Enforces that a host account connects at most 2 devices.
     */
    public void validateHostDeviceCapacity(Set<String> activeDevices, String newDeviceId) {
        if (activeDevices != null && !activeDevices.contains(newDeviceId) && activeDevices.size() >= MAX_HOST_DEVICES) {
            throw new WatchPartyException(
                    ErrorCode.ERR_MAX_HOST_DEVICES_EXCEEDED,
                    "Host has reached maximum allowed concurrent devices (" + MAX_HOST_DEVICES + ")"
            );
        }
    }

    /**
     * Enforces that a participant account connects at most 1 device.
     */
    public void validateParticipantDeviceCapacity(Set<String> activeDevices, String newDeviceId) {
        if (activeDevices != null && !activeDevices.contains(newDeviceId) && activeDevices.size() >= MAX_PARTICIPANT_DEVICES) {
            throw new WatchPartyException(
                    ErrorCode.ERR_PARTICIPANT_DEVICE_LIMIT,
                    "Participant has reached maximum allowed concurrent devices (" + MAX_PARTICIPANT_DEVICES + ")"
            );
        }
    }
}

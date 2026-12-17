package com.watchparty.core.domain;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.StaleFencingTokenException;
import com.watchparty.contracts.errors.UnauthorizedDeviceException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.models.HostDeviceManifest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HostDeviceManagerTest {

    private HostDeviceManager hostDeviceManager;

    @BeforeEach
    void setUp() {
        hostDeviceManager = new HostDeviceManager();
    }

    @Test
    @DisplayName("Should validate primary device successfully")
    void testValidatePrimaryDevice_Success() {
        hostDeviceManager.validatePrimaryDevice("dev_web_01", "dev_web_01");
    }

    @Test
    @DisplayName("Should reject playback command from non-primary secondary device")
    void testValidatePrimaryDevice_RejectsSecondaryDevice() {
        assertThatThrownBy(() -> hostDeviceManager.validatePrimaryDevice("dev_mobile_02", "dev_web_01"))
                .isInstanceOf(UnauthorizedDeviceException.class)
                .hasMessageContaining(ErrorCode.ERR_PRIMARY_DEVICE_REQUIRED.name());
    }

    @Test
    @DisplayName("Should validate command fencing epoch successfully")
    void testValidateEpoch_Success() {
        hostDeviceManager.validateEpoch(2L, 2L);
    }

    @Test
    @DisplayName("Should reject command from stale primary device with outdated epoch")
    void testValidateEpoch_RejectsStaleToken() {
        assertThatThrownBy(() -> hostDeviceManager.validateEpoch(1L, 2L))
                .isInstanceOf(StaleFencingTokenException.class)
                .hasMessageContaining(ErrorCode.ERR_STALE_OWNERSHIP_EPOCH.name());
    }

    @Test
    @DisplayName("Should successfully switch primary device and increment ownership epoch")
    void testSwitchPrimaryDevice_Success() {
        HostDeviceManifest manifest = HostDeviceManifest.builder()
                .hostUserId("usr_host_101")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId("dev_mobile_02")
                .ownershipEpoch(1L)
                .build();

        HostDeviceManifest updated = hostDeviceManager.switchPrimaryDevice(manifest, "dev_mobile_02");

        assertThat(updated.getPrimaryDeviceId()).isEqualTo("dev_mobile_02");
        assertThat(updated.getSecondaryDeviceId()).isEqualTo("dev_web_01");
        assertThat(updated.getOwnershipEpoch()).isEqualTo(2L);
    }

    @Test
    @DisplayName("Should validate host device limit of maximum 2 devices")
    void testValidateHostDeviceCapacity() {
        Set<String> currentDevices = Set.of("dev_1", "dev_2");
        assertThatThrownBy(() -> hostDeviceManager.validateHostDeviceCapacity(currentDevices, "dev_3"))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_MAX_HOST_DEVICES_EXCEEDED.name());
    }

    @Test
    @DisplayName("Should validate participant device limit")
    void testValidateParticipantDeviceCapacity() {
        Set<String> currentDevices = Set.of("dev_1", "dev_2");
        assertThatThrownBy(() -> hostDeviceManager.validateParticipantDeviceCapacity(currentDevices, "dev_3"))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_PARTICIPANT_DEVICE_LIMIT.name());
    }
}

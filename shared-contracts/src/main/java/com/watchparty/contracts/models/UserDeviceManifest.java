package com.watchparty.contracts.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.HashSet;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserDeviceManifest implements Serializable {
    private static final long serialVersionUID = 1L;

    private String userId;
    private Set<String> devices = new HashSet<>();

    public int getDeviceCount() {
        return devices != null ? devices.size() : 0;
    }
}

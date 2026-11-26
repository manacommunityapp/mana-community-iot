package com.manacommunity.iot.devices.adapter;

import com.manacommunity.iot.devices.entity.SmartDevice;

public interface SmartDeviceApiAdapter {
    AdapterResult execute(SmartDevice device, String action);

    record AdapterResult(String result, String errorMessage, int durationMs) {}
}

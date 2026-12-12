package org.nickm.device.modbus.gateway.alias;

import org.nickm.device.modbus.gateway.ModbusDevice;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class DeviceRegistry {
    private static final Map<String, ModbusDevice> DEVICES = new ConcurrentHashMap<>();

    public static void add(String name, ModbusDevice d) {
        DEVICES.put(name, d);
    }

    public static void remove(String name) {
        DEVICES.remove(name);
    }

    public static Optional<ModbusDevice> get(String name) {
        return Optional.ofNullable(DEVICES.get(name));
    }
}
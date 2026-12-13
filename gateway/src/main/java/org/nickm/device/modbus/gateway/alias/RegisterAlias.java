package org.nickm.device.modbus.gateway.alias;

public record RegisterAlias(
        String name,
        Integer unitId,        // optional, null → 0 (matches your ModbusAddress handling)
        String functionCode,   // "HR" or "IR" to start
        int address,
        int count,             // number of registers
        String project,
        String readFn,         // bytes → value
        String writeFn,        // value → bytes (null = read-only)
        String dataType        // type of the value the read script returns
) {
}
package org.nickm.device.modbus.gateway.alias;

public record RegisterAlias(
        String name,
        String project,
        String readFn,
        String writeFn,     // null = read-only
        String dataType     // "Boolean", "Int32", "UInt32", "Float", "Double", "String"
) {
}
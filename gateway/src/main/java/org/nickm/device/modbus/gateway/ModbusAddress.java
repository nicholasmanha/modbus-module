package org.nickm.device.modbus.gateway;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ModbusAddress(
        OptionalInt unitId,
        String functionCode,
        int register,
        OptionalInt bit,
        OptionalInt length) {

    private static final Pattern PATTERN = Pattern.compile(
            "\\]"
                    + "(?:(?<unit>\\d{1,3})\\.)?"
                    + "(?<code>[A-Za-z]+)"
                    + "(?<register>\\d{1,6})"
                    + "(?:\\.(?<bit>\\d{1,2})|:(?<length>\\d{1,4}))?"
                    + "$");

    public static ModbusAddress parse(String itemPath) {
        Matcher m = PATTERN.matcher(itemPath);
        if (!m.find()) {
            throw new IllegalArgumentException("Unrecognized item path: " + itemPath);
        }
        return new ModbusAddress(
                optionalInt(m, "unit"),
                m.group("code"),
                Integer.parseInt(m.group("register")),
                optionalInt(m, "bit"),
                optionalInt(m, "length"));
    }

    private static OptionalInt optionalInt(Matcher m, String group) {
        String value = m.group(group);
        return value == null
                ? OptionalInt.empty()
                : OptionalInt.of(Integer.parseInt(value));
    }
}
package org.nickm.device.modbus.gateway;

import com.digitalpetri.modbus.client.ModbusTcpClient;
import com.digitalpetri.modbus.exceptions.ModbusExecutionException;
import com.digitalpetri.modbus.exceptions.ModbusResponseException;
import com.digitalpetri.modbus.exceptions.ModbusTimeoutException;
import com.digitalpetri.modbus.pdu.*;
import com.digitalpetri.modbus.tcp.client.NettyTcpClientTransport;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.Variant;
import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.UInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned.uint;

public class ModbusPoller {

    private final Logger logger = LoggerFactory.getLogger(getClass());
    
    private ModbusTcpClient client;
    private AutoCloseable connection;
    private volatile String status = "stopped";


    public ModbusPoller() {
    }

    public void start(String host, int port) {
        try {
            NettyTcpClientTransport transport = NettyTcpClientTransport.create(cfg -> {
                cfg.setHostname(host);
                cfg.setPort(port);
            });
            client = ModbusTcpClient.create(transport);
            connection = client.open();

            status = "Connected to " + host + ":" + port;
            logger.info("Connected to Modbus device at localhost");
        } catch (Exception e) {
            status = e.getMessage();
            logger.error("Failed to connect to Modbus device at " + host + ":" + port + ", " + e);
        }
    }

    public void close() {
        try {
            if (connection != null) {
                connection.close();
            }
            logger.info("Closed Modbus connection to localhost");
        } catch (Exception e) {
            logger.warn("Error closing Modbus connection", e);
        } finally {
            connection = null;
            client = null;
            status = "stopped";
        }
    }

    public String getStatus() {
        return status;
    }

    public void writeValue(int unitId, String funcCode, int register, Variant value)
            throws ModbusExecutionException, ModbusTimeoutException, ModbusResponseException {
        Object raw = value.getValue();
        String fc = funcCode.toUpperCase(Locale.ROOT);

        if (fc.equals("C")) {
            boolean on;
            if (raw instanceof Boolean b) on = b;
            else if (raw instanceof Number n) on = n.longValue() != 0;
            else throw new IllegalArgumentException("Not a boolean: " + raw);

            client.writeSingleCoil(unitId, new WriteSingleCoilRequest(register, on));
            return;
        }

        if (!(raw instanceof Number n)) {
            throw new IllegalArgumentException("Not a number: " + raw);
        }

        switch (fc) {
            case "HR" -> client.writeSingleRegister(unitId,
                    new WriteSingleRegisterRequest(register, (int) n.longValue()));
            case "HRF" -> client.writeMultipleRegisters(unitId,
                    new WriteMultipleRegistersRequest(register, 2, fromFloat(n.floatValue())));
            case "HRD" -> client.writeMultipleRegisters(unitId,
                    new WriteMultipleRegistersRequest(register, 4, fromDouble(n.doubleValue())));
            default -> throw new IllegalArgumentException(
                    "Unknown code or code does not support writing: " + funcCode);
        }
    }

    public DataValue getTrackedValue(int unitId, String funcCode, int register)
            throws ModbusExecutionException, ModbusTimeoutException, ModbusResponseException {

        Object value = switch (funcCode.toUpperCase(Locale.ROOT)) {
            case "C" -> firstBit(client.readCoils(unitId,
                    new ReadCoilsRequest(register, 1)).coils());
            case "DI" -> firstBit(client.readDiscreteInputs(unitId,
                    new ReadDiscreteInputsRequest(register, 1)).inputs());
            case "HR" -> toUInt(client.readHoldingRegisters(unitId,
                    new ReadHoldingRegistersRequest(register, 1)).registers());
            case "IR" -> toUInt(client.readInputRegisters(unitId,
                    new ReadInputRegistersRequest(register, 1)).registers());
            case "HRF" -> toFloat(client.readHoldingRegisters(unitId,
                    new ReadHoldingRegistersRequest(register, 2)).registers());
            case "IRF" -> toFloat(client.readInputRegisters(unitId,
                    new ReadInputRegistersRequest(register, 2)).registers());
            case "HRD" -> toDouble(client.readHoldingRegisters(unitId,
                    new ReadHoldingRegistersRequest(register, 4)).registers());
            case "IRD" -> toDouble(client.readInputRegisters(unitId,
                    new ReadInputRegistersRequest(register, 4)).registers());
            default -> throw new IllegalArgumentException("Unknown code: " + funcCode);
        };

        return new DataValue(new Variant(value));
    }

    public List<Integer> getRawRegisters(int unitId, String funcCode, int register, int count)
            throws ModbusExecutionException, ModbusTimeoutException, ModbusResponseException {

        byte[] bytes = switch (funcCode.toUpperCase(Locale.ROOT)) {
            case "HR" -> client.readHoldingRegisters(unitId,
                    new ReadHoldingRegistersRequest(register, count)).registers();
            case "IR" -> client.readInputRegisters(unitId,
                    new ReadInputRegistersRequest(register, count)).registers();
            default -> throw new IllegalArgumentException(
                    "Multi-register aliases need HR or IR, got: " + funcCode);
        };

        ByteBuffer buf = ByteBuffer.wrap(bytes);   // big-endian by default, as the device sends it
        List<Integer> regs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            regs.add(Short.toUnsignedInt(buf.getShort()));
        }
        return regs;
    }

    private static boolean firstBit(byte[] bytes) {
        return (bytes[0] & 0x01) != 0;
    }

    private static UInteger toUInt(byte[] bytes) {
        return uint(Short.toUnsignedInt(ByteBuffer.wrap(bytes).getShort()));
    }

    private static float toFloat(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).getFloat();
    }

    private static double toDouble(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).getDouble();
    }

    private static byte[] fromFloat(float f) {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(f).array();
    }

    private static byte[] fromDouble(double d) {
        return ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(d).array();
    }
}
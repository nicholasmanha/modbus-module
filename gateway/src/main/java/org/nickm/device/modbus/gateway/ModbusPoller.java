package org.nickm.device.modbus.gateway;

import com.digitalpetri.modbus.client.ModbusTcpClient;
import com.digitalpetri.modbus.exceptions.ModbusExecutionException;
import com.digitalpetri.modbus.exceptions.ModbusResponseException;
import com.digitalpetri.modbus.exceptions.ModbusTimeoutException;
import com.digitalpetri.modbus.pdu.ReadHoldingRegistersRequest;
import com.digitalpetri.modbus.pdu.ReadHoldingRegistersResponse;
import com.digitalpetri.modbus.pdu.WriteSingleRegisterRequest;
import com.digitalpetri.modbus.tcp.client.NettyTcpClientTransport;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.Variant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;

import static org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned.uint;

class ModbusPoller {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final String host;
    private final int port;

    private ModbusTcpClient client;
    private AutoCloseable connection;
    private volatile String status = "stopped";


    public ModbusPoller(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public void start() {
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

    public void writeValue(int register, Variant value){
        Object raw = value.getValue();
        if (!(raw instanceof Number n)) {
            throw new IllegalArgumentException("Not a number: " + value.getValue());

        }

        long v = n.longValue();

        try {
            client.writeSingleRegister(1, new WriteSingleRegisterRequest(register, (int) v));
        } catch (ModbusExecutionException | ModbusTimeoutException | ModbusResponseException e) {
            throw new RuntimeException(e);
        }
    }

    public DataValue getTrackedValue(String opcode, int register) throws ModbusExecutionException, ModbusTimeoutException, ModbusResponseException {
        logger.info(opcode + ", " + register);
        ReadHoldingRegistersResponse response;
        try {
            response = client.readHoldingRegisters(1, new ReadHoldingRegistersRequest(register, 1));

        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        short signed = ByteBuffer.wrap(response.registers()).getShort();
        logger.info(signed + "");
        logger.info("register: " + register);
        return new DataValue(new Variant(uint(signed)));
    }
}
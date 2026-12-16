package org.nickm.device.modbus.gateway;

import com.digitalpetri.modbus.exceptions.ModbusExecutionException;
import com.digitalpetri.modbus.exceptions.ModbusResponseException;
import com.digitalpetri.modbus.exceptions.ModbusTimeoutException;
import com.inductiveautomation.ignition.gateway.opcua.server.api.Device;
import com.inductiveautomation.ignition.gateway.opcua.server.api.DeviceContext;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.eclipse.milo.opcua.sdk.core.AccessLevel;
import org.eclipse.milo.opcua.sdk.core.Reference;
import org.eclipse.milo.opcua.sdk.server.ManagedAddressSpaceWithLifecycle;
import org.eclipse.milo.opcua.sdk.server.items.DataItem;
import org.eclipse.milo.opcua.sdk.server.items.MonitoredItem;
import org.eclipse.milo.opcua.sdk.server.nodes.UaFolderNode;
import org.eclipse.milo.opcua.sdk.server.nodes.UaVariableNode;
import org.eclipse.milo.opcua.sdk.server.nodes.filters.AttributeFilters;
import org.eclipse.milo.opcua.sdk.server.util.SubscriptionModel;
import org.eclipse.milo.opcua.stack.core.NodeIds;
import org.eclipse.milo.opcua.stack.core.OpcUaDataType;
import org.eclipse.milo.opcua.stack.core.StatusCodes;
import org.eclipse.milo.opcua.stack.core.types.builtin.*;
import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.UInteger;
import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned;
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadValueId;
import org.eclipse.milo.opcua.stack.core.types.structured.ViewDescription;
import org.eclipse.milo.opcua.stack.core.types.structured.WriteValue;
import org.nickm.device.modbus.gateway.alias.AliasStore;
import org.nickm.device.modbus.gateway.alias.DeviceRegistry;
import org.nickm.device.modbus.gateway.alias.FunctionInvoker;
import org.nickm.device.modbus.gateway.alias.RegisterAlias;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class ModbusDevice extends ManagedAddressSpaceWithLifecycle implements Device {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final ModbusPoller poller = new ModbusPoller();
    private final SubscriptionModel subscriptionModel;
    private UaFolderNode aliasFolder;
    private final DeviceContext context;
    private final AliasStore aliasStore;
    private final FunctionInvoker invoker;
    private final ModbusDeviceConfig config;
    private volatile List<RegisterAlias> aliases = List.of();
    private final Map<String, DataValue> aliasValues = new ConcurrentHashMap<>();
    private final Map<String, UaVariableNode> aliasNodes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService aliasExecutor =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "alias-poll"));


    public ModbusDevice(DeviceContext context, AliasStore aliasStore, FunctionInvoker invoker, ModbusDeviceConfig config) {
        super(context.getServer());

        this.context = context;
        this.aliasStore = aliasStore;
        this.invoker = invoker;
        this.config = config;

        subscriptionModel = new SubscriptionModel(context.getServer(), this);

        getLifecycleManager().addLifecycle(subscriptionModel);
        getLifecycleManager().addStartupTask(this::onStartup);
        getLifecycleManager().addShutdownTask(this::onShutdown);
    }

    @Override
    public String getStatus() {
        return poller.getStatus();
    }

    public List<RegisterAlias> getAliases() {
        return aliases;
    }

    private void onStartup() {

        // create a basic tag updater service, let the gateway run it separately from UA subscription
        // management
        poller.start(config.general().host(), config.general().port());

        // create a folder node for our configured device
        UaFolderNode rootNode = new UaFolderNode(
                getNodeContext(),
                context.nodeId(context.getName()),
                context.qualifiedName(String.format("[%s]", context.getName())),
                new LocalizedText(String.format("[%s]", context.getName()))
        );

        // add the folder node to the server
        getNodeManager().addNode(rootNode);

        // add a reference to the root "Devices" folder node
        rootNode.addReference(new Reference(
                rootNode.getNodeId(),
                NodeIds.Organizes,
                context.getRootNodeId().expanded(),
                Reference.Direction.INVERSE
        ));
        aliasFolder = new UaFolderNode(getNodeContext(),
                context.nodeId("Aliases"),
                context.qualifiedName("Aliases"),
                new LocalizedText("Aliases"));
        getNodeManager().addNode(aliasFolder);

        aliasFolder.addReference(new Reference(aliasFolder.getNodeId(), NodeIds.Organizes,
                rootNode.getNodeId().expanded(), Reference.Direction.INVERSE));

        reloadAliases(aliasStore.load(context.getName()));
        aliasExecutor.scheduleWithFixedDelay(this::pollAliases, 0, 1000, TimeUnit.MILLISECONDS);
        // fire initial subscription creation
        onDataItemsCreated(
                context.getSubscriptionModel()
                        .getDataItems(context.getName())
        );
        DeviceRegistry.add(context.getName(), this);

    }

    private void onShutdown() {
        context.getSubscriptionModel()
                .getDataItems(context.getName())
                .forEach(item -> item.setQuality(new StatusCode(StatusCodes.Uncertain_LastUsableValue)));

        context.getGatewayContext()
                .getExecutionManager()
                .unRegister(ModbusDeviceExtensionPoint.TYPE_ID, context.getName());
        DeviceRegistry.remove(context.getName());
        poller.close();
        aliasExecutor.shutdownNow();
    }

    private static OpcUaDataType dataTypeFor(String funcCode) {
        return switch (funcCode.toUpperCase(Locale.ROOT)) {
            case "C", "DI" -> OpcUaDataType.Boolean;
            case "HR", "IR" -> OpcUaDataType.UInt32;
            case "HRF", "IRF" -> OpcUaDataType.Float;
            case "HRD", "IRD" -> OpcUaDataType.Double;
            default -> throw new IllegalArgumentException("Unknown code: " + funcCode);
        };
    }

    private UaVariableNode buildNode(NodeId id, String name, OpcUaDataType dataType) {
        return UaVariableNode.build(getNodeContext(), b ->
                b.setNodeId(id)
                        .setBrowseName(context.qualifiedName(name))
                        .setDisplayName(new LocalizedText(name))
                        .setDataType(dataType.getNodeId())
                        .setTypeDefinition(NodeIds.BaseDataVariableType)
                        .setAccessLevel(AccessLevel.READ_WRITE)
                        .setUserAccessLevel(AccessLevel.READ_WRITE)
                        .build()
        );
    }

    private void ensureNode(NodeId id) {
        if (getNodeManager().containsNode(id)) return;

        String name = String.valueOf(id.getIdentifier());
        if (name.contains("Aliases/")) return;
        ModbusAddress address = ModbusAddress.parse(name);

        UaVariableNode node = buildNode(id, name, dataTypeFor(address.functionCode()));
        bindToModbus(node, address);
        getNodeManager().addNode(node);
    }

    // Make node's getValue use getTrackedValue from the poller, and make the setValue use the poller's writeValue method
    private void bindToModbus(UaVariableNode node, ModbusAddress address) {
        node.getFilterChain().addLast(
                AttributeFilters.getValue(ctx -> {
                    try {
                        int unitId = (address.unitId().isPresent()) ? address.unitId().getAsInt() : 0;
                        return poller.getTrackedValue(unitId, address.functionCode(), address.register());
                    } catch (ModbusExecutionException | ModbusTimeoutException | ModbusResponseException e) {
                        throw new RuntimeException(e);
                    }
                }),
                AttributeFilters.setValue((ctx, value) ->
                {
                    try {
                        int unitId = (address.unitId().isPresent()) ? address.unitId().getAsInt() : 0;
                        poller.writeValue(unitId, address.functionCode(), address.register(), value.getValue());
                    } catch (ModbusExecutionException | ModbusTimeoutException | ModbusResponseException e) {
                        throw new RuntimeException(e);
                    }
                })
        );
    }

    public synchronized void reloadAliases(List<RegisterAlias> newAliases) {
        aliasNodes.values().forEach(UaVariableNode::delete); // uses the UaVariableNode class's delete method to remove all nodes during a reload
        aliasNodes.clear(); // clears the local node cache
        aliasValues.clear();
        for (RegisterAlias alias : newAliases) {
            OpcUaDataType type = OpcUaDataType.valueOf(alias.dataType());
            UaVariableNode node = UaVariableNode.build(getNodeContext(), b ->
                    b.setNodeId(context.nodeId("Aliases/" + alias.name()))
                            .setBrowseName(context.qualifiedName(alias.name()))
                            .setDisplayName(new LocalizedText(alias.name()))
                            .setDataType(type.getNodeId())
                            .setTypeDefinition(NodeIds.BaseDataVariableType)
                            .setAccessLevel(AccessLevel.READ_WRITE)
                            .setUserAccessLevel(AccessLevel.READ_WRITE)
                            .build()
            );
            node.getFilterChain().addLast(
                    AttributeFilters.getValue(ctx ->
                            aliasValues.getOrDefault(alias.name(), new DataValue(StatusCodes.Bad_WaitingForInitialData))),
                    AttributeFilters.setValue((ctx, value) -> writeAlias(alias, value)));

            getNodeManager().addNode(node);
            node.addReference(new Reference(node.getNodeId(), NodeIds.Organizes,
                    aliasFolder.getNodeId().expanded(), Reference.Direction.INVERSE));
            aliasNodes.put(alias.name(), node);
        }


        this.aliases = List.copyOf(newAliases);
    }

    private void writeAlias(RegisterAlias a, DataValue value) {
        aliasValues.put(a.name(), value);
    }

    private void pollAliases() {
        try {
            logger.debug("Polling {} aliases", aliases.size());
            for (RegisterAlias a : aliases) {
                try {
                    pollAlias(a);
                } catch (Throwable t) {
                    logger.warn("Alias {} poll failed", a.name(), t);
                    aliasValues.put(a.name(), new DataValue(StatusCodes.Bad_InternalError));
                }
            }
        } catch (Throwable t) {
            logger.error("Alias poll loop failed", t);   // never let this escape
        }
    }

    private void pollAlias(RegisterAlias a) throws Exception {
        String fc = a.functionCode().toUpperCase(Locale.ROOT);
        boolean rawList = (fc.equals("HR") || fc.equals("IR")) && a.count() > 1;

        Object rawValue;
        if (rawList) {
            rawValue = poller.getRawRegisters(a.unitId(), fc, a.address(), a.count());
        } else {
            DataValue raw = poller.getTrackedValue(a.unitId(), fc, a.address());
            rawValue = (raw != null) ? raw.getValue().getValue() : null;
            if (rawValue instanceof UInteger u) rawValue = u.longValue();
        }
        logger.debug("Alias {} raw={}", a.name(), rawValue);

        Object result = invoker.call(a.project(), a.readFn(), rawValue);
        logger.debug("Alias {} {}/{} -> {}", a.name(), a.project(), a.readFn(), result);

        if (result == null) {
            aliasValues.put(a.name(), new DataValue(StatusCodes.Bad_InternalError));
            return;
        }
        OpcUaDataType type = OpcUaDataType.valueOf(a.dataType());
        aliasValues.put(a.name(), new DataValue(new Variant(coerce(result, type))));
    }

    private static Object coerce(Object v, OpcUaDataType type) {
        return switch (type) {
            case Boolean -> (v instanceof Boolean b) ? b : ((Number) v).doubleValue() != 0;
            case SByte   -> ((Number) v).byteValue();
            case Int16   -> ((Number) v).shortValue();
            case Int32   -> ((Number) v).intValue();
            case Int64   -> ((Number) v).longValue();
            case Byte    -> Unsigned.ubyte(((Number) v).intValue());
            case UInt16  -> Unsigned.ushort(((Number) v).intValue());
            case UInt32  -> Unsigned.uint(((Number) v).longValue());
            case UInt64  -> Unsigned.ulong(((Number) v).longValue());
            case Float   -> ((Number) v).floatValue();
            case Double  -> ((Number) v).doubleValue();
            case String  -> v.toString();
            default -> throw new IllegalArgumentException("Unsupported alias type: " + type);
        };
    }

    @Override
    public List<DataValue> read(ReadContext ctx, Double maxAge, TimestampsToReturn timestamps,
                                List<ReadValueId> readValueIds) {
        readValueIds.forEach(r -> ensureNode(r.getNodeId()));
        return super.read(ctx, maxAge, timestamps, readValueIds);
    }

    @Override
    public List<StatusCode> write(WriteContext ctx, List<WriteValue> writeValues) {
        writeValues.forEach(w -> ensureNode(w.getNodeId()));
        return super.write(ctx, writeValues);
    }

    @Override
    public List<ReferenceResult> browse(BrowseContext ctx, ViewDescription view, List<NodeId> nodeIds) {
        return super.browse(ctx, view, nodeIds);
    }

    @Override
    public void onDataItemsCreated(List<DataItem> dataItems) {
        subscriptionModel.onDataItemsCreated(dataItems);
    }

    @Override
    public void onDataItemsModified(List<DataItem> dataItems) {
        subscriptionModel.onDataItemsModified(dataItems);
    }

    @Override
    public void onDataItemsDeleted(List<DataItem> dataItems) {
        subscriptionModel.onDataItemsDeleted(dataItems);
    }

    @Override
    public void onMonitoringModeChanged(List<MonitoredItem> monitoredItems) {
        subscriptionModel.onMonitoringModeChanged(monitoredItems);
    }

}
package org.nickm.device.modbus.gateway;

import com.digitalpetri.modbus.exceptions.ModbusExecutionException;
import com.digitalpetri.modbus.exceptions.ModbusResponseException;
import com.digitalpetri.modbus.exceptions.ModbusTimeoutException;
import com.inductiveautomation.ignition.gateway.opcua.server.api.Device;
import com.inductiveautomation.ignition.gateway.opcua.server.api.DeviceContext;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadValueId;
import org.eclipse.milo.opcua.stack.core.types.structured.ViewDescription;
import org.eclipse.milo.opcua.stack.core.types.structured.WriteValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ModbusDevice extends ManagedAddressSpaceWithLifecycle implements Device {

  private final Logger logger = LoggerFactory.getLogger(getClass());

  private final ModbusPoller poller = new ModbusPoller("localhost", 502);
  private final SubscriptionModel subscriptionModel;

  private final DeviceContext context;
  private final ModbusDeviceConfig config;

  private static final Pattern opcode = Pattern.compile("\\](?:\\d+\\.)?([A-Za-z]+)(\\d+)");

    public ModbusDevice(DeviceContext context, ModbusDeviceConfig config) {
    super(context.getServer());

    this.context = context;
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

  private void onStartup() {
    // create a basic tag updater service, let the gateway run it separately from UA subscription
    // management
    poller.start();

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

    // fire initial subscription creation
    onDataItemsCreated(
            context.getSubscriptionModel()
                    .getDataItems(context.getName())
    );
    logger.info("started up");
  }

  private void onShutdown() {
    context.getSubscriptionModel()
            .getDataItems(context.getName())
            .forEach(item -> item.setQuality(new StatusCode(StatusCodes.Uncertain_LastUsableValue)));

    context.getGatewayContext()
            .getExecutionManager()
            .unRegister(ModbusDeviceExtensionPoint.TYPE_ID, context.getName());
    poller.close();
  }


  public void ensureNode(NodeId id) {
    logger.info("ensuring node");
    if (getNodeManager().containsNode(id)) return;

    String name = String.valueOf(id.getIdentifier());
    Matcher m = opcode.matcher(name);
    if (!m.find()) {
      logger.warn("ignoring unrecognized node id: {}", name);
      return;
    }
    final String op = m.group(1);
    final int address = Integer.parseInt(m.group(2));
    logger.info("ensurenode: {}, {}", op, address);
    logger.info("requested={} built={}", id, context.nodeId(name));
    UaVariableNode node = UaVariableNode.build(getNodeContext(), b ->
            b.setNodeId(id)
                    .setBrowseName(context.qualifiedName(name))
                    .setDisplayName(new LocalizedText(name))
                    .setDataType(OpcUaDataType.UInt32.getNodeId())
                    .setTypeDefinition(NodeIds.BaseDataVariableType)
                    .setAccessLevel(AccessLevel.READ_WRITE)
                    .setUserAccessLevel(AccessLevel.READ_WRITE)
                    .build()
    );


    logger.info("ensurenode: " + op + ", " + address);
    // an AttributeFilter is used so that when this node is asked for its value, it will call out to the
    // simulator
    node.getFilterChain().addLast(AttributeFilters.getValue(
            getAttributeContext ->
            {
                try {
                    return poller.getTrackedValue(op, address);
                } catch (ModbusExecutionException | ModbusTimeoutException | ModbusResponseException e) {
                    throw new RuntimeException(e);
                }
            })
    );

    getNodeManager().addNode(node);
  }


  // Create OPC nodes on a read (fires when a tag is created and at every sampling interval)
  @Override
  public List<DataValue> read(ReadContext ctx, Double maxAge, TimestampsToReturn timestamps,
                              List<ReadValueId> readValueIds) {
    logger.info("read: {}", readValueIds.stream()
            .map(r -> r.getNodeId().getIdentifier().toString())
            .toList());
    for (ReadValueId r : readValueIds) {
      ensureNode(r.getNodeId());
    }
    return super.read(ctx, maxAge, timestamps, readValueIds);
  }

  @Override
  public List<StatusCode> write(WriteContext context, List<WriteValue> writeValues) {

    for (WriteValue r : writeValues) {
      NodeId id = r.getNodeId();
      String path = String.valueOf(id.getIdentifier());
      poller.writeValue(0, r.getValue().getValue());
    }
    return super.write(context, writeValues);
  }

  @Override
  public List<ReferenceResult> browse(BrowseContext ctx, ViewDescription view, List<NodeId> nodeIds) {
    logger.info("browse: {}", nodeIds);
    return super.browse(ctx, view, nodeIds);
  }

  @Override
  public void onDataItemsCreated(List<DataItem> dataItems) {
    logger.info("Created data item");
    subscriptionModel.onDataItemsCreated(dataItems);
    // call a poller.register method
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
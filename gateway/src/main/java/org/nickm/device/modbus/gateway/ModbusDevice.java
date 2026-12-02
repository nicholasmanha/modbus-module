package org.nickm.device.modbus.gateway;

import com.inductiveautomation.ignition.gateway.opcua.server.api.Device;
import com.inductiveautomation.ignition.gateway.opcua.server.api.DeviceContext;
import java.util.List;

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
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.eclipse.milo.opcua.stack.core.types.structured.ReadValueId;
import org.eclipse.milo.opcua.stack.core.types.structured.ViewDescription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ModbusDevice extends ManagedAddressSpaceWithLifecycle implements Device {

  private final Logger logger = LoggerFactory.getLogger(getClass());

  private final ModbusPoller poller = new ModbusPoller("localhost", 502);
  private final SubscriptionModel subscriptionModel;

  private final DeviceContext context;
  private final ModbusDeviceConfig config;

  private UaFolderNode rootNode;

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
    rootNode = new UaFolderNode(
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


//  private void addDynamicNodes(UaFolderNode rootNode) {
//    String name = "dynamic";
//    UaFolderNode folder = new UaFolderNode(
//            getNodeContext(),
//            context.nodeId(name),
//            context.qualifiedName(name),
//            new LocalizedText(name)
//    );
//    getNodeManager().addNode(folder);
//
//    // addOrganizes is just a helper method to an OPC UA "Organizes" references to a folder node
//    rootNode.addOrganizes(folder);
//
//    for (int i = 0; i < config.general().tagCount(); i++) {
//      final int n = i;
//      String formattedName = String.format("%s%d", name, n);
//
//      UaVariableNode node = UaVariableNode.build(getNodeContext(), b ->
//              b.setNodeId(context.nodeId(String.format("%s/node%d", formattedName, n)))
//                      .setBrowseName(context.qualifiedName(formattedName))
//                      .setDisplayName(new LocalizedText(formattedName))
//                      .setDataType(OpcUaDataType.UInt32.getNodeId())
//                      .setTypeDefinition(NodeIds.BaseDataVariableType)
//                      .setAccessLevel(AccessLevel.READ_ONLY)
//                      .setUserAccessLevel(AccessLevel.READ_ONLY)
//                      .build()
//      );
//
//      // just tells our simulator to keep track of this node
//      simulator.addTrackedValue(formattedName, (long) i);
//
//      // an AttributeFilter is used so that when this node is asked for its value, it will call out to the
//      // simulator
//      node.getFilterChain().addLast(AttributeFilters.getValue(
//              getAttributeContext ->
//                      simulator.getTrackedValue(formattedName))
//      );
//
//      getNodeManager().addNode(node);
//      folder.addOrganizes(node);
//    }
//  }



  public void ensureNode(NodeId id) {
    logger.info("ensuring node");
    if (getNodeManager().containsNode(id)) return;
    String name = String.valueOf(id.getIdentifier());
    logger.info("requested={} built={}", id, context.nodeId(name));
    UaVariableNode node = UaVariableNode.build(getNodeContext(), b ->
            b.setNodeId(id)
                    .setBrowseName(context.qualifiedName(name))
                    .setDisplayName(new LocalizedText(name))
                    .setDataType(OpcUaDataType.UInt32.getNodeId())
                    .setTypeDefinition(NodeIds.BaseDataVariableType)
                    .setAccessLevel(AccessLevel.READ_ONLY)
                    .setUserAccessLevel(AccessLevel.READ_ONLY)
                    .build()
    );

    // just tells our simulator to keep track of this node
//      simulator.addTrackedValue(formattedName, (long) i);

    // an AttributeFilter is used so that when this node is asked for its value, it will call out to the
    // simulator
    node.getFilterChain().addLast(AttributeFilters.getValue(
            getAttributeContext ->
                    poller.getTrackedValue(name))
    );

    getNodeManager().addNode(node);
//    rootNode.addOrganizes(node);
  }

  // need an onCreateDataItem here to make the nodes lazily (when a tag is made, make the node.
  // OnDataItemsCreated will handle the subscription and register the node on the poller
  // under onCreateDataItem, make a ensureNode function to actually create the node.

//  @Override
//  public RevisedDataItemParameters onCreateDataItem(ReadValueId itemToMonitor, Double requestedSamplingInterval, UInteger requestedQueueSize) {
//    logger.info("Creating data item");
//    ensureNode(itemToMonitor);
//    return new RevisedDataItemParameters(requestedSamplingInterval, requestedQueueSize);
//  }



  @Override
  public void onDataItemsCreated(List<DataItem> dataItems) {
    logger.info("Created data item");
    subscriptionModel.onDataItemsCreated(dataItems);
    // call a poller.register method
  }

  @Override
  public List<DataValue> read(ReadContext ctx, Double maxAge, TimestampsToReturn timestamps,
                              List<ReadValueId> readValueIds) {
    logger.info("read: {}", readValueIds.stream().map(ReadValueId::getNodeId).toList());
    for (ReadValueId r : readValueIds) {
      ensureNode(r.getNodeId());
    }
    return super.read(ctx, maxAge, timestamps, readValueIds);
  }

  @Override
  public List<ReferenceResult> browse(BrowseContext ctx, ViewDescription view, List<NodeId> nodeIds) {
    logger.info("browse: {}", nodeIds);
    return super.browse(ctx, view, nodeIds);
  }

  @Override
  public RevisedDataItemParameters onCreateDataItem(ReadValueId itemToMonitor, Double requestedSamplingInterval, UInteger requestedQueueSize) {
    logger.info("created data item");
    return null;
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
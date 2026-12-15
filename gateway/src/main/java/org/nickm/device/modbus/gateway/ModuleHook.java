package org.nickm.device.modbus.gateway;

import com.inductiveautomation.ignition.common.BundleUtil;
import com.inductiveautomation.ignition.common.gson.Gson;
import com.inductiveautomation.ignition.common.gson.reflect.TypeToken;
import com.inductiveautomation.ignition.common.licensing.LicenseState;
import com.inductiveautomation.ignition.gateway.dataroutes.HttpMethod;
import com.inductiveautomation.ignition.gateway.dataroutes.PermissionType;
import com.inductiveautomation.ignition.gateway.dataroutes.RouteGroup;
import com.inductiveautomation.ignition.gateway.model.GatewayModule;
import com.inductiveautomation.ignition.gateway.web.systemjs.SystemJsModule;
import org.jspecify.annotations.NonNull;
import org.nickm.device.modbus.gateway.alias.AliasStore;
import org.nickm.device.modbus.gateway.alias.DeviceRegistry;
import org.nickm.device.modbus.gateway.alias.FunctionInvoker;
import org.nickm.device.modbus.gateway.alias.RegisterAlias;
import org.nickm.device.modbus.gateway.settings.ModbusDeviceSettings;
import com.inductiveautomation.ignition.gateway.config.migration.ExtensionPointRecordMigrationStrategy;
import com.inductiveautomation.ignition.gateway.config.migration.IdbMigrationStrategy;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import com.inductiveautomation.ignition.gateway.opcua.server.api.AbstractDeviceModuleHook;
import com.inductiveautomation.ignition.gateway.opcua.server.api.DeviceExtensionPoint;
import com.inductiveautomation.ignition.gateway.opcua.server.api.DeviceSettingsRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.List;
import java.util.Map;
import java.util.Optional;


@SuppressWarnings("unused")
public class ModuleHook extends AbstractDeviceModuleHook {

    private static final @NonNull String MODULE_ID = "org.modbus.device.modbus.ModbusDevice";
    private final Gson gson = new Gson();
    private final Logger logger = LoggerFactory.getLogger(getClass());
    private AliasStore aliasStore;
    private FunctionInvoker invoker;
    private static ModuleHook instance;

    public static ModuleHook get() {
        return instance;
    }

    public AliasStore aliasStore() {
        return aliasStore;
    }
    public FunctionInvoker invoker() {
        return invoker;
    }

    @Override
    public void setup(GatewayContext context) {
        instance = this;
        aliasStore = new AliasStore(context);
        invoker = new FunctionInvoker(context);
        super.setup(context);
        BundleUtil.get().addBundle(ModbusDevice.class);

        GatewayModule module = context.getModuleManager().getModule(MODULE_ID);

        SystemJsModule jsModule =
                new SystemJsModule(MODULE_ID,
                        "/res/web-ui-test/helloIgnition.js");

        // note that we are adding the nav to the "home" section of the nav by using getHome(), but this can be added
        // to different sections by using the appropriate method (IE: getPlatform(), getConnections(), getNetwork(), ect)
        context.getWebResourceManager().getNavigationModel().getHome().addCategory("webuiwebpage", cat -> cat
                .label("Web UI Webpage")
                .addPage("Hello Ignition", page -> page
                        .position(10)
                        // Note the second parameter is the name of the JS component that was exported
                        .mount("/hello-ignition", "HelloIgnition", jsModule)
                )
        );
    }

    @Override
    public void startup(LicenseState activationState) {
        super.startup(activationState);
    }

    @Override
    public void shutdown() {
        super.shutdown();

        BundleUtil.get().removeBundle(ModbusDevice.class);
    }

    // ExampleDeviceExtensionPoint is referring to the class
    // I think this function is used by the gateway to get its extension points?
    @Override
    protected List<DeviceExtensionPoint<?>> getDeviceExtensionPoints() {
        return List.of(new ModbusDeviceExtensionPoint());
    }

    @Override
    public List<IdbMigrationStrategy> getRecordMigrationStrategies() {
        @SuppressWarnings("deprecation")
        var strategy =
                ExtensionPointRecordMigrationStrategy.newBuilder(ModbusDeviceExtensionPoint.TYPE_ID)
                        .resourceType(DeviceExtensionPoint.DEVICE_RESOURCE_TYPE)
                        .profileMeta(DeviceSettingsRecord.META)
                        .settingsRecordForeignKey(ModbusDeviceSettings.DEVICE_SETTINGS)
                        .settingsMeta(ModbusDeviceSettings.META)
                        .settingsEncoder(
                                b -> b.withCustomFieldName(ModbusDeviceSettings.TAG_COUNT, "general.tagCount"))
                        .build();

        return List.of(strategy);
    }

    @Override
    public Optional<String> getMountedResourceFolder() {
        return Optional.of("mounted");
    }

    /**
     * Provides a chance for the module to mount any route handlers it wants. These will be active at
     * <tt>/data/module-id/*</tt> See {@link RouteGroup} for details. Will be called after startup().
     */
    @Override
    public void mountRouteHandlers(RouteGroup routes) {
        routes.newRoute("/devices/:name/aliases")
                .type(RouteGroup.TYPE_JSON)
                .method(HttpMethod.GET)
                .requirePermission(PermissionType.READ)
                .handler((req, res) -> {
                    String device = req.getParameter("name");
                    if (DeviceRegistry.get(device).isPresent()) {
                        return DeviceRegistry.get(device).get().getAliases();
                    } else {
                        return List.of();
                    }
                })
                .renderer(gson::toJson)
                .mount();

        routes.newRoute("/devices/:name/aliases")
                .type(RouteGroup.TYPE_JSON)
                .method(HttpMethod.PUT)
                .requirePermission(PermissionType.WRITE)
                .handler((req, res) -> {
                    try {
                        String device = req.getParameter("name");

                        List<RegisterAlias> aliases;
                        try {
                            aliases = gson.fromJson(req.readBody(),
                                    new TypeToken<List<RegisterAlias>>() {
                                    }.getType());
                        } catch (Exception e) {
                            logger.error("PUT aliases: could not parse body", e);
                            res.setStatus(400);
                            return Map.of("success", false, "message", "Invalid JSON: " + e.getMessage());
                        }
                        if (aliases == null) aliases = List.of();
                        logger.info("PUT aliases for '{}': parsed {} aliases", device, aliases.size());

                        aliasStore.save(device, aliases);

                        final List<RegisterAlias> saved = aliases;
                        boolean applied = DeviceRegistry.get(device)
                                .map(d -> {
                                    d.reloadAliases(saved);
                                    return true;
                                })
                                .orElse(false);

                        return Map.of("success", true, "applied", applied);

                    } catch (Exception e) {
                        logger.error("PUT aliases failed", e);
                        res.setStatus(500);
                        return Map.of("success", false, "message", String.valueOf(e));
                    }
                })
                .renderer(gson::toJson)
                .mount();

    }

    /**
     * Used by the mounting underneath /res/module-id/* and /data/module-id/* as an alternate mounting path instead
     * of your module id, if present.
     */
    @Override
    public Optional<String> getMountPathAlias() {
        return Optional.of("web-ui-test");
    }

}
package org.nickm.device.modbus.gateway;

import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.DefaultValue;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.Description;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.FormCategory;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.FormField;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.Label;
import com.inductiveautomation.ignition.gateway.dataroutes.openapi.annotations.Required;
import com.inductiveautomation.ignition.gateway.web.nav.FormFieldType;

public record ModbusDeviceConfig(General general) {

    record General(
            @FormCategory("GENERAL")
            @Label("Tag Count*")
            @FormField(FormFieldType.NUMBER)
            @DefaultValue("10")
            @Required
            @Description("Number of tags.")
            int tagCount,

            @FormCategory("GENERAL")
            @Label("Host")
            @FormField(FormFieldType.TEXT)
            @DefaultValue("e.g. 10.10.20.170")
            @Required
            @Description("The host of your Modbus device")
            String host,

            @FormCategory("GENERAL")
            @Label("Port*")
            @FormField(FormFieldType.NUMBER)
            @DefaultValue("502")
            @Required
            @Description("Port of your Modbus device.")
            int port
    ) {
    }
}
package org.nickm.device.modbus.gateway.alias;

import com.inductiveautomation.ignition.common.script.JythonExecException;
import com.inductiveautomation.ignition.common.script.ScriptManager;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import org.python.core.PyObject;
import org.python.core.PyStringMap;

public class FunctionInvoker {
    private final GatewayContext context;
    public FunctionInvoker(GatewayContext context) {
        this.context = context;
    }
    public boolean call(String functionName){
        try {
            ScriptManager manager = context.getProjectManager().getProjectScriptManager("test");
            PyStringMap locals = manager != null ? manager.createLocalsMap() : null;
            String[] parts = functionName.split("\\.");
            PyObject obj = locals != null ? locals.__finditem__("test") : null;
            for (int i = 1; i < parts.length; i++) {
                obj = obj.__findattr__(parts[i]);
                if (obj == null) {

                    return false;
                }
            }
            if (!obj.isCallable()) {

                return false;
            }
            PyObject result = manager.runFunction(obj, new PyObject[0]);

            return result != null && result.__nonzero__();
        } catch (JythonExecException e) {
            throw new RuntimeException(e);
        }
    }
}

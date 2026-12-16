package org.nickm.device.modbus.gateway.alias;

import com.inductiveautomation.ignition.common.script.JythonExecException;
import com.inductiveautomation.ignition.common.script.ScriptManager;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;
import org.python.core.Py;
import org.python.core.PyObject;
import org.python.core.PyStringMap;
import org.slf4j.LoggerFactory;

public class FunctionInvoker {
    private final GatewayContext context;
    public FunctionInvoker(GatewayContext context) {
        this.context = context;
    }
    public Object call(String project, String functionPath, Object value) {
        try {
            ScriptManager manager = context.getProjectManager().getProjectScriptManager(project);
            if (manager == null) return null;

            PyStringMap locals = manager.createLocalsMap();
            String[] parts = functionPath.split("\\.");

            PyObject obj = locals.__finditem__(parts[0]);
            for (int i = 1; obj != null && i < parts.length; i++) {
                obj = obj.__findattr__(parts[i]);
            }
            if (obj == null || !obj.isCallable()) return null;

            PyObject result = manager.runFunction(obj, new PyObject[] { Py.java2py(value) });
            return (result == null || result == Py.None) ? null : result.__tojava__(Object.class);
        } catch (Exception e) {
            LoggerFactory.getLogger(FunctionInvoker.class).warn("Error calling {}", functionPath, e);
            return null;
        }
    }
}

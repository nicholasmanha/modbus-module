package org.nickm.device.modbus.gateway.alias;

import com.inductiveautomation.ignition.common.gson.Gson;
import com.inductiveautomation.ignition.common.gson.GsonBuilder;
import com.inductiveautomation.ignition.common.gson.JsonObject;
import com.inductiveautomation.ignition.common.gson.reflect.TypeToken;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

public class AliasStore {
    private static final Type LIST_TYPE = new TypeToken<List<RegisterAlias>>() {
    }.getType();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path dir;

    public AliasStore(GatewayContext context) {
        this.dir = context.getSystemManager().getDataDir().toPath()
                .resolve("modules").resolve("modbus-aliases");
    }

    public synchronized void save(String device, List<RegisterAlias> aliases) throws IOException, IOException {
        Files.createDirectories(dir);
        Path target = dir.resolve("test.json");
        Path tmp = dir.resolve("test.json.tmp");

        JsonObject json = new JsonObject();
        json.addProperty("test", "test");

        Files.writeString(tmp, gson.toJson(json));
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
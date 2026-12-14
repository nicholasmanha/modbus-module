package org.nickm.device.modbus.gateway.alias;

import com.inductiveautomation.ignition.common.gson.Gson;
import com.inductiveautomation.ignition.common.gson.GsonBuilder;
import com.inductiveautomation.ignition.common.gson.reflect.TypeToken;
import com.inductiveautomation.ignition.gateway.model.GatewayContext;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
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
                .resolve("config").resolve("resources").resolve("core").resolve("com.inductiveautomation.opcua").resolve("device");
    }

    public synchronized List<RegisterAlias> load(String device) {
        Path file = aliasFile(device);
        if (!Files.exists(file)) return List.of();
        try (Reader r = Files.newBufferedReader(file)) {
            List<RegisterAlias> list = gson.fromJson(r, LIST_TYPE);
            return list != null ? list : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized void save(String device, List<RegisterAlias> aliases) throws IOException {
        Path devicePath = dir.resolve(device);
        if (!Files.isDirectory(devicePath)) {
            throw new IOException("No config folder for device: " + device);
        }

        Path target = aliasFile(device);
        Path tmp = devicePath.resolve("aliases.json.tmp");
        Files.writeString(tmp, gson.toJson(aliases));
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private Path aliasFile(String device) {
        return dir.resolve(device).resolve("aliases.json");
    }
}
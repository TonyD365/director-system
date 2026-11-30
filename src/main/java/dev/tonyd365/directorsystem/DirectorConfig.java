package dev.tonyd365.directorsystem;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** config/directorsystem.json. The HTTP output is off by default and listens on localhost only. */
public final class DirectorConfig {
    /** Serve the pictures over HTTP (client side: the game that renders them). */
    public boolean httpEnabled = false;
    public int httpPort = 8765;
    /** false: only this computer (127.0.0.1) can connect; true: other computers on the network too. */
    public boolean httpAllowNetwork = false;

    public static DirectorConfig load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("directorsystem.json");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        DirectorConfig c = new DirectorConfig();
        try {
            if (Files.exists(file)) {
                c = gson.fromJson(Files.readString(file), DirectorConfig.class);
            } else {
                Files.writeString(file, gson.toJson(c));
            }
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("Could not read {}: {}", file, e.toString());
        }
        if (Boolean.getBoolean("directorsystem.http")) {
            c.httpEnabled = true;
            c.httpPort = Integer.getInteger("directorsystem.httpPort", c.httpPort);
        }
        return c;
    }
}

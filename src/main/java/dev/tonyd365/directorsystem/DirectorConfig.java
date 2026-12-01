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

    /**
     * How good the pictures on screens and monitors in the world are: "off" (none), "low", "medium" or "high". It sets
     * how often they are redrawn and how large the world is drawn for them.
     */
    public String feedQuality = "medium";
    /** Screens and monitors further away than this (blocks) show a still picture and cost nothing. */
    public int feedDistance = 64;
    /** The frame rate the pictures give way to: when the game runs slower than this they are drawn less often. */
    public int targetFps = 60;
    /** Height of the program picture the HTTP output serves (16:9, the width follows): 576, 720, 1024 or 1080. The screens in the world stay small. */
    public int httpHeight = 1024;
    /** Old setting from before httpHeight: only read, to convert an old file (0 = not set). */
    public int httpWidth;
    /** Pictures per second of the program over HTTP, 5..60. The world is drawn once more for each, so 60 needs a fast computer. */
    public int httpFps = 60;
    /** Pictures per second of a single camera over HTTP (/camera/N), 1..60; they are 1280 x 720. */
    public int httpCameraFps = 15;
    /** JPEG quality of the HTTP pictures, 1..100. */
    public int httpQuality = 80;

    /** Tell a player who has Theatrical without Theatrical Boost that light beams will be missing from the pictures. */
    public boolean boostNotice = true;

    public static final int[] HEIGHTS = {576, 720, 1024, 1080};

    /** 16:9, rounded down to an even number. */
    public static int widthOf(int height) {
        return (height * 16 / 9) & ~1;
    }

    /** Server: how far (blocks) a camera may be from its desk and still have signal. */
    public int cameraRange = 512;
    /** Server: keep the chunk of every paired camera loaded (needed beyond the view distance), and for at most this many cameras on the server. */
    public boolean keepCamerasLoaded = true;
    public int maxLoadedCameras = 16;

    /** Server: let clients ask for the chunks around a far camera (the client needs Sodium to draw them). */
    public boolean remoteChunks = true;
    /** Chunks around a far camera, in each direction (1..7): radius 5 is 11 x 11 = 121 chunks. */
    public int remoteRadius = 5;
    /** Far cameras one player can watch at once, and far areas on the whole server (shared chunks and tickets are counted once). */
    public int remoteCamerasPerPlayer = 4;
    public int remoteAreasPerServer = 16;
    /** Chunk packets sent per tick to one player for far areas. */
    public int remoteChunksPerTick = 4;
    /** An area is let go this many seconds after the last time its picture was wanted. */
    public int remoteReleaseSeconds = 10;
    /** The desk must be within this many blocks of the player who asks. */
    public int remoteDeskRange = 128;

    private static DirectorConfig instance;

    /** The settings, read once (both the game and a dedicated server read config/directorsystem.json). */
    public static synchronized DirectorConfig get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    public static DirectorConfig load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("minecraft_live_director_system.json");
        // the mod id was renamed (0.1.0-beta.2): a config of beta.1 is copied over, the old file is left where it is
        Path old = FabricLoader.getInstance().getConfigDir().resolve("directorsystem.json");
        try {
            if (!Files.exists(file) && Files.exists(old)) {
                Files.copy(old, file);
            }
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("Could not copy {}: {}", old, e.toString());
        }
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        DirectorConfig c = new DirectorConfig();
        try {
            if (Files.exists(file)) {
                String text = Files.readString(file);
                c = gson.fromJson(text, DirectorConfig.class);
                var json = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
                if (json.has("httpWidth") && !json.has("httpHeight") && c.httpWidth > 0 && c.httpWidth != 1280) {   // 1280 was the old default: not a choice
                    c.httpHeight = c.httpWidth * 9 / 16;   // an old file: keep its picture size (snapped below)
                }
            } else {
                Files.writeString(file, gson.toJson(c));
            }
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("Could not read {}: {}", file, e.toString());
        }
        int best = HEIGHTS[0];
        for (int h : HEIGHTS) {
            best = Math.abs(h - c.httpHeight) < Math.abs(best - c.httpHeight) ? h : best;
        }
        c.httpHeight = best;
        c.httpFps = Math.max(5, Math.min(60, c.httpFps));
        c.httpCameraFps = Math.max(1, Math.min(60, c.httpCameraFps));
        c.httpQuality = Math.max(1, Math.min(100, c.httpQuality));
        c.remoteRadius = Math.max(1, Math.min(7, c.remoteRadius));
        c.remoteCamerasPerPlayer = Math.max(1, Math.min(8, c.remoteCamerasPerPlayer));
        c.remoteAreasPerServer = Math.max(0, Math.min(64, c.remoteAreasPerServer));
        c.remoteChunksPerTick = Math.max(1, Math.min(32, c.remoteChunksPerTick));
        c.remoteReleaseSeconds = Math.max(2, Math.min(300, c.remoteReleaseSeconds));
        c.cameraRange = Math.max(16, Math.min(2048, c.cameraRange));
        c.maxLoadedCameras = Math.max(0, Math.min(256, c.maxLoadedCameras));
        if (Boolean.getBoolean("directorsystem.http")) {
            c.httpEnabled = true;
            c.httpPort = Integer.getInteger("directorsystem.httpPort", c.httpPort);
        }
        return c;
    }
}

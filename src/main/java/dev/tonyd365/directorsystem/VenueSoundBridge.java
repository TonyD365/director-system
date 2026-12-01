package dev.tonyd365.directorsystem;

import java.lang.reflect.Proxy;

/**
 * Listens to VenueSound's speakers (its {@code api.SpeakerAudio}) without needing VenueSound to compile or to run:
 * only called when VenueSound is installed, and then only through reflection, so a version without the API just logs a line.
 */
final class VenueSoundBridge {
    private VenueSoundBridge() {
    }

    static void connect() {
        try {
            Class<?> api = Class.forName("dev.tonyd365.venuesound.api.SpeakerAudio");
            Class<?> listener = Class.forName("dev.tonyd365.venuesound.api.SpeakerAudio$Listener");
            Object proxy = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (p, method, args) -> {
                if (method.getName().equals("onFrame")) {
                    PaMixer.onFrame((net.minecraft.server.level.ServerLevel) args[0], (net.minecraft.core.BlockPos) args[1], (double) args[2],
                            (double) args[3], (double) args[4], (int) args[5], (short[]) args[6]);
                }
                return null;
            });
            api.getMethod("register", listener).invoke(null, proxy);
            PaMixer.enable();
            DirectorSystem.LOGGER.info("Listening to VenueSound speakers for the camera microphones");
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            DirectorSystem.LOGGER.info("VenueSound has no speaker audio API in this version: speakers are not heard by the camera microphones");
        } catch (Throwable t) {
            DirectorSystem.LOGGER.warn("Could not listen to VenueSound speakers: {}", t.toString());
        }
    }
}

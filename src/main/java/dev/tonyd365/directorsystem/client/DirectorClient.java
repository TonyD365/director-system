package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorConfig;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class DirectorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        DirectorSystem.openText = (pos, index) -> Minecraft.getInstance().setScreen(new TextEntryScreen(pos, index));
        BlockEntityRenderers.register(DirectorSystem.DESK_BE, DeskRenderer::new);
        BlockEntityRenderers.register(DirectorSystem.SCREEN_BE, ScreenRenderer::new);
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be, world) -> {
            if (be instanceof DeskBlockEntity d) {
                Feeds.desks.add(d);
            }
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be, world) -> {
            if (be instanceof DeskBlockEntity d) {
                Feeds.desks.remove(d);
            }
        });
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            DeskHud.tick(mc);
            Feeds.tick(mc);
        });
        HudRenderCallback.EVENT.register(DeskHud::render);
        DirectorConfig cfg = DirectorConfig.load();
        if (cfg.httpEnabled) {
            HttpOut.start(cfg);
        }
        SelfTest.register();
    }
}

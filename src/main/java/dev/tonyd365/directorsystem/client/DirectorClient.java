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
        BlockEntityRenderers.register(DirectorSystem.CCU_BE, CcuRenderer::new);
        BlockEntityRenderers.register(DirectorSystem.CAMERA_BE, CameraRenderer::new);
        CameraRenderer.registerModels();
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, ctx) -> {
            if (renderer instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer pr) {
                helper.register(new ShoulderCameraLayer(pr));
            }
        });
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
            Baked.frame();
            Feeds.tick(mc);
        });
        HudRenderCallback.EVENT.register(DeskHud::render);
        DirectorConfig cfg = DirectorConfig.load();
        if (cfg.httpEnabled) {
            HttpOut.start(cfg);
        }
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(
                new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                    @Override
                    public net.minecraft.resources.ResourceLocation getFabricId() {
                        return DirectorSystem.id("baked");
                    }

                    @Override
                    public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager manager) {
                        Baked.reload();
                    }
                });
        SelfTest.register();
    }
}

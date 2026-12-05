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
            } else if (be instanceof dev.tonyd365.directorsystem.CameraBlockEntity c && c.isCrane()) {
                Cranes.LIST.add(c);
            }
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.RemoteChunks.SLOTS, (client, handler, buf, sender) -> {
            int n = buf.readVarInt();
            long[] chunks = new long[n];
            int[] slots = new int[n];
            for (int i = 0; i < n; i++) {
                chunks[i] = buf.readLong();
                slots[i] = buf.readVarInt();
            }
            client.execute(() -> RemoteClient.claim(client, chunks, slots));
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.RemoteChunks.FORGET, (client, handler, buf, sender) -> {
            long[] chunks = new long[buf.readVarInt()];
            for (int i = 0; i < chunks.length; i++) {
                chunks[i] = buf.readLong();
            }
            client.execute(() -> RemoteClient.forget(client, chunks));
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.CamControl.STATE, (client, handler, buf, sender) -> {
            boolean on = buf.readBoolean();
            var pos = on ? buf.readBlockPos() : net.minecraft.core.BlockPos.ZERO;
            int slot = on ? buf.readByte() : 0;
            client.execute(() -> CamControlClient.state(client, on, pos, slot));
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.DeskNet.BAR, (client, handler, buf, sender) -> {
            var pos = buf.readBlockPos();
            float v = buf.readFloat();
            client.execute(() -> {
                if (client.level != null && client.level.getBlockEntity(pos) instanceof DeskBlockEntity d) {
                    d.tbar = v;
                }
            });
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.DeskNet.RIGS, (client, handler, buf, sender) -> {
            var pos = buf.readBlockPos();
            int n = buf.readVarInt();
            float[][] v = new float[n][5];
            for (int k = 0; k < n; k++) {
                v[k] = new float[] {buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()};
            }
            client.execute(() -> {
                if (client.level != null && client.level.getBlockEntity(pos) instanceof DeskBlockEntity d) {
                    for (float[] r : v) {
                        if (!CamControlClient.owns(d, (int) r[0])) {
                            d.applyRig((int) r[0], r[1], r[2], r[3], r[4]);
                        }
                    }
                }
            });
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.CraneNet.STATE, (client, handler, buf, sender) -> {
            var pos = buf.readBlockPos();
            float yaw = buf.readFloat(), pitch = buf.readFloat();
            java.util.UUID op = buf.readBoolean() ? buf.readUUID() : null;
            client.execute(() -> {
                if (client.level != null && client.level.getBlockEntity(pos) instanceof dev.tonyd365.directorsystem.CameraBlockEntity c) {
                    c.applyState(yaw, pitch, op);
                }
            });
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be, world) -> {
            if (be instanceof DeskBlockEntity d) {
                Feeds.desks.remove(d);
            } else if (be instanceof dev.tonyd365.directorsystem.CameraBlockEntity c) {
                Cranes.LIST.remove(c);
            }
        });
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            DeskHud.tick(mc);
            Baked.frame();
            RemoteClient.tick(mc);
            CamControlClient.tick(mc);
            Feeds.tick(mc);
        });
        HudRenderCallback.EVENT.register(DeskHud::render);
        DirectorConfig cfg = DirectorConfig.load();
        Feeds.config = cfg;
        BoostNotice.register(cfg);
        if (cfg.httpEnabled) {
            HttpOut.start(cfg);
            // tell the server this client wants the sound the microphones hear (for the WAV streams)
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
                var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
                buf.writeBoolean(true);
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(dev.tonyd365.directorsystem.AudioNet.LISTEN, buf);
            });
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.AudioNet.EVENT, (client, handler, buf, sender) -> {
                var id = buf.readResourceLocation();
                float vol = buf.readFloat(), pitch = buf.readFloat();
                int bus = buf.readByte();
                AudioMixer.event(id, vol, pitch, bus);
            });
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(dev.tonyd365.directorsystem.AudioNet.PCM, (client, handler, buf, sender) -> {
                int bus = buf.readByte(), n = buf.readVarInt();
                short[] f = new short[n];
                for (int i = 0; i < n; i++) {
                    f[i] = buf.readShort();
                }
                AudioMixer.pcm(bus, f);
            });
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
        HttpFpsTest.register();
    }
}

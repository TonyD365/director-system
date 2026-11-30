package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DirectorSystem;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class DirectorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        DirectorSystem.openDeskScreen = pos -> Minecraft.getInstance().setScreen(new DeskScreen(pos));
        BlockEntityRenderers.register(DirectorSystem.DESK_BE, DeskRenderer::new);
        SelfTest.register();
    }
}

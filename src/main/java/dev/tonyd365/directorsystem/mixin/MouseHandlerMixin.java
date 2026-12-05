package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.DeskNet;
import dev.tonyd365.directorsystem.client.DeskHud;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The mouse wheel moves the fader (or zooms) under the crosshair instead of changing the hotbar slot. */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @org.spongepowered.asm.mixin.Shadow
    private double accumulatedDX;
    @org.spongepowered.asm.mixin.Shadow
    private double accumulatedDY;

    /** While controlling a camera the mouse turns the camera, never the player. */
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void directorsystem$turn(CallbackInfo ci) {
        if (dev.tonyd365.directorsystem.client.CamControlClient.active()) {
            dev.tonyd365.directorsystem.client.CamControlClient.mouse(accumulatedDX, accumulatedDY);
            accumulatedDX = 0;
            accumulatedDY = 0;
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void directorsystem$scroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (window == mc.getWindow().getWindow() && mc.screen == null && yOffset != 0 && dev.tonyd365.directorsystem.client.CamControlClient.active()) {
            dev.tonyd365.directorsystem.client.CamControlClient.scroll(yOffset);
            ci.cancel();
            return;
        }
        if (window == mc.getWindow().getWindow() && dev.tonyd365.directorsystem.client.Cranes.scroll(mc, yOffset)) {
            ci.cancel();
            return;
        }
        if (window != mc.getWindow().getWindow() || mc.screen != null || yOffset == 0 || DeskHud.hover == null || DeskHud.hoverEntity == null || !DeskHud.hoverEntity.scrollable(DeskHud.hover)
                || !(mc.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        var buf = PacketByteBufs.create();
        DeskNet.writeScroll(buf, DeskHud.hoverMain, hit.getLocation(), yOffset > 0 ? 1 : -1);
        ClientPlayNetworking.send(DeskNet.SCROLL, buf);
        ci.cancel();
    }
}

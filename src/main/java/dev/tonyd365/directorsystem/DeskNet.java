package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Client to server: a mouse-wheel notch over a desk control, and text typed for an on-air graphic. Button presses are plain right-clicks. */
public final class DeskNet {
    public static final ResourceLocation SCROLL = DirectorSystem.id("desk_scroll");
    public static final ResourceLocation HOLD = DirectorSystem.id("desk_hold");
    public static final ResourceLocation TEXT = DirectorSystem.id("desk_text");

    private DeskNet() {
    }

    public static void writeScroll(FriendlyByteBuf buf, BlockPos main, Vec3 hit, int dir) {
        buf.writeBlockPos(main);
        buf.writeDouble(hit.x);
        buf.writeDouble(hit.y);
        buf.writeDouble(hit.z);
        buf.writeByte(dir);
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(SCROLL, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int dir = buf.readByte() > 0 ? 1 : -1;
            server.execute(() -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 100 || !(player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk)) {
                    return;
                }
                Panel.Pt p = Panel.local(pos, desk.getBlockState().getValue(DeskBlock.FACING), hit);
                Panel.Control c = Panel.at(p.u(), p.v());
                if (c != null) {
                    DeskControls.scroll(desk, c, dir);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(HOLD, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            buf.readByte();
            server.execute(() -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 100 || !(player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk)) {
                    return;
                }
                Panel.Pt p = Panel.local(pos, desk.getBlockState().getValue(DeskBlock.FACING), hit);
                Panel.Control c = Panel.at(p.u(), p.v());
                if (c != null) {
                    DeskControls.hold(desk, c, p);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(TEXT, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            int index = buf.readByte();
            String text = buf.readUtf(120);
            server.execute(() -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 100 && player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk) {
                    desk.setText(index, text);
                }
            });
        });
    }
}

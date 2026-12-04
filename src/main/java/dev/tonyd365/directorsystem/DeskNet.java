package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Client to server: a mouse-wheel notch over a console control, the right button held on one, and text typed for an on-air graphic. Plain presses are right-clicks. */
public final class DeskNet {
    public static final ResourceLocation SCROLL = DirectorSystem.id("desk_scroll");
    public static final ResourceLocation HOLD = DirectorSystem.id("desk_hold");
    public static final ResourceLocation TEXT = DirectorSystem.id("desk_text");

    /** Server to client: the rigs that moved this tick (slot and the four values each), not the whole desk. */
    public static final ResourceLocation RIGS = DirectorSystem.id("desk_rigs");
    /** Rig packets sent (for the self-test). */
    public static volatile int rigPackets;

    /** Client to server: the dragged T-bar (desk, position, still held). Server to client: a bar that moved. */
    public static final ResourceLocation TBAR = DirectorSystem.id("desk_tbar"), BAR = DirectorSystem.id("desk_bar");

    private DeskNet() {
    }

    public static void sendRigs(DeskBlockEntity d, int mask) {
        if (!(d.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) || mask == 0) {
            return;
        }
        for (var p : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(sl, d.getBlockPos())) {
            var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeBlockPos(d.getBlockPos());
            buf.writeVarInt(Integer.bitCount(mask));
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                if ((mask >> i & 1) != 0) {
                    buf.writeByte(i);
                    buf.writeFloat(d.pan[i]);
                    buf.writeFloat(d.tilt[i]);
                    buf.writeFloat(d.zoom[i]);
                    buf.writeFloat(d.track[i]);
                }
            }
            ServerPlayNetworking.send(p, RIGS, buf);
            rigPackets++;
        }
    }

    public static void sendBar(DeskBlockEntity d) {
        if (d.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
            for (var p : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(sl, d.getBlockPos())) {
                var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
                buf.writeBlockPos(d.getBlockPos());
                buf.writeFloat(d.tbar);
                ServerPlayNetworking.send(p, BAR, buf);
            }
        }
    }

    public static void writeScroll(FriendlyByteBuf buf, BlockPos main, Vec3 hit, int dir) {
        buf.writeBlockPos(main);
        buf.writeDouble(hit.x);
        buf.writeDouble(hit.y);
        buf.writeDouble(hit.z);
        buf.writeByte(dir);
    }

    private interface Action {
        void run(ConsoleEntity ce, Panel.Control c, Panel.Pt p, int dir);
    }

    private static void handle(Player player, BlockPos pos, Vec3 hit, int dir, Action action) {
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 144 || !(player.level().getBlockEntity(pos) instanceof ConsoleEntity ce)) {
            return;
        }
        var state = player.level().getBlockState(pos);
        if (!state.hasProperty(ConsoleBlock.FACING)) {
            return;
        }
        Panel.Pt p = ce.panel().local(pos, state.getValue(ConsoleBlock.FACING), hit);
        Panel.Control c = ce.panel().at(p.u(), p.v(), ce.panelPage());
        if (c != null) {
            action.run(ce, c, p, dir);
        }
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(TBAR, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            float v = buf.readFloat();
            boolean held = buf.readBoolean();
            server.execute(() -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 100 && Float.isFinite(v) && player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof DeskBlockEntity d) {
                    d.drag(player.getUUID(), v, held);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(SCROLL, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int dir = buf.readByte() > 0 ? 1 : -1;
            server.execute(() -> handle(player, pos, hit, dir, (ce, c, p, d) -> ce.scroll(c, d)));
        });
        ServerPlayNetworking.registerGlobalReceiver(HOLD, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            buf.readByte();
            server.execute(() -> handle(player, pos, hit, 0, (ce, c, p, d) -> ce.hold(c, p)));
        });
        ServerPlayNetworking.registerGlobalReceiver(TEXT, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            int index = buf.readByte();
            String text = buf.readUtf(120);
            server.execute(() -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 144 && player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk) {
                    desk.setText(index, text);
                }
            });
        });
    }
}

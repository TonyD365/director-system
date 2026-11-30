package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** The one packet: a button pressed on the desk screen. The desk's state comes back through its block entity data. */
public final class DeskNet {
    public static final ResourceLocation ACTION = DirectorSystem.id("desk_action");
    public static final int SET_PGM = 0, SET_PVW = 1, CUT = 2, AUTO = 3, FTB = 4;

    private DeskNet() {
    }

    public static void write(FriendlyByteBuf buf, BlockPos pos, int action, int arg) {
        buf.writeBlockPos(pos);
        buf.writeByte(action);
        buf.writeByte(arg);
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ACTION, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            int action = buf.readByte();
            int arg = buf.readByte();
            server.execute(() -> {
                if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64
                        || !(player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk)) {
                    return;
                }
                apply(desk, action, arg);
            });
        });
    }

    /** Runs an action on a desk (server side). */
    public static void apply(DeskBlockEntity desk, int action, int arg) {
        switch (action) {
            case SET_PGM -> desk.setPgm(arg);
            case SET_PVW -> desk.setPvw(arg);
            case CUT -> desk.cut();
            case AUTO -> desk.auto();
            case FTB -> desk.fadeToBlack();
            default -> { }
        }
    }
}

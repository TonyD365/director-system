package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.RemoteChunks;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** A player who watches a far area is among the watchers of its chunks: block, block entity and light updates follow. */
@Mixin(ChunkMap.class)
public class ChunkMapMixin {
    @Shadow
    @Final
    ServerLevel level;

    @Inject(method = "getPlayers", at = @At("RETURN"), cancellable = true)
    private void directorsystem$watchers(ChunkPos pos, boolean border, CallbackInfoReturnable<List<ServerPlayer>> cir) {
        if (border || !RemoteChunks.anyWatchers()) {
            return;
        }
        List<ServerPlayer> l = null;
        for (ServerPlayer p : level.players()) {
            if (RemoteChunks.watches(p.getUUID(), pos.toLong()) && !cir.getReturnValue().contains(p)) {
                if (l == null) {
                    l = new ArrayList<>(cir.getReturnValue());
                }
                l.add(p);
            }
        }
        if (l != null) {
            cir.setReturnValue(l);
        }
    }
}

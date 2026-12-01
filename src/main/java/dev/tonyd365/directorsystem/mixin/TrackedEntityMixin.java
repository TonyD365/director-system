package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.RemoteChunks;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/** An entity in a chunk a player watches as a far area is seen by that player, whatever the distance. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public class TrackedEntityMixin {
    @Shadow
    @Final
    ServerEntity serverEntity;
    @Shadow
    @Final
    Entity entity;
    @Shadow
    @Final
    private Set<ServerPlayerConnection> seenBy;

    @Inject(method = "updatePlayer", at = @At("HEAD"), cancellable = true)
    private void directorsystem$far(ServerPlayer player, CallbackInfo ci) {
        if (player != entity && RemoteChunks.anyWatchers() && RemoteChunks.watches(player.getUUID(), entity.chunkPosition().toLong())) {
            if (seenBy.add(player.connection)) {
                serverEntity.addPairing(player);
            }
            ci.cancel();
        }
    }
}

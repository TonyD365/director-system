package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.RemoteClient;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The vanilla "this chunk left your view" must not drop a far chunk: only the server's own forget does. */
@Mixin(ClientChunkCache.class)
public class ClientChunkCacheMixin {
    @Inject(method = "drop", at = @At("HEAD"), cancellable = true)
    private void directorsystem$keep(int x, int z, CallbackInfo ci) {
        if (!RemoteClient.dropping && RemoteClient.SLOT.containsKey(ChunkPos.asLong(x, z))) {
            ci.cancel();
        }
    }
}

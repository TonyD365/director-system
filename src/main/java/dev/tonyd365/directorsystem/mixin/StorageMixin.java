package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.RemoteClient;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The client's chunk store (a ring around the player) gets extra slots at its end for far chunks. */
@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage")
public class StorageMixin {
    @Shadow
    @Final
    private int viewRange;

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/atomic/AtomicReferenceArray;<init>(I)V"))
    private int directorsystem$size(int n) {
        return n + dev.tonyd365.directorsystem.RemoteChunks.MAX_SLOTS;
    }

    @Inject(method = "inRange", at = @At("HEAD"), cancellable = true)
    private void directorsystem$inRange(int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (RemoteClient.SLOT.containsKey(ChunkPos.asLong(x, z))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getIndex", at = @At("HEAD"), cancellable = true)
    private void directorsystem$index(int x, int z, CallbackInfoReturnable<Integer> cir) {
        Integer slot = RemoteClient.SLOT.get(ChunkPos.asLong(x, z));
        if (slot != null) {
            cir.setReturnValue(viewRange * viewRange + slot);
        }
    }
}

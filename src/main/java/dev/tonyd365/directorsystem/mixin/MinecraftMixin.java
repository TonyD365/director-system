package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.Cranes;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A right-click on a crane's grip (or any right-click while holding one) goes to the crane, not to the game. */
@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void directorsystem$useCrane(CallbackInfo ci) {
        if (Cranes.click((Minecraft) (Object) this)) {
            ci.cancel();
        }
    }
}

package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.CamControlClient;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While controlling a camera the player does not move (W and S move the camera instead). */
@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void directorsystem$freeze(boolean slow, float factor, CallbackInfo ci) {
        if (CamControlClient.active()) {
            Input in = (Input) (Object) this;
            in.forwardImpulse = 0;
            in.leftImpulse = 0;
            in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
        }
    }
}

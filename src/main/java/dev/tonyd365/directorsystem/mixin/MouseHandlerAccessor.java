package dev.tonyd365.directorsystem.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For the self-test: a mouse movement as the game takes it. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("accumulatedDX")
    void directorsystem$setDX(double dx);

    @Invoker("turnPlayer")
    void directorsystem$turn();
}

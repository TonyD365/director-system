package dev.tonyd365.directorsystem.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The directions blocks and panels are lit from, to turn them for a picture kept in video memory. */
@Mixin(RenderSystem.class)
public interface ShaderLightsAccessor {
    @Accessor(value = "shaderLightDirections", remap = false)
    static Vector3f[] directorsystem$lights() {
        throw new AssertionError();
    }
}

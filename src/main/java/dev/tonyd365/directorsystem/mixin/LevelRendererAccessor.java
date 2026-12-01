package dev.tonyd365.directorsystem.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
    @Accessor("entityTarget")
    RenderTarget directorsystem$entityTarget();

    @Accessor("entityTarget")
    void directorsystem$setEntityTarget(RenderTarget target);
}

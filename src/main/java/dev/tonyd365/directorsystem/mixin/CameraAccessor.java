package dev.tonyd365.directorsystem.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The state the main camera keeps between frames. Drawing a camera's picture sets it to the camera's marker entity;
 * Camera.tick then eases the eye height to the marker's (0), which sank the player's view. So the picture code saves
 * and restores all of it.
 */
@Mixin(Camera.class)
public interface CameraAccessor {
    @Accessor("entity")
    Entity directorsystem$entity();

    @Accessor("entity")
    void directorsystem$setEntity(Entity entity);

    @Accessor("eyeHeight")
    float directorsystem$eyeHeight();

    @Accessor("eyeHeight")
    void directorsystem$setEyeHeight(float v);

    @Accessor("eyeHeightOld")
    float directorsystem$eyeHeightOld();

    @Accessor("eyeHeightOld")
    void directorsystem$setEyeHeightOld(float v);
}

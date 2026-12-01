package dev.tonyd365.directorsystem.mixin;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Worlds saved by 0.1.0-beta.1 name the blocks, items and block entities "directorsystem:...": the mod id was renamed to
 * minecraft_live_director_system. When one of those old names is looked up in the block, item or block entity type registry it is read as
 * the new name (the old id is not registered, so it never hides anything). Every lookup by name goes through one of these five methods:
 * chunk palettes, ticks, item stacks and block entities (Registry.byNameCodec, DefaultedMappedRegistry, getOptional) and the holder lookups.
 */
@Mixin(MappedRegistry.class)
public abstract class MappedRegistryMixin<T> {
    private static final String OLD = "directorsystem", NEW = "minecraft_live_director_system";
    private static final boolean OFF = Boolean.getBoolean("directorsystem.noremap");

    private boolean directorsystem$ours() {
        if (OFF) {
            return false;
        }
        ResourceLocation r = ((MappedRegistry<?>) (Object) this).key().location();
        return r.equals(Registries.BLOCK.location()) || r.equals(Registries.ITEM.location()) || r.equals(Registries.BLOCK_ENTITY_TYPE.location());
    }

    private static ResourceLocation directorsystem$map(ResourceLocation l) {
        return l != null && OLD.equals(l.getNamespace()) ? new ResourceLocation(NEW, l.getPath()) : l;
    }

    @ModifyVariable(method = "get(Lnet/minecraft/resources/ResourceLocation;)Ljava/lang/Object;", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation directorsystem$get(ResourceLocation l) {
        return directorsystem$ours() ? directorsystem$map(l) : l;
    }

    @ModifyVariable(method = "containsKey(Lnet/minecraft/resources/ResourceLocation;)Z", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation directorsystem$contains(ResourceLocation l) {
        return directorsystem$ours() ? directorsystem$map(l) : l;
    }

    @ModifyVariable(method = "get(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;", at = @At("HEAD"), argsOnly = true)
    private ResourceKey<T> directorsystem$getKey(ResourceKey<T> k) {
        return directorsystem$ours() ? directorsystem$mapKey(k) : k;
    }

    @ModifyVariable(method = "getHolder(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;", at = @At("HEAD"), argsOnly = true)
    private ResourceKey<T> directorsystem$holder(ResourceKey<T> k) {
        return directorsystem$ours() ? directorsystem$mapKey(k) : k;
    }

    @ModifyVariable(method = "containsKey(Lnet/minecraft/resources/ResourceKey;)Z", at = @At("HEAD"), argsOnly = true)
    private ResourceKey<T> directorsystem$containsKey(ResourceKey<T> k) {
        return directorsystem$ours() ? directorsystem$mapKey(k) : k;
    }

    private static <V> ResourceKey<V> directorsystem$mapKey(ResourceKey<V> k) {
        if (k != null && OLD.equals(k.location().getNamespace())) {
            return ResourceKey.create(ResourceKey.<V>createRegistryKey(k.registry()), new ResourceLocation(NEW, k.location().getPath()));
        }
        return k;
    }
}

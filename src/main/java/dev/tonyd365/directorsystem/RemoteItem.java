package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Pairs cameras with a desk over the air: use it on a director desk to tune it, then on cameras to add them to the
 * desk's next free input (use on a paired camera again to release it).
 */
public class RemoteItem extends Item {
    public RemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        BlockPos pos = ctx.getClickedPos();
        var state = level.getBlockState(pos);
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (state.getBlock() instanceof DeskBlock) {
            if (!level.isClientSide) {
                stack.getOrCreateTag().putLong("desk", pos.asLong());
                player.displayClientMessage(Component.translatable("message.directorsystem.remote.tuned"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getBlock() instanceof CameraBlock) {
            if (!level.isClientSide) {
                var tag = stack.getTag();
                if (tag == null || !tag.contains("desk") || !(level.getBlockEntity(BlockPos.of(tag.getLong("desk"))) instanceof DeskBlockEntity desk)) {
                    player.displayClientMessage(Component.translatable("message.directorsystem.remote.nodesk"), true);
                } else {
                    int slot = desk.togglePair(pos);
                    player.displayClientMessage(slot >= 0 ? Component.translatable("message.directorsystem.remote.paired", slot + 1)
                            : slot == -1 ? Component.translatable("message.directorsystem.remote.released")
                            : Component.translatable("message.directorsystem.remote.full"), true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }
}

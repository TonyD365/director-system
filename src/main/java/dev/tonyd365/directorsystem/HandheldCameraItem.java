package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A handheld camera: the player is the camera operator. Right-click a director desk with it to take the next free input
 * (again to release). While it is in a hand the camera rests on that side's shoulder, the desk gets the picture from the
 * player's eyes, and the tally shows on the shoulder lamps and in a viewfinder frame. Put it away and the input has no signal.
 */
public class HandheldCameraItem extends Item {
    public HandheldCameraItem(Properties properties) {
        super(properties);
    }

    /** Whether this stack is the handheld camera paired with input {@code slot} of the desk at {@code desk}. */
    public static boolean pairedWith(ItemStack stack, BlockPos desk, int slot) {
        var tag = stack.getTag();
        return stack.getItem() instanceof HandheldCameraItem && tag != null && tag.contains("desk") && tag.getLong("desk") == desk.asLong() && tag.getInt("slot") == slot;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        BlockPos main = state.getBlock() instanceof ConsolePartBlock pb && pb.panel() == Panel.DESK ? pb.mainPos(pos, state)
                : state.getBlock() instanceof ConsoleBlock cb && cb.panel == Panel.DESK ? pos : null;
        if (player == null || main == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && level.getBlockEntity(main) instanceof DeskBlockEntity desk) {
            ItemStack stack = ctx.getItemInHand();
            int slot = desk.toggleHandheld(player, stack);
            if (slot >= 0) {
                stack.getOrCreateTag().putLong("desk", main.asLong());
                stack.getOrCreateTag().putInt("slot", slot);
                player.displayClientMessage(Component.translatable("message.minecraft_live_director_system.handheld.paired", slot + 1), true);
            } else if (slot == -1) {
                stack.removeTagKey("desk");
                stack.removeTagKey("slot");
                player.displayClientMessage(Component.translatable("message.minecraft_live_director_system.handheld.released"), true);
            } else {
                player.displayClientMessage(Component.translatable("message.minecraft_live_director_system.remote.full"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

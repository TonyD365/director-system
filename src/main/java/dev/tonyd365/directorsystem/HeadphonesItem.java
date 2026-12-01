package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Director headphones: right-click a director desk to bind them to it. Worn on the head they play you the program sound
 * of that desk, wherever you are in the dimension. Right-click in the air (not on the desk) to switch to the preview
 * (PVW) monitor and back.
 */
public class HeadphonesItem extends Item implements Equipable {
    public HeadphonesItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    public static BlockPos desk(ItemStack stack) {
        var tag = stack.getTag();
        return stack.getItem() instanceof HeadphonesItem && tag != null && tag.contains("desk") ? BlockPos.of(tag.getLong("desk")) : null;
    }

    public static boolean monitorsPreview(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().getBoolean("pvw");
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        var state = level.getBlockState(ctx.getClickedPos());
        BlockPos main = state.getBlock() instanceof ConsolePartBlock pb && pb.panel() == Panel.DESK ? pb.mainPos(ctx.getClickedPos(), state)
                : state.getBlock() instanceof ConsoleBlock cb && cb.panel == Panel.DESK ? ctx.getClickedPos() : null;
        if (main == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && ctx.getPlayer() != null) {
            ctx.getItemInHand().getOrCreateTag().putLong("desk", main.asLong());
            ctx.getPlayer().displayClientMessage(Component.translatable("message.minecraft_live_director_system.headphones.bound"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() || desk(stack) == null) {
            return Equipable.super.swapWithEquipmentSlot(this, level, player, hand);
        }
        if (!level.isClientSide) {
            boolean pvw = !monitorsPreview(stack);
            stack.getOrCreateTag().putBoolean("pvw", pvw);
            player.displayClientMessage(Component.translatable(pvw ? "message.minecraft_live_director_system.headphones.pvw" : "message.minecraft_live_director_system.headphones.pgm"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}

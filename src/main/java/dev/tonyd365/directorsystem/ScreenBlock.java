package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** An audience screen: a flat panel that shows the program output of the desk it is linked to. Neighbours facing the same way join into one big picture. */
public class ScreenBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** true: shows all cameras; false: shows what the desk sends to the audience screens. */
    public final boolean multiview;

    public ScreenBlock(Properties properties, boolean multiview) {
        super(properties);
        this.multiview = multiview;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case NORTH -> Block.box(0, 0, 13, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 3, 16, 16);
            case WEST -> Block.box(13, 0, 0, 16, 16, 16);
            default -> Block.box(0, 0, 0, 16, 16, 3);
        };
    }

    @Override
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                    net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof RemoteItem || !(level.getBlockEntity(pos) instanceof ScreenBlockEntity se)) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (!level.isClientSide && multiview && se.desk != null && level.getBlockEntity(se.desk) instanceof DeskBlockEntity d) {
            // a multiview screen has no sound: a right-click turns its page (cameras 1-16 / 17-32), for every multiview screen of the desk
            d.toggleMvPage();
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.minecraft_live_director_system.multiview.page", d.mvPage * DeskBlockEntity.KEYS + 1, d.mvPage * DeskBlockEntity.KEYS + DeskBlockEntity.KEYS), true);
        } else if (!level.isClientSide) {
            se.muted = !se.muted;
            se.setChanged();
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(se.muted ? "message.minecraft_live_director_system.screen.muted" : "message.minecraft_live_director_system.screen.sound"), true);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ScreenBlockEntity(pos, state);
    }
}

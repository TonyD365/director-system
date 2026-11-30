package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The director desk: a console 3 blocks wide and 2 deep. This is its main block (back row, middle) and holds the state;
 * the other five are {@link DeskPartBlock}s. The front faces the operator. Controls are right-clicked on the top.
 */
public class DeskBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 10, 16), Block.box(0, 10, 1, 16, 30, 3));

    public DeskBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    /** Position of part 0..5 of a console with main block {@code main} (part 1 is the main block itself). */
    public static BlockPos partPos(BlockPos main, Direction facing, int part) {
        return main.relative(facing.getCounterClockWise(), part % 3 - 1).relative(facing, part / 3);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction f = ctx.getHorizontalDirection().getOpposite();
        for (int part = 0; part < 6; part++) {
            if (part != 1 && !ctx.getLevel().getBlockState(partPos(ctx.getClickedPos(), f, part)).canBeReplaced()) {
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, f);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        Direction f = state.getValue(FACING);
        for (int part = 0; part < 6; part++) {
            if (part != 1) {
                level.setBlock(partPos(pos, f, part), DirectorSystem.DESK_PART.defaultBlockState().setValue(DeskPartBlock.FACING, f).setValue(DeskPartBlock.PART, part), 3);
            }
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeskBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, DirectorSystem.DESK_BE, DeskBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return useDesk(level, pos, state, player, hand, hit);
    }

    /** A right-click anywhere on the console: finds the control under the crosshair on the panel and presses it. */
    static InteractionResult useDesk(Level level, BlockPos main, BlockState state, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof RemoteItem || hit.getDirection() != Direction.UP) {
            return InteractionResult.PASS;
        }
        Panel.Pt p = Panel.local(main, state.getValue(FACING), hit.getLocation());
        Panel.Control c = Panel.at(p.u(), p.v());
        if (c == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            if (c.kind().equals("text")) {
                DirectorSystem.openText.accept(main, Integer.parseInt(c.id().substring(c.id().lastIndexOf('.') + 1)));
            }
        } else if (level.getBlockEntity(main) instanceof DeskBlockEntity desk) {
            DeskControls.press(desk, c, p);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction f = state.getValue(FACING);
            for (int part = 0; part < 6; part++) {
                BlockPos p = partPos(pos, f, part);
                if (part != 1 && level.getBlockState(p).getBlock() instanceof DeskPartBlock) {
                    level.removeBlock(p, false);
                }
            }
            if (level.getBlockEntity(pos) instanceof DeskBlockEntity desk) {
                desk.releaseAll();
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}

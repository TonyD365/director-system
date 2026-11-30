package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One of the other five blocks of the console (3 wide, 2 deep). Clicks go to the main block. PART = column + 3 * row (row 0 is the back, with the monitor). */
public class DeskPartBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 5);
    private static final VoxelShape FRONT = Block.box(0, 0, 0, 16, 10, 16);
    private static final VoxelShape BACK = Shapes.or(FRONT, Block.box(0, 10, 1, 16, 30, 3));

    public DeskPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(PART, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PART) / 3 == 0 ? BACK : FRONT;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public static BlockPos mainPos(BlockPos pos, BlockState state) {
        int part = state.getValue(PART);
        Direction f = state.getValue(FACING);
        return pos.relative(f.getClockWise(), part % 3 - 1).relative(f.getOpposite(), part / 3);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos main = mainPos(pos, state);
        BlockState ms = level.getBlockState(main);
        return ms.getBlock() instanceof DeskBlock ? DeskBlock.useDesk(level, main, ms, player, hand, hit) : InteractionResult.PASS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            BlockPos main = mainPos(pos, state);
            if (level.getBlockState(main).getBlock() instanceof DeskBlock) {
                level.destroyBlock(main, true);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}

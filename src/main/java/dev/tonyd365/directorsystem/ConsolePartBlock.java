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

/** One of the other blocks of a console. PART = column + cols * row (row 0 is the back). Clicks go to the main block. */
public class ConsolePartBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 14);
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 10, 16), TALL = Shapes.or(DECK, Block.box(0, 10, 0.5, 16, 24, 3)), COLLISION = Shapes.or(DECK, Block.box(0, 10, 0.5, 16, 32, 3));
    private final Panel panel;
    /** True while an old desk is being narrowed: removing its outer parts must not take the desk with them. */
    static boolean narrowing;

    public ConsolePartBlock(Properties properties, Panel panel) {
        super(properties);
        this.panel = panel;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(PART, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panel.tall && state.getValue(PART) / panel.cols == 0 ? TALL : DECK;
    }

    /** The monitor is solid only up to two blocks (taller collision shapes misbehave); you can still click it. */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return COLLISION;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public BlockPos mainPos(BlockPos pos, BlockState state) {
        return panel.mainPos(pos, state.getValue(FACING), state.getValue(PART));
    }

    public Panel panel() {
        return panel;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos main = mainPos(pos, state);
        BlockState ms = level.getBlockState(main);
        return ms.getBlock() instanceof ConsoleBlock ? ConsoleBlock.useConsole(level, main, ms, player, hand, hit) : InteractionResult.PASS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!narrowing && !state.is(newState.getBlock()) && !level.isClientSide) {
            BlockPos main = mainPos(pos, state);
            if (level.getBlockState(main).getBlock() instanceof ConsoleBlock) {
                level.destroyBlock(main, true);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}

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

import java.util.function.BiFunction;

/**
 * The main block of a multi-block console (the director desk, the camera control unit): back row, at column mainCol.
 * It holds the state; the other blocks are {@link ConsolePartBlock}s. The front faces the operator.
 */
public class ConsoleBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 10, 16), TALL = Shapes.or(DECK, Block.box(0, 10, 0.5, 16, 24, 3)), COLLISION = Shapes.or(DECK, Block.box(0, 10, 0.5, 16, 32, 3));

    public final Panel panel;
    private final BiFunction<BlockPos, BlockState, BlockEntity> factory;

    public ConsoleBlock(Properties properties, Panel panel, BiFunction<BlockPos, BlockState, BlockEntity> factory) {
        super(properties);
        this.panel = panel;
        this.factory = factory;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction f = ctx.getHorizontalDirection().getOpposite();
        for (int part = 0; part < panel.parts(); part++) {
            BlockPos p = panel.partPos(ctx.getClickedPos(), f, part);
            if (part != panel.mainCol && !ctx.getLevel().getBlockState(p).canBeReplaced()) {
                return null;
            }
            // the other parts are placed without the usual check for entities: never put a console on top of someone
            if (!ctx.getLevel().isUnobstructed(DirectorSystem.DESK_PART.defaultBlockState(), p, CollisionContext.empty())) {
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, f);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        Direction f = state.getValue(FACING);
        Block partBlock = panel == Panel.DESK ? DirectorSystem.DESK_PART : DirectorSystem.CCU_PART;
        for (int part = 0; part < panel.parts(); part++) {
            if (part != panel.mainCol) {
                level.setBlock(panel.partPos(pos, f, part), partBlock.defaultBlockState().setValue(ConsolePartBlock.FACING, f).setValue(ConsolePartBlock.PART, part), 3);
            }
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return panel.tall ? TALL : DECK;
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

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return factory.apply(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || panel != Panel.DESK ? null : createTickerHelper(type, DirectorSystem.DESK_BE, DeskBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return useConsole(level, pos, state, player, hand, hit);
    }

    /** A right-click anywhere on the console: finds the control under the crosshair on the panel and presses it. */
    static InteractionResult useConsole(Level level, BlockPos main, BlockState state, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof RemoteItem || hit.getDirection() != Direction.UP || !(state.getBlock() instanceof ConsoleBlock cb)) {
            return InteractionResult.PASS;
        }
        Panel.Pt p = cb.panel.local(main, state.getValue(FACING), hit.getLocation());
        Panel.Control c = cb.panel.at(p.u(), p.v(), level.getBlockEntity(main) instanceof ConsoleEntity page ? page.panelPage() : 0);
        if (c == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            if (c.kind().equals("text")) {
                DirectorSystem.openText.accept(main, Integer.parseInt(c.id().substring(c.id().lastIndexOf('.') + 1)));
            }
        } else if (level.getBlockEntity(main) instanceof ConsoleEntity ce) {
            DirectorSystem.LOGGER.debug("console press {} by {} at {} onGround {}", c.id(), player.getName().getString(), player.position(), player.onGround());
            ce.press(c, p, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction f = state.getValue(FACING);
            for (int part = 0; part < panel.parts(); part++) {
                BlockPos p = panel.partPos(pos, f, part);
                if (part != panel.mainCol && level.getBlockState(p).getBlock() instanceof ConsolePartBlock) {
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

package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A wireless camera on a tripod. Its transmitter carries the tally light. */
public class CameraBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Tally> TALLY = EnumProperty.create("tally", Tally.class);
    private static final VoxelShape TRIPOD = Block.box(3, 0, 3, 13, 16, 13), RAIL = Block.box(0, 0, 4, 16, 6, 12), JIB = Block.box(2, 0, 2, 14, 14, 14), CRANE = Block.box(2, 0, 2, 14, 16, 14);
    public final CameraKind kind;

    public CameraBlock(Properties properties, CameraKind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(TALLY, Tally.OFF));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TALLY);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return kind == CameraKind.SLIDER ? RAIL : kind == CameraKind.JIB ? JIB : kind == CameraKind.CRANE ? CRANE : TRIPOD;
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide || kind != CameraKind.CRANE) {
            return null;
        }
        return createTickerHelper(type, DirectorSystem.CAMERA_BE, (lvl, pos, st, be) -> be.serverTick());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof RemoteItem) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof CameraBlockEntity cam) {
            String key = cam.desk == null ? "message.minecraft_live_director_system.camera.unpaired" : "message.minecraft_live_director_system.camera.paired";
            player.displayClientMessage(Component.translatable(key, cam.slot + 1, Component.translatable("tally.minecraft_live_director_system." + state.getValue(TALLY).getSerializedName())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof CameraBlockEntity cam && cam.desk != null
                && level.getBlockEntity(cam.desk) instanceof DeskBlockEntity desk) {
            desk.unpair(pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}

package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** An external microphone placed in the world. Bound to a camera with a Pairing Remote, its sound goes with that camera's picture. */
public class MicrophoneBlock extends BaseEntityBlock {
    /** How far it hears, in blocks: a shotgun mic reaches far, a boom mic less, a lavalier only close. */
    public enum Kind {
        SHOTGUN(24), BOOM(16), LAVALIER(6);

        public final double range;

        Kind(double range) {
            this.range = range;
        }
    }

    public final Kind kind;
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 16, 12);

    public MicrophoneBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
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
        return new MicrophoneBlockEntity(pos, state);
    }
}

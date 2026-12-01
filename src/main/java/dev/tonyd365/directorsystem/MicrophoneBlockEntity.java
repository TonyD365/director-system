package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Which camera an external microphone belongs to. */
public class MicrophoneBlockEntity extends BlockEntity {
    public BlockPos camera;

    public MicrophoneBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.MIC_BE, pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        if (camera != null) {
            tag.putLong("camera", camera.asLong());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        camera = tag.contains("camera") ? BlockPos.of(tag.getLong("camera")) : null;
    }

}

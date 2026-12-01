package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Remembers which desk (and which of its eight inputs) this camera's transmitter is paired to. */
public class CameraBlockEntity extends BlockEntity {
    public BlockPos desk;
    public int slot;

    public CameraBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.CAMERA_BE, pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        if (desk != null) {
            tag.putLong("desk", desk.asLong());
            tag.putInt("slot", slot);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        desk = tag.contains("desk") ? BlockPos.of(tag.getLong("desk")) : null;
        slot = tag.getInt("slot");
    }

    /** Tells the clients which desk and input this camera is on (they need it to draw the camera at its rig position). */
    public void sync() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

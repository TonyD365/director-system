package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Which desk an audience screen shows. */
public class ScreenBlockEntity extends BlockEntity {
    public BlockPos desk;
    /** A muted screen does not play the program sound. */
    public boolean muted;

    public ScreenBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.SCREEN_BE, pos, state);
    }

    public void link(BlockPos desk) {
        this.desk = desk;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        if (desk != null) {
            tag.putLong("desk", desk.asLong());
        }
        tag.putBoolean("muted", muted);
    }

    @Override
    public void load(CompoundTag tag) {
        desk = tag.contains("desk") ? BlockPos.of(tag.getLong("desk")) : null;
        muted = tag.getBoolean("muted");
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

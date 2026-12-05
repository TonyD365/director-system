package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A camera control unit: a console for steering the cameras of one director desk (pan and tilt with a joystick, zoom,
 * track or boom position, preset memories). It keeps nothing but the link to its desk, which stores the camera positions.
 */
public class CcuBlockEntity extends BlockEntity implements ConsoleEntity {
    public BlockPos desk;
    /** The joystick's deflection (-1..1 each way) and the game tick it was last held: it springs back to the centre the tick after the button is let go. */
    public float stickX, stickY;
    public long stickTime = -100;

    public CcuBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.CCU_BE, pos, state);
    }

    public void link(BlockPos desk) {
        this.desk = desk;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** The linked desk (works on both sides). */
    public DeskBlockEntity desk() {
        return desk != null && level != null && level.getBlockEntity(desk) instanceof DeskBlockEntity d ? d : null;
    }

    @Override
    public Panel panel() {
        return Panel.CCU;
    }

    @Override
    public void press(Panel.Control c, Panel.Pt p) {
        CcuControls.press(this, c, p);
    }

    @Override
    public void press(Panel.Control c, Panel.Pt p, net.minecraft.world.entity.player.Player player) {
        if (c.id().equals("control")) {
            if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
                CamControl.toggle(sp, this);
            }
        } else {
            press(c, p);
        }
    }

    @Override
    public void hold(Panel.Control c, Panel.Pt p) {
        CcuControls.hold(this, c, p);
    }

    @Override
    public boolean scroll(Panel.Control c, int dir) {
        return CcuControls.scroll(this, c, dir);
    }

    @Override
    public boolean holdable(Panel.Control c) {
        return c.id().equals("stick") || c.id().equals("zoom") || c.id().equals("track") || c.id().equals("mic.level");
    }

    @Override
    public boolean scrollable(Panel.Control c) {
        return holdable(c);
    }

    @Override
    public String readout(Panel.Control c) {
        return CcuControls.readout(this, c);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        if (desk != null) {
            tag.putLong("desk", desk.asLong());
        }
        tag.putFloat("stickX", stickX);
        tag.putFloat("stickY", stickY);
        tag.putLong("stickTime", stickTime);
    }

    @Override
    public void load(CompoundTag tag) {
        desk = tag.contains("desk") ? BlockPos.of(tag.getLong("desk")) : null;
        stickX = tag.getFloat("stickX");
        stickY = tag.getFloat("stickY");
        stickTime = tag.contains("stickTime") ? tag.getLong("stickTime") : -100;
    }

    /** The deflection to draw now: the held position, or the centre once it was let go. */
    public float[] stick(long gameTime) {
        return gameTime - stickTime <= 1 ? new float[] {stickX, stickY} : new float[] {0, 0};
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

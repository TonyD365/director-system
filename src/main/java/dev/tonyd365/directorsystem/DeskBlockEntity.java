package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The switcher's state: which camera sits on each of the sixteen inputs, the program (PGM) and preview (PVW) bus, and
 * a running mix. It sets every paired camera's tally light, so the lights always show what the desk is doing.
 */
public class DeskBlockEntity extends BlockEntity {
    public static final int SLOTS = 16;
    /** How far (in blocks) a transmitter reaches the desk. */
    public static final int RANGE = 64;
    /** Length of an AUTO mix in ticks. */
    public static final int MIX_TICKS = 20;
    public static final byte NONE = 0, OK = 1, LOST = 2;

    private final BlockPos[] cams = new BlockPos[SLOTS];
    /** Per input: NONE (nothing paired), OK, or LOST (paired but out of range or unloaded). */
    public final byte[] status = new byte[SLOTS];
    /** The slot on program and on preview, or -1 for black / nothing. */
    public int pgm = -1, pvw = -1;
    public int mix;
    /** T-bar position 0..1 (a manual mix); at 1 the pictures trade places. */
    public float tbar;
    /** Camera control: the camera being steered and, per camera, pan and tilt in degrees from where it faces, and zoom 0..1. */
    public int ctrlSel;
    public final float[] pan = new float[SLOTS], tilt = new float[SLOTS], zoom = new float[SLOTS];
    /** On-air graphics: on/off, colour (index into Gfx.PALETTE) and the texts. */
    public final boolean[] gfxOn = new boolean[4];
    public final int[] gfxColor = {0, 1, 2, 3};
    public final String[] text = {"Alex Chen", "Reporter, Stage 1", "LIVE", "Tonight on the Minecraft stage", "Welcome to the show  ***  Live from the theatre  ***  Stay tuned"};
    private int age;

    public DeskBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.DESK_BE, pos, state);
    }

    public Tally tallyOf(int slot) {
        return Tally.of(status[slot] == OK, slot, pgm, pvw, mix > 0 || tbar > 0);
    }

    /** How far the preview picture is mixed onto program (0 none, 1 all). */
    public float blend() {
        return mix > 0 ? 1F - (float) mix / MIX_TICKS : tbar;
    }

    public void setTbar(float v) {
        mix = 0;
        if (v >= 0.999F) {
            int p = pgm;
            pgm = pvw;
            pvw = p;
            tbar = 0;
        } else {
            tbar = v;
        }
        changed();
    }

    public void selectCamera(int step) {
        ctrlSel = Math.floorMod(ctrlSel + step, SLOTS);
        changed();
    }

    public void ptz(float panDelta, float tiltDelta, float zoomTo) {
        pan[ctrlSel] = Math.max(-90, Math.min(90, pan[ctrlSel] + panDelta));
        tilt[ctrlSel] = Math.max(-45, Math.min(45, tilt[ctrlSel] + tiltDelta));
        zoom[ctrlSel] = zoomTo;
        changed();
    }

    public void ptzNudge(float panDelta, float tiltDelta) {
        ptz(panDelta, tiltDelta, zoom[ctrlSel]);
    }

    public void ptzZoomBy(float delta) {
        ptz(0, 0, Math.max(0, Math.min(1, zoom[ctrlSel] + delta)));
    }

    public void ptzHome() {
        pan[ctrlSel] = tilt[ctrlSel] = zoom[ctrlSel] = 0;
        changed();
    }

    public BlockPos camPos(int slot) {
        return slot >= 0 && slot < SLOTS ? cams[slot] : null;
    }

    // ---- operations (server side) ----

    public void toggleGfx(int id) {
        if (id >= 0 && id < 4) {
            gfxOn[id] = !gfxOn[id];
            changed();
        }
    }

    public void cycleColor(int id) {
        if (id >= 0 && id < 4) {
            gfxColor[id] = (gfxColor[id] + 1) % Gfx.PALETTE.length;
            changed();
        }
    }

    public void setText(int id, String value) {
        if (id >= 0 && id < Gfx.TEXTS) {
            text[id] = value.length() > 120 ? value.substring(0, 120) : value;
            changed();
        }
    }

    public void setPgm(int slot) {
        if (slot < -1 || slot >= SLOTS || (slot >= 0 && status[slot] != OK)) {
            return;
        }
        mix = 0;
        tbar = 0;
        pgm = slot;
        changed();
    }

    public void setPvw(int slot) {
        if (slot < -1 || slot >= SLOTS || (slot >= 0 && status[slot] != OK)) {
            return;
        }
        pvw = slot;
        changed();
    }

    /** CUT: preview and program trade places at once. */
    public void cut() {
        mix = 0;
        tbar = 0;
        int p = pgm;
        pgm = pvw;
        pvw = p;
        changed();
    }

    /** AUTO: the preview picture is mixed onto program over one second, then they trade places. */
    public void auto() {
        if (pvw >= 0 && mix == 0) {
            tbar = 0;
            mix = MIX_TICKS;
            changed();
        }
    }

    /** FTB: fade to black; nothing is on program. */
    public void fadeToBlack() {
        mix = 0;
        tbar = 0;
        pgm = -1;
        changed();
    }

    /** Pairs the camera at this position with the next free input, or releases it if it is already paired. Returns the slot, -1 released, -2 full. */
    public int togglePair(BlockPos camPos) {
        for (int i = 0; i < SLOTS; i++) {
            if (camPos.equals(cams[i])) {
                unpair(camPos);
                return -1;
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            if (cams[i] == null) {
                if (level.getBlockEntity(camPos) instanceof CameraBlockEntity cam) {
                    if (cam.desk != null && !cam.desk.equals(worldPosition) && level.getBlockEntity(cam.desk) instanceof DeskBlockEntity other) {
                        other.unpair(camPos);
                    }
                    cam.desk = worldPosition;
                    cam.slot = i;
                    cam.setChanged();
                }
                cams[i] = camPos.immutable();
                changed();
                return i;
            }
        }
        return -2;
    }

    public void unpair(BlockPos camPos) {
        for (int i = 0; i < SLOTS; i++) {
            if (camPos.equals(cams[i])) {
                cams[i] = null;
                if (pgm == i) {
                    pgm = -1;
                }
                if (pvw == i) {
                    pvw = -1;
                }
                setTally(camPos, Tally.OFF);
                if (level.getBlockEntity(camPos) instanceof CameraBlockEntity cam) {
                    cam.desk = null;
                    cam.setChanged();
                }
            }
        }
        changed();
    }

    public void releaseAll() {
        for (BlockPos p : cams.clone()) {
            if (p != null) {
                unpair(p);
            }
        }
    }

    // ---- updating ----

    private void changed() {
        refreshStatus();
        applyTally();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    /** Works out which paired cameras can reach the desk. */
    private void refreshStatus() {
        for (int i = 0; i < SLOTS; i++) {
            BlockPos p = cams[i];
            if (p == null) {
                status[i] = NONE;
            } else if (!level.isLoaded(p)) {
                status[i] = LOST;
            } else if (!(level.getBlockEntity(p) instanceof CameraBlockEntity)) {
                cams[i] = null;
                status[i] = NONE;
            } else {
                status[i] = p.distSqr(worldPosition) <= (double) RANGE * RANGE ? OK : LOST;
            }
        }
    }

    private void applyTally() {
        for (int i = 0; i < SLOTS; i++) {
            if (cams[i] != null && level.isLoaded(cams[i])) {
                setTally(cams[i], tallyOf(i));
            }
        }
    }

    private void setTally(BlockPos p, Tally t) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof CameraBlock && s.getValue(CameraBlock.TALLY) != t) {
            level.setBlock(p, s.setValue(CameraBlock.TALLY, t), 3);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DeskBlockEntity be) {
        if (be.mix > 0 && --be.mix == 0) {
            int p = be.pgm;
            be.pgm = be.pvw;
            be.pvw = p;
            be.changed();
        } else if (++be.age % 20 == 0) {
            byte[] before = be.status.clone();
            be.refreshStatus();
            be.applyTally();
            if (!java.util.Arrays.equals(before, be.status)) {
                be.changed();
            }
        }
    }

    // ---- saving and syncing ----

    @Override
    protected void saveAdditional(CompoundTag tag) {
        long[] packed = new long[SLOTS];
        for (int i = 0; i < SLOTS; i++) {
            packed[i] = cams[i] == null ? Long.MIN_VALUE : cams[i].asLong();
        }
        tag.putLongArray("cams", packed);
        tag.putInt("pgm", pgm);
        tag.putInt("pvw", pvw);
        tag.putInt("mix", mix);
        tag.putFloat("tbar", tbar);
        tag.putInt("ctrlSel", ctrlSel);
        for (int i = 0; i < SLOTS; i++) {
            tag.putFloat("pan" + i, pan[i]);
            tag.putFloat("tilt" + i, tilt[i]);
            tag.putFloat("zoom" + i, zoom[i]);
        }
        tag.putByteArray("status", status);
        for (int i = 0; i < 4; i++) {
            tag.putBoolean("gfxOn" + i, gfxOn[i]);
            tag.putInt("gfxColor" + i, gfxColor[i]);
        }
        for (int i = 0; i < Gfx.TEXTS; i++) {
            tag.putString("text" + i, text[i]);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        long[] packed = tag.getLongArray("cams");
        for (int i = 0; i < SLOTS; i++) {
            cams[i] = i < packed.length && packed[i] != Long.MIN_VALUE ? BlockPos.of(packed[i]) : null;
        }
        pgm = tag.getInt("pgm");
        pvw = tag.getInt("pvw");
        mix = tag.getInt("mix");
        tbar = tag.getFloat("tbar");
        ctrlSel = Math.floorMod(tag.getInt("ctrlSel"), SLOTS);
        for (int i = 0; i < SLOTS; i++) {
            pan[i] = tag.getFloat("pan" + i);
            tilt[i] = tag.getFloat("tilt" + i);
            zoom[i] = tag.getFloat("zoom" + i);
        }
        byte[] s = tag.getByteArray("status");
        System.arraycopy(s, 0, status, 0, Math.min(s.length, SLOTS));
        for (int i = 0; i < 4; i++) {
            gfxOn[i] = tag.getBoolean("gfxOn" + i);
            if (tag.contains("gfxColor" + i)) {
                gfxColor[i] = tag.getInt("gfxColor" + i);
            }
        }
        for (int i = 0; i < Gfx.TEXTS; i++) {
            if (tag.contains("text" + i)) {
                text[i] = tag.getString("text" + i);
            }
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

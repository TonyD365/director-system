package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * The state of a director desk: which camera sits on each of the sixteen inputs, the program (PGM) and preview (PVW)
 * bus, a running mix and the T-bar, the on-air graphics, and the pan / tilt / zoom / track of every camera with its
 * presets (the desk stores them; a camera control unit steers them). It sets every paired camera's tally light.
 */
public class DeskBlockEntity extends BlockEntity implements ConsoleEntity {
    public static final int SLOTS = 32, PRESETS = 8;
    /** Keys per page on the desk and the control unit: SHIFT swaps between inputs 1-16 and 17-32. */
    public static final int KEYS = 16;
    /** How far (in blocks) a transmitter reaches the desk: the server's {@code cameraRange}. */
    public static int range() {
        return DirectorConfig.get().cameraRange;
    }
    public static final int[] MIX_LENGTHS = {10, 20, 40, 60};
    public static final byte NONE = 0, OK = 1, LOST = 2;
    /** Preset move speed per tick: degrees for pan and tilt, fraction for zoom and track; slow, medium, fast. */
    private static final float[] DEG = {0.4F, 1.2F, 3F}, FRAC = {0.004F, 0.012F, 0.03F};

    private final BlockPos[] cams = new BlockPos[SLOTS];
    /** Inputs taken by a player with a handheld camera (the player is the camera). */
    public final java.util.UUID[] men = new java.util.UUID[SLOTS];
    /** Per input: NONE (nothing paired), OK, or LOST (paired but out of range or unloaded). */
    public final byte[] status = new byte[SLOTS];
    public int pgm = -1, pvw = -1;
    public int mix, mixLen = 20;
    /** T-bar position 0..1 (a manual mix); at 1 the pictures trade places. */
    public float tbar;
    /** Game time AUTO started: the clients draw the mix from it, between the ticks. */
    public long mixStart;
    /** Who is dragging the T-bar now (server): only their positions count until they let go. */
    private java.util.UUID dragger;
    private int atEnd;
    private boolean dragDone;
    private long dragAt;
    private int notches;
    private long notchAt;
    public final boolean[] gfxOn = new boolean[4];
    public final int[] gfxColor = {0, 1, 2, 3};
    public final String[] text = {"Alex Chen", "Reporter, Stage 1", "LIVE", "Tonight on the Minecraft stage", "Welcome to the show  ***  Live from the theatre  ***  Stay tuned"};
    /** What the audience screens show: 0 program, 1 preview camera, 2 all cameras. */
    public int screenSrc;
    /** How loud the audience screens play the program sound (0..1). */
    public float speakerLevel = 0.8F;
    // camera rigs: pan and tilt in degrees from where the camera faces, zoom and track 0..1, and where they are heading
    public final float[] pan = new float[SLOTS], tilt = new float[SLOTS], zoom = new float[SLOTS], track = new float[SLOTS];
    public final float[] tPan = new float[SLOTS], tTilt = new float[SLOTS], tZoom = new float[SLOTS], tTrack = new float[SLOTS];
    public final float[][][] presets = new float[SLOTS][PRESETS][4];
    public final boolean[][] hasPreset = new boolean[SLOTS][PRESETS];
    /** The graphics cue list, like a theatre cue list: per cue the lower-third name and second line, the title card and the ticker text. */
    public static final int CUES = 8;
    public final String[][] cues = new String[CUES][4];
    public int cueSel, cueOn = -1;
    /** Game time the program went on air (-1 while off air), for the on-air clock. */
    public long airSince = -1;
    /** Audio per input: the built-in microphone on or off, the bound external microphones on or off, and the level 0..1. */
    public final boolean[] micOn = new boolean[SLOTS], extOn = new boolean[SLOTS];
    public final float[] micLevel = new float[SLOTS];
    public int ctrlSel, speed = 1;
    /** Which page of inputs the desk keys, the control unit's keys and the multiview screens show: 0 = 1-16, 1 = 17-32. */
    public int page, ctrlPage, mvPage;
    /** Which module shows next to the T-bar: 0 the on-air graphics, 1 the cue list. */
    public int gfxPage;
    /** The shape of the desk its blocks are in: 1 the old 7 x 2 desk (0.1.0-beta.1 and beta.2), 2 the 5 x 2 desk. */
    public int layout = 2;
    public boolean storeArmed;
    private int age;

    public DeskBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.DESK_BE, pos, state);
        Arrays.fill(track, 0.5F);
        Arrays.fill(tTrack, 0.5F);
        Arrays.fill(micOn, true);
        Arrays.fill(extOn, true);
        Arrays.fill(micLevel, 0.8F);
        String[][] demo = {{"Alex Chen", "Reporter, Stage 1", "Tonight", "Welcome to the show"}, {"Sam Rivera", "Director of Lighting", "Behind the scenes", "Lights by the lighting crew"},
                {"Jo Park", "Sound Designer", "The sound of the stage", "Sound by the audio team"}};
        for (int i = 0; i < CUES; i++) {
            cues[i] = i < demo.length ? demo[i].clone() : new String[] {"", "", "", ""};
        }
    }

    @Override
    public Panel panel() {
        return Panel.DESK;
    }

    @Override
    public int panelPage() {
        return gfxPage;
    }

    public void toggleGfxPage() {
        gfxPage ^= 1;
        changed();
    }

    @Override
    public void press(Panel.Control c, Panel.Pt p) {
        DeskControls.press(this, c, p);
    }

    @Override
    public void hold(Panel.Control c, Panel.Pt p) {
        DeskControls.hold(this, c, p);
    }

    @Override
    public boolean scroll(Panel.Control c, int dir) {
        return DeskControls.scroll(this, c, dir);
    }

    @Override
    public boolean holdable(Panel.Control c) {
        return false;   // the T-bar is dragged (see drag), nothing else on the desk is held
    }

    @Override
    public boolean scrollable(Panel.Control c) {
        return c.id().equals("tbar");
    }

    @Override
    public String readout(Panel.Control c) {
        return DeskControls.readout(this, c);
    }

    public Tally tallyOf(int slot) {
        return Tally.of(status[slot] == OK, slot, pgm, pvw, mix > 0 || tbar > 0);
    }

    /** How far the preview picture is mixed onto program (0 none, 1 all). */
    public float blend() {
        return mix > 0 ? 1F - (float) mix / mixLen : tbar;
    }

    /** Whether the camera on this input is a crane: its arm is swung by a person, not by the desk. */
    public boolean isCrane(int slot) {
        BlockPos p = camPos(slot);
        return p != null && level != null && level.getBlockState(p).getBlock() instanceof CameraBlock cb && cb.kind == CameraKind.CRANE;
    }

    public BlockPos camPos(int slot) {
        return slot >= 0 && slot < SLOTS ? cams[slot] : null;
    }

    // ---- switcher operations (server side) ----

    /**
     * A drag of the T-bar: where the dragger's crosshair is now, once a tick while the right button is held. The end (full mix) swaps the
     * pictures only when it is held there for two ticks or the button is let go there, so a quick sweep cannot flicker; after the swap the
     * rest of this drag does nothing.
     */
    public void drag(java.util.UUID who, float v, boolean held) {
        long now = level.getGameTime();
        if (dragger == null || now - dragAt > 20) {
            dragger = who;
            dragDone = false;
            atEnd = 0;
        } else if (!dragger.equals(who)) {
            return;
        }
        dragAt = now;
        v = Math.max(0, Math.min(1, v));
        boolean end = v >= 0.999F;
        if (!dragDone) {
            atEnd = end ? atEnd + 1 : 0;
            if (end && (atEnd >= 2 || !held)) {
                dragDone = true;
                swapPictures();
            } else {
                moveBar(end ? 1F : v);
            }
        }
        if (!held) {
            dragger = null;
        }
    }

    private void swapPictures() {
        mix = 0;
        int p = pgm;
        pgm = pvw;
        pvw = p;
        tbar = 0;
        changed();
    }

    /** The bar moved: a small packet, and the whole desk only when a mix starts or ends (the tally lamps change). */
    private void moveBar(float v) {
        boolean was = tbar > 0 || mix > 0;
        mix = 0;
        tbar = v;
        if (was != v > 0) {
            changed();
        } else {
            setChanged();
            DeskNet.sendBar(this);
        }
    }

    /** One notch of the mouse wheel on the T-bar: 2 %, more when the notches come fast. */
    public void notch(int dir) {
        long now = System.currentTimeMillis();
        notches = now - notchAt < 150 ? notches + 1 : 0;
        notchAt = now;
        float v = tbar + dir * 0.02F * Math.min(5F, 1F + notches * 0.5F);
        if (v >= 0.999F) {
            swapPictures();
        } else {
            moveBar(Math.max(0, v));
        }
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

    /** The input a desk key stands for on the page showing now (the 17th key is black). */
    public int slotOfKey(int key) {
        return key >= KEYS ? -1 : page * KEYS + key;
    }

    public void togglePage() {
        page = (page + 1) % (SLOTS / KEYS);
        changed();
    }

    public void toggleCtrlPage() {
        ctrlPage = (ctrlPage + 1) % (SLOTS / KEYS);
        changed();
    }

    public void toggleMvPage() {
        mvPage = (mvPage + 1) % (SLOTS / KEYS);
        changed();
    }

    /** SHIFT lights when PGM or PVW (or the mix) is on the page that is not showing. */
    public boolean shiftLit() {
        return (pgm >= 0 && pgm / KEYS != page) || (pvw >= 0 && pvw / KEYS != page);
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

    public void cut() {
        mix = 0;
        tbar = 0;
        int p = pgm;
        pgm = pvw;
        pvw = p;
        changed();
    }

    public void auto() {
        if (pvw >= 0 && mix == 0) {
            tbar = 0;
            mix = mixLen;
            mixStart = level.getGameTime();
            changed();
        }
    }

    public void fadeToBlack() {
        mix = 0;
        tbar = 0;
        pgm = -1;
        changed();
    }

    public void setMixLength(int index) {
        mixLen = MIX_LENGTHS[Math.floorMod(index, MIX_LENGTHS.length)];
        changed();
    }

    public void setSpeakerLevel(float v) {
        speakerLevel = Math.max(0, Math.min(1, v));
        changed();
    }

    public void setScreenSource(int src) {
        screenSrc = src;
        changed();
    }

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

    // ---- audio (set on a camera control unit) ----

    public void setMic(int slot, Boolean builtIn, Boolean ext, float level) {
        if (builtIn != null) {
            micOn[slot] = builtIn;
        }
        if (ext != null) {
            extOn[slot] = ext;
        }
        if (!Float.isNaN(level)) {
            micLevel[slot] = Math.max(0, Math.min(1, level));
        }
        changed();
    }

    // ---- cue list ----

    public void selectCue(int i) {
        cueSel = Math.floorMod(i, CUES);
        changed();
    }

    /** Stores the current graphics texts in the selected cue. */
    public void storeCue() {
        cues[cueSel] = new String[] {text[0], text[1], text[3], text[4]};
        changed();
    }

    /** GO: the selected cue goes on air (lower third, and the ticker if it has text), and the list steps on. */
    public void goCue() {
        String[] c = cues[cueSel];
        text[0] = c[0];
        text[1] = c[1];
        text[3] = c[2];
        text[4] = c[3];
        gfxOn[Gfx.LOWER] = !c[0].isEmpty();
        gfxOn[Gfx.TITLE] = !c[2].isEmpty();
        gfxOn[Gfx.TICKER] = !c[3].isEmpty();
        cueOn = cueSel;
        cueSel = (cueSel + 1) % CUES;
        changed();
    }

    public void clearGraphics() {
        Arrays.fill(gfxOn, false);
        cueOn = -1;
        changed();
    }

    // ---- camera rigs (steered by a camera control unit) ----

    /** Sets a camera's rig at once (and where it is heading). NaN leaves a value as it is. */
    public void rig(int slot, float p, float t, float z, float tr) {
        if (slot < 0 || slot >= SLOTS) {
            return;
        }
        if (!Float.isNaN(p)) {
            pan[slot] = tPan[slot] = Math.max(-90, Math.min(90, p));
        }
        if (!Float.isNaN(t)) {
            tilt[slot] = tTilt[slot] = Math.max(-45, Math.min(45, t));
        }
        if (!Float.isNaN(z)) {
            zoom[slot] = tZoom[slot] = Math.max(0, Math.min(1, z));
        }
        if (!Float.isNaN(tr)) {
            track[slot] = tTrack[slot] = Math.max(0, Math.min(1, tr));
        }
        changed();
    }

    public void recall(int slot, int preset) {
        if (hasPreset[slot][preset]) {
            float[] v = presets[slot][preset];
            tPan[slot] = v[0];
            tTilt[slot] = v[1];
            tZoom[slot] = v[2];
            tTrack[slot] = v[3];
            changed();
        }
    }

    public void storePreset(int slot, int preset) {
        presets[slot][preset] = new float[] {pan[slot], tilt[slot], zoom[slot], track[slot]};
        hasPreset[slot][preset] = true;
        storeArmed = false;
        changed();
    }

    public void home(int slot) {
        tPan[slot] = tTilt[slot] = tZoom[slot] = 0;
        tTrack[slot] = 0.5F;
        changed();
    }

    private static float approach(float cur, float target, float step) {
        return Math.abs(target - cur) <= step ? target : cur + Math.signum(target - cur) * step;
    }

    /** The inputs whose rig moved in the last tick (only these are sent to the clients). */
    private int movedMask;

    private boolean moveRigs() {
        boolean moved = false;
        movedMask = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (pan[i] != tPan[i] || tilt[i] != tTilt[i] || zoom[i] != tZoom[i] || track[i] != tTrack[i]) {
                movedMask |= 1 << i;
                pan[i] = approach(pan[i], tPan[i], DEG[speed]);
                tilt[i] = approach(tilt[i], tTilt[i], DEG[speed]);
                zoom[i] = approach(zoom[i], tZoom[i], FRAC[speed]);
                track[i] = approach(track[i], tTrack[i], FRAC[speed]);
                moved = true;
            }
        }
        return moved;
    }

    // ---- pairing ----

    /** Pairs the camera at this position with the next free input, or releases it if it is already paired. Returns the slot, -1 released, -2 full. */
    public int togglePair(BlockPos camPos) {
        for (int i = 0; i < SLOTS; i++) {
            if (camPos.equals(cams[i])) {
                unpair(camPos);
                return -1;
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            if (cams[i] == null && men[i] == null) {
                if (level.getBlockEntity(camPos) instanceof CameraBlockEntity cam) {
                    if (cam.desk != null && !cam.desk.equals(worldPosition) && level.getBlockEntity(cam.desk) instanceof DeskBlockEntity other) {
                        other.unpair(camPos);
                    }
                    cam.desk = worldPosition;
                    cam.slot = i;
                    cam.sync();
                }
                cams[i] = camPos.immutable();
                changed();
                return i;
            }
        }
        return -2;
    }

    /** Gives the player a handheld camera input (or takes it away if they already have one). Returns the slot, -1 released, -2 full. */
    public int toggleHandheld(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.ItemStack stack) {
        for (int i = 0; i < SLOTS; i++) {
            if (player.getUUID().equals(men[i])) {
                men[i] = null;
                stack.removeTagKey("desk");
                stack.removeTagKey("slot");
                if (pgm == i) {
                    pgm = -1;
                }
                if (pvw == i) {
                    pvw = -1;
                }
                changed();
                return -1;
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            if (cams[i] == null && men[i] == null) {
                men[i] = player.getUUID();
                stack.getOrCreateTag().putLong("desk", worldPosition.asLong());
                stack.getOrCreateTag().putInt("slot", i);
                changed();
                return i;
            }
        }
        return -2;
    }

    private byte handheldStatus(int i) {
        var p = level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(men[i]);
        if (p == null || p.level() != level || p.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5) > (double) range() * range()) {
            return LOST;
        }
        return HandheldCameraItem.pairedWith(p.getMainHandItem(), worldPosition, i) || HandheldCameraItem.pairedWith(p.getOffhandItem(), worldPosition, i) ? OK : LOST;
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
                    cam.sync();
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
        if (pgm >= 0 || mix > 0 || tbar > 0) {
            if (airSince < 0) {
                airSince = level.getGameTime();
            }
        } else {
            airSince = -1;
        }
        applyTally();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (!level.isClientSide) {
            CameraTickets.sync(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) {
            CameraTickets.release(this);
        }
    }

    private void refreshStatus() {
        for (int i = 0; i < SLOTS; i++) {
            BlockPos p = cams[i];
            if (men[i] != null) {
                status[i] = level.isClientSide ? status[i] : handheldStatus(i);
            } else if (p == null) {
                status[i] = NONE;
            } else if (!level.isLoaded(p)) {
                status[i] = LOST;
            } else if (!(level.getBlockEntity(p) instanceof CameraBlockEntity)) {
                cams[i] = null;
                status[i] = NONE;
            } else {
                status[i] = p.distSqr(worldPosition) <= (double) range() * range() ? OK : LOST;
            }
        }
    }

    private void applyTally() {
        for (int i = 0; i < SLOTS; i++) {
            if (men[i] == null && cams[i] != null && level.isLoaded(cams[i])) {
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

    /**
     * A desk placed as the old 7 x 2 one: the main block stays where it is, the parts within two blocks of it get their place in the
     * 5 x 2 desk, the two outer columns go (nothing drops, nothing of the desk's state is touched). Waits until all of it is loaded.
     */
    private void narrow(BlockState state) {
        var f = state.getValue(ConsoleBlock.FACING);
        var right = f.getCounterClockWise();
        for (int off = -3; off <= 3; off++) {
            for (int row = 0; row < 2; row++) {
                if (!level.isLoaded(worldPosition.relative(right, off).relative(f, row))) {
                    return;
                }
            }
        }
        ConsolePartBlock.narrowing = true;
        try {
            for (int off = -3; off <= 3; off++) {
                for (int row = 0; row < 2; row++) {
                    BlockPos p = worldPosition.relative(right, off).relative(f, row);
                    BlockState s = level.getBlockState(p);
                    if ((off == 0 && row == 0) || !s.is(DirectorSystem.DESK_PART) || s.getValue(ConsolePartBlock.FACING) != f || s.getValue(ConsolePartBlock.PART) != off + 3 + 7 * row) {
                        continue;
                    }
                    if (Math.abs(off) <= 2) {
                        level.setBlock(p, s.setValue(ConsolePartBlock.PART, off + 2 + 5 * row), Block.UPDATE_CLIENTS);
                    } else {
                        level.removeBlock(p, false);
                    }
                }
            }
        } finally {
            ConsolePartBlock.narrowing = false;
        }
        layout = 2;
        changed();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DeskBlockEntity be) {
        if (be.layout < 2) {
            be.narrow(state);
        }
        boolean moved = be.moveRigs();
        if (be.mix > 0 && --be.mix == 0) {
            int p = be.pgm;
            be.pgm = be.pvw;
            be.pvw = p;
            be.changed();
        } else if (moved) {
            be.setChanged();
            DeskNet.sendRigs(be, be.movedMask);
        } else if (++be.age % 20 == 0) {
            byte[] before = be.status.clone();
            be.refreshStatus();
            be.applyTally();
            if (!Arrays.equals(before, be.status)) {
                be.changed();
            }
        }
    }

    /** Control mode: moves a camera's head by these amounts, within its limits, and sends only that rig. */
    public void steer(int slot, float dp, float dt, float dz, float dtr) {
        if (slot < 0 || slot >= SLOTS) {
            return;
        }
        pan[slot] = tPan[slot] = Math.max(-90, Math.min(90, pan[slot] + dp));
        tilt[slot] = tTilt[slot] = Math.max(-45, Math.min(45, tilt[slot] + dt));
        zoom[slot] = tZoom[slot] = Math.max(0, Math.min(1, zoom[slot] + dz));
        if (!isCrane(slot)) {
            track[slot] = tTrack[slot] = Math.max(0, Math.min(1, track[slot] + dtr));
        }
        setChanged();
        DeskNet.sendRigs(this, 1 << slot);
    }

    /** The clients' copy of a moving rig (from the server's delta packet). */
    public void applyRig(int slot, float p, float t, float z, float tr) {
        if (slot >= 0 && slot < SLOTS) {
            pan[slot] = p;
            tilt[slot] = t;
            zoom[slot] = z;
            track[slot] = tr;
        }
    }

    // ---- saving and syncing ----

    private static void putFloats(CompoundTag tag, String key, float[] a) {
        CompoundTag t = new CompoundTag();
        for (int i = 0; i < a.length; i++) {
            t.putFloat(Integer.toString(i), a[i]);
        }
        tag.put(key, t);
    }

    private static void getFloats(CompoundTag tag, String key, float[] a) {
        CompoundTag t = tag.getCompound(key);
        for (int i = 0; i < a.length; i++) {
            if (t.contains(Integer.toString(i))) {
                a[i] = t.getFloat(Integer.toString(i));
            }
        }
    }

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
        tag.putInt("mixLen", mixLen);
        tag.putFloat("tbar", tbar);
        tag.putLong("mixStart", mixStart);
        tag.putInt("ctrlSel", ctrlSel);
        tag.putInt("page", page);
        tag.putInt("ctrlPage", ctrlPage);
        tag.putInt("mvPage", mvPage);
        tag.putInt("gfxPage", gfxPage);
        tag.putInt("layout", layout);
        tag.putInt("speed", speed);
        tag.putBoolean("storeArmed", storeArmed);
        tag.putInt("screenSrc", screenSrc);
        tag.putFloat("speakerLevel", speakerLevel);
        putFloats(tag, "micLevel", micLevel);
        for (int i = 0; i < SLOTS; i++) {
            tag.putBoolean("micOn" + i, micOn[i]);
            tag.putBoolean("extOn" + i, extOn[i]);
        }
        tag.putInt("cueSel", cueSel);
        tag.putInt("cueOn", cueOn);
        tag.putLong("airSince", airSince);
        for (int i = 0; i < CUES; i++) {
            for (int k = 0; k < 4; k++) {
                tag.putString("cue" + i + "_" + k, cues[i][k]);
            }
        }
        tag.putByteArray("status", status);
        for (int i = 0; i < SLOTS; i++) {
            if (men[i] != null) {
                tag.putUUID("man" + i, men[i]);
            }
        }
        putFloats(tag, "pan", pan);
        putFloats(tag, "tilt", tilt);
        putFloats(tag, "zoom", zoom);
        putFloats(tag, "track", track);
        putFloats(tag, "tPan", tPan);
        putFloats(tag, "tTilt", tTilt);
        putFloats(tag, "tZoom", tZoom);
        putFloats(tag, "tTrack", tTrack);
        for (int i = 0; i < SLOTS; i++) {
            for (int k = 0; k < PRESETS; k++) {
                if (hasPreset[i][k]) {
                    putFloats(tag, "preset" + i + "_" + k, presets[i][k]);
                }
            }
        }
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
        mixLen = tag.contains("mixLen") ? tag.getInt("mixLen") : 20;
        tbar = tag.getFloat("tbar");
        mixStart = tag.getLong("mixStart");
        ctrlSel = Math.floorMod(tag.getInt("ctrlSel"), SLOTS);
        page = Math.floorMod(tag.getInt("page"), SLOTS / KEYS);
        ctrlPage = Math.floorMod(tag.getInt("ctrlPage"), SLOTS / KEYS);
        mvPage = Math.floorMod(tag.getInt("mvPage"), SLOTS / KEYS);
        gfxPage = Math.floorMod(tag.getInt("gfxPage"), 2);
        layout = tag.contains("layout") ? tag.getInt("layout") : tag.contains("cams") ? 1 : 2;
        speed = Math.max(0, Math.min(2, tag.contains("speed") ? tag.getInt("speed") : 1));
        storeArmed = tag.getBoolean("storeArmed");
        screenSrc = tag.getInt("screenSrc");
        speakerLevel = tag.contains("speakerLevel") ? tag.getFloat("speakerLevel") : 0.8F;
        getFloats(tag, "micLevel", micLevel);
        for (int i = 0; i < SLOTS; i++) {
            micOn[i] = !tag.contains("micOn" + i) || tag.getBoolean("micOn" + i);
            extOn[i] = !tag.contains("extOn" + i) || tag.getBoolean("extOn" + i);
        }
        cueSel = Math.floorMod(tag.getInt("cueSel"), CUES);
        cueOn = tag.contains("cueOn") ? tag.getInt("cueOn") : -1;
        airSince = tag.contains("airSince") ? tag.getLong("airSince") : -1;
        for (int i = 0; i < CUES; i++) {
            for (int k = 0; k < 4; k++) {
                if (tag.contains("cue" + i + "_" + k)) {
                    cues[i][k] = tag.getString("cue" + i + "_" + k);
                }
            }
        }
        byte[] s = tag.getByteArray("status");
        System.arraycopy(s, 0, status, 0, Math.min(s.length, SLOTS));
        for (int i = 0; i < SLOTS; i++) {
            men[i] = tag.hasUUID("man" + i) ? tag.getUUID("man" + i) : null;
        }
        getFloats(tag, "pan", pan);
        getFloats(tag, "tilt", tilt);
        getFloats(tag, "zoom", zoom);
        getFloats(tag, "track", track);
        getFloats(tag, "tPan", tPan);
        getFloats(tag, "tTilt", tTilt);
        getFloats(tag, "tZoom", tZoom);
        getFloats(tag, "tTrack", tTrack);
        for (int i = 0; i < SLOTS; i++) {
            for (int k = 0; k < PRESETS; k++) {
                String key = "preset" + i + "_" + k;
                hasPreset[i][k] = tag.contains(key);
                if (hasPreset[i][k]) {
                    getFloats(tag, key, presets[i][k]);
                }
            }
        }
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

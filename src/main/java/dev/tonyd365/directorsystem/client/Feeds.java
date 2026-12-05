package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tonyd365.directorsystem.CameraBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorConfig;
import dev.tonyd365.directorsystem.DirectorSystem;
import dev.tonyd365.directorsystem.Gfx;
import dev.tonyd365.directorsystem.mixin.CameraAccessor;
import dev.tonyd365.directorsystem.mixin.MinecraftAccessor;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The pictures. Everything here happens on the CLIENT, because only a client has a GPU and the world rendered:
 * a camera's picture is the world drawn from the camera's lens (position, pan, tilt, zoom) into a texture, and the
 * program picture is a camera picture (or a mix of two) with the on-air graphics drawn over it.
 * <p>
 * Pictures cost frame rate, so they are only drawn when somebody looks at them and no more often than they need:
 * a screen or monitor counts only while it is in view, faces the player and is near; the program camera is drawn 15
 * times a second, the preview camera 10, every other camera once; at most one world is drawn per frame; and when the game
 * runs slower than the target frame rate all rates are lowered, and raised again when there is room. The world is drawn
 * at the size of the picture, not the window. The HTTP output has its own, larger pictures.
 */
public final class Feeds {
    /** The size of the pictures on screens and monitors, and the coordinate system the graphics are laid out in. */
    public static final int W = 640, H = 360;
    private static final long WANT_NS = 400_000_000L;

    /** One picture: a camera (slot >= 0), the program of a desk (-1) or its multiview (-2); at screen size or, for HTTP, larger. */
    public static final class Feed {
        final BlockPos desk;
        final int slot;
        /** 0: on a screen in the world (small); 1: for the program over HTTP (httpHeight); 2: a single camera over HTTP (1280 x 720). */
        final int tier;
        final boolean hq;
        final int w, h;
        final TextureTarget rt;
        public final ResourceLocation tex;
        long wantedNs, renderedNs;
        double apparent, apparentNow, reqRate;
        public boolean valid;
        int seq;

        Feed(BlockPos desk, int slot, int tier, int n) {
            this.desk = desk;
            this.slot = slot;
            this.tier = tier;
            this.hq = tier > 0;
            this.w = tier == 1 ? DirectorConfig.widthOf(config.httpHeight) : tier == 2 ? 1280 : W;
            this.h = tier == 1 ? config.httpHeight : tier == 2 ? 720 : H;
            rt = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            tex = DirectorSystem.id("feed/" + n);
            Minecraft.getInstance().getTextureManager().register(tex, new RtTex(rt.getColorTextureId()));
        }
    }

    private static final class RtTex extends AbstractTexture {
        RtTex(int id) {
            this.id = id;
        }

        @Override
        public void load(ResourceManager manager) {
        }

        @Override
        public void releaseId() {
        }
    }

    /** An HTTP client asking for a picture: its newest JPEG. */
    public static final class Req {
        public final boolean program;
        public final int slot;
        volatile long wantedAt;
        public volatile byte[] jpeg;
        public volatile int seq;
        int encodedSeq = -1;
        Readback readback;
        /** Pictures being compressed now, the number of the last one read back, and of the last one published. */
        final java.util.concurrent.atomic.AtomicInteger inflight = new java.util.concurrent.atomic.AtomicInteger();
        long issued;
        long published;

        Req(boolean program, int slot) {
            this.program = program;
            this.slot = slot;
        }

        public void touch() {
            wantedAt = System.currentTimeMillis();
        }
    }

    private static final Map<String, Feed> feeds = new HashMap<>();
    private static final Map<String, Req> reqs = new ConcurrentHashMap<>();
    private static long now;
    private static Entity marker;
    /** The desk the HTTP output and nothing else uses: the nearest one to the player. */
    public static volatile BlockPos broadcastDesk;
    /** Self-test only: do not draw this tick, so the screen still holds the last real frame for a screenshot. */
    public static boolean skip;
    /** The field of view (degrees) a camera picture is drawn with; 0 = not drawing one. */
    public static volatile float fovOverride;
    /** The aspect ratio of the picture being drawn when its render target is not the window; 0 = the window's. */
    public static volatile float aspect;
    /** The camera block whose lens the picture being drawn comes from (it does not draw itself into its own picture), and where the last lens was (self-test). */
    public static BlockPos drawingFrom;
    /** While a handheld camera's picture is drawn: its operator, who is not in it (it is their view). */
    private static java.util.UUID operator;
    /** The player of this game appears in camera pictures (off only in the self-test, to show what vanilla does). */
    public static volatile boolean showSelf = true;

    /** The player of this game, when the picture being drawn should show them (not a spectator, as vanilla hides spectators), else null. */
    public static Entity selfInPicture() {
        var mc = Minecraft.getInstance();
        return drawing && showSelf && mc.player != null && !mc.player.isSpectator() ? mc.player : null;
    }

    /** Whether this entity is left out of the picture being drawn: the operator of the handheld camera it is drawn for. */
    public static boolean hiddenInPicture(Entity e) {
        if (drawing && operator != null && operator.equals(e.getUUID())) {
            operatorHidden++;
            return true;
        }
        return false;
    }

    /** How often an operator was left out of their own picture (for the self-test). */
    public static volatile long operatorHidden;
    public static volatile Vec3 lastLens;
    /** True while a picture is drawn: screens seen inside a picture ask for nothing. */
    public static boolean drawing;
    /** Where the main camera was at the start of the last tick, i.e. after the last real frame (for the self-test). */
    public static double frameCameraY;
    public static final List<DeskBlockEntity> desks = new ArrayList<>();
    /** Measurement: real frames, world renders, the time they took (glFinish'ed when benchmarking). */
    public static volatile long frames, worldRenders, worldNanos;
    private static final boolean BENCH = Boolean.getBoolean("directorsystem.bench");
    public static DirectorConfig config = new DirectorConfig();
    /** 0..1: how much of the picture rates the game's frame rate allows now. */
    public static double adapt = 1;
    private static long lastFrameNs, windowStart;
    private static int windowFrames;
    private static final Map<Long, TextureTarget> targets = new HashMap<>();

    private Feeds() {
    }

    /** For the benchmark: which pictures are wanted right now. */
    public static String wantedNow() {
        StringBuilder sb = new StringBuilder();
        long ns = System.nanoTime();
        feeds.forEach((k, f) -> {
            if (ns - f.wantedNs < WANT_NS) {
                sb.append(k.substring(k.indexOf(':') + 1)).append(' ');
            }
        });
        return sb.toString();
    }

    private static String key(BlockPos desk, int slot, int tier) {
        return desk.asLong() + ":" + slot + (tier == 1 ? ":h" : tier == 2 ? ":c" : "");
    }

    private static double quality() {
        return switch (config.feedQuality == null ? "medium" : config.feedQuality.toLowerCase()) {
            case "off" -> 0;
            case "low" -> 0.5;
            case "high" -> 1.5;
            default -> 1;
        };
    }

    // ---- asking for pictures (by the screens and monitors that show them) ----

    private static Feed feed(BlockPos desk, int slot, int tier) {
        return feeds.computeIfAbsent(key(desk, slot, tier), k -> new Feed(desk, slot, tier, feeds.size()));
    }

    private static Feed want(Feed f, double apparent, double reqRate) {
        if (f.hq || quality() > 0) {
            f.wantedNs = System.nanoTime();
            f.apparentNow = Math.max(f.apparentNow, apparent);
            f.reqRate = Math.max(f.reqRate, reqRate);
        }
        return f;
    }

    /** Asks for the camera picture; {@code apparent} is how much of the player's view height the screen takes (0..1). */
    public static Feed camera(BlockPos desk, int slot, double apparent) {
        return drawing ? feed(desk, slot, 0) : want(feed(desk, slot, 0), apparent, 0);
    }

    /** The multiview of one page of sixteen inputs (page 0 = 1-16, page 1 = 17-32): feeds -2 and -3. */
    public static Feed multiview(BlockPos desk, int page, double apparent) {
        int slot = -2 - page;
        return drawing ? feed(desk, slot, 0) : want(feed(desk, slot, 0), apparent, 0);
    }

    public static Feed program(BlockPos desk, double apparent) {
        return drawing ? feed(desk, -1, 0) : want(feed(desk, -1, 0), apparent, 0);
    }

    public static Req request(boolean program, int slot) {
        Req r = reqs.computeIfAbsent(program ? "p" : "c" + slot, k -> new Req(program, slot));
        r.touch();
        return r;
    }

    /**
     * How much of the view height a thing of this size at this place takes (0..1), or -1 when it is not worth drawing
     * a picture for: out of view, facing away ({@code normal} points out of the front), or too far away.
     */
    public static double seen(Vec3 center, double radius, Vec3 normal) {
        var mc = Minecraft.getInstance();
        if (drawing || mc.player == null) {
            return -1;
        }
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 rel = center.subtract(cam.getPosition());
        double dist = rel.length();
        if (dist - radius > config.feedDistance) {
            return -1;
        }
        if (normal != null && normal.dot(rel) > 0.3 * dist) {
            return -1;
        }
        var look = cam.getLookVector();
        var left = cam.getLeftVector();
        var up = cam.getUpVector();
        double z = rel.x * look.x() + rel.y * look.y() + rel.z * look.z();
        double x = rel.x * left.x() + rel.y * left.y() + rel.z * left.z();
        double y = rel.x * up.x() + rel.y * up.y() + rel.z * up.z();
        double tanV = Math.tan(Math.toRadians(mc.options.fov().get()) / 2) * 1.15;
        double aspect = (double) mc.getWindow().getWidth() / mc.getWindow().getHeight();
        if (z < -radius || Math.abs(y) > Math.max(z, 0) * tanV + radius * 1.3 || Math.abs(x) > Math.max(z, 0) * tanV * aspect + radius * 1.3) {
            return -1;
        }
        return Math.min(1, radius / Math.max(0.5, z * tanV));
    }

    // ---- once per client tick ----

    public static void tick(Minecraft mc) {
        now++;
        frameCameraY = mc.gameRenderer.getMainCamera().getPosition().y;
        // a camera must never stay the player's view
        if (marker != null && mc.player != null && mc.getCameraEntity() == marker) {
            mc.setCameraEntity(mc.player);
        }
        if (mc.level == null || mc.player == null) {
            return;
        }
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (DeskBlockEntity d : desks) {
            double dist = d.getBlockPos().distSqr(mc.player.blockPosition());
            if (dist < bd) {
                bd = dist;
                best = d.getBlockPos();
            }
        }
        broadcastDesk = best;
    }

    // ---- once per frame: what is wanted, what is due, and the one world to draw ----

    public static void frame(Minecraft mc) {
        frames++;
        CamControlClient.frame(mc);
        long ns = System.nanoTime();
        adapt(ns);
        profReport(ns);
        var level = mc.level;
        // leaving a world draws a last frame with the level still there but the game mode already gone: no pictures then (the world render would crash)
        if (drawing || level == null || mc.player == null || mc.gameMode == null || skip) {
            return;
        }
        BlockPos desk = broadcastDesk;
        if (desk != null) {
            for (Req r : reqs.values()) {
                if (System.currentTimeMillis() - r.wantedAt < 3000) {
                    want(feed(desk, r.program ? -1 : r.slot, r.program ? 1 : 2), 1, r.program ? httpFps() : cameraFps());
                }
            }
        }
        List<Feed> list = new ArrayList<>(feeds.values());
        // what a wanted program or multiview is made of
        for (Feed f : list) {
            if (ns - f.wantedNs > WANT_NS || !(level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
                continue;
            }
            if (f.slot <= -2) {
                for (int k = 0; k < DeskBlockEntity.KEYS; k++) {
                    int i = (-2 - f.slot) * DeskBlockEntity.KEYS + k;
                    if (d.status[i] == DeskBlockEntity.OK) {
                        want(feed(f.desk, i, 0), f.apparentNow * 0.25, 0);
                    }
                }
            } else if (f.slot == -1) {
                if (d.pgm >= 0) {
                    want(feed(f.desk, d.pgm, f.tier), f.apparentNow, f.hq ? httpFps() : 15);
                }
                if (d.pvw >= 0 && TBar.blend(d, 0) > 0) {
                    want(feed(f.desk, d.pvw, f.tier), f.apparentNow, f.hq ? httpFps() : 15);
                }
            }
        }
        list = new ArrayList<>(feeds.values());
        // a camera is never drawn twice: a picture on a screen of a camera that goes out over HTTP is a scaled copy of that picture, at no cost for the world
        java.util.Set<Feed> copied = new java.util.HashSet<>();
        for (Feed f : list) {
            if (f.tier == 0 && f.slot >= 0 && ns - f.wantedNs <= WANT_NS && (ns - f.renderedNs) / 1e9 * rate(level, f) >= 1) {
                Feed src = feeds.get(key(f.desk, f.slot, 1)) != null && fresh(feeds.get(key(f.desk, f.slot, 1)), ns) ? feeds.get(key(f.desk, f.slot, 1))
                        : feeds.get(key(f.desk, f.slot, 2)) != null && fresh(feeds.get(key(f.desk, f.slot, 2)), ns) ? feeds.get(key(f.desk, f.slot, 2)) : null;
                if (src != null) {
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.rt.frameBufferId);
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, f.rt.frameBufferId);
                    GL30.glBlitFramebuffer(0, 0, src.w, src.h, 0, 0, f.w, f.h, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_LINEAR);
                    mc.getMainRenderTarget().bindWrite(true);
                    f.valid = true;
                    f.seq++;
                    f.renderedNs = ns;
                    copied.add(f);
                }
            }
        }
        // the camera that is most overdue gets this frame's world; the program going out over HTTP comes first
        Feed pick = null;
        double most = 1;
        for (Feed f : list) {
            if (f.slot < 0 || copied.contains(f) || ns - f.wantedNs > WANT_NS) {
                continue;
            }
            double due = (ns - f.renderedNs) / 1e9 * rate(level, f) * (f.tier == 1 ? 1.4 : 1);   // the program first, but a single camera still gets about 10 a second when the game runs just above 60
            if (due >= most) {
                most = due;
                pick = f;
            }
        }
        if (pick != null) {
            // the next picture is due one period after this one was, not after it was drawn: or every wait is rounded
            // up to a whole frame and the rate falls short
            long period = (long) (1e9 / rate(level, pick)), was = pick.renderedNs;
            long tw = System.nanoTime();
            renderCamera(mc, pick);
            prof("world" + (pick.tier == 1 ? "-program" : pick.tier == 2 ? "-camera" : ""), System.nanoTime() - tw);
            pick.renderedNs = Math.max(was + period, System.nanoTime() - period);
        }
        for (Feed f : list) {
            if (f.slot < 0 && ns - f.wantedNs <= WANT_NS && ((ns - f.renderedNs) / 1e9 * rate(level, f) >= 1
                    || f.slot == -1 && f.tier == 1 && pick != null && pick.tier == 1 && pick.desk.equals(f.desk)
                    || f.slot == -1 && mixing(level, f))) { // the HTTP program follows its camera
                long tc = System.nanoTime();
                if (f.slot == -1) {
                    compose(mc, f);
                } else {
                    composeMultiview(mc, f);
                }
                prof("compose" + (f.hq ? "-http" : ""), System.nanoTime() - tc);
            }
        }
        for (Feed f : list) {
            f.apparent = f.apparentNow;
            f.apparentNow = 0;
            if (ns - f.wantedNs > WANT_NS) {
                f.reqRate = 0;
            }
        }
        for (Req r : reqs.values()) {
            if (desk != null && System.currentTimeMillis() - r.wantedAt < 3000) {
                Feed f = feeds.get(key(desk, r.program ? -1 : r.slot, r.program ? 1 : 2));
                if (f != null && f.valid) {
                    encode(r, f);
                }
            }
        }
    }

    /** A mix is running on this feed's desk: its program picture is composed every frame, so the mix is smooth. */
    private static boolean mixing(net.minecraft.world.level.Level level, Feed f) {
        return level.getBlockEntity(f.desk) instanceof DeskBlockEntity d && (d.mix > 0 || TBar.blend(d, 0) > 0);
    }

    /** An HTTP picture that was drawn a moment ago. */
    private static boolean fresh(Feed f, long ns) {
        return f.valid && ns - f.renderedNs < 250_000_000L;
    }

    private static int httpFps() {
        return Math.max(5, Math.min(60, config.httpFps));
    }

    private static int cameraFps() {
        return Math.max(1, Math.min(60, config.httpCameraFps));
    }

    /** 1, or 0.5 while the game itself runs under 30 fps (the program then gives 30, back to 60 above 40). */
    private static double httpScale = 1;

    /** Pictures per second a feed is drawn at now. */
    private static double rate(net.minecraft.world.level.Level level, Feed f) {
        double role = 0;
        if (f.slot >= 0 && !f.hq && level.getBlockEntity(f.desk) instanceof DeskBlockEntity d) {
            role = f.slot == d.pgm ? 15 : f.slot == d.pvw ? 10 : 1;
        } else if (f.slot == -1) {
            role = 15;
        } else if (f.slot <= -2) {
            role = 10;
        }
        double r = Math.max(role, f.reqRate);
        if (f.hq) {
            return r * httpScale; // what goes out to OBS has its own setting
        }
        double size = Math.min(1, Math.max(0.3, f.apparent * 4));
        return r * quality() * adapt * size;
    }

    /** Lowers all rates when the frame rate is below the target, raises them again when there is room (with a gap between). */
    private static void adapt(long ns) {
        windowFrames++;
        if (windowStart == 0) {
            windowStart = ns;
        }
        if (ns - windowStart > 500_000_000L) {
            double fps = windowFrames / ((ns - windowStart) / 1e9);
            // a goal this game can reach: with vsync or a frame limit it never runs faster than that
            Minecraft mc = Minecraft.getInstance();
            double cap = Math.min(mc.getWindow().getFramerateLimit(), mc.options.enableVsync().get() && mc.getWindow().getRefreshRate() > 0 ? mc.getWindow().getRefreshRate() : 1000);
            double goal = Math.min(config.targetFps, cap);
            if (fps < goal * 0.8) {
                adapt = Math.max(0.2, adapt * 0.8);
            } else if (fps > goal * 0.92) {
                adapt = Math.min(1, adapt * 1.15);
            }
            httpScale = fps < 30 ? 0.5 : fps > 40 ? 1 : httpScale;   // a game under 30 fps cannot also give 60 pictures
            windowFrames = 0;
            windowStart = ns;
        }
        lastFrameNs = ns;
    }

    // ---- drawing a camera ----

    private static boolean small(Minecraft mc) {
        // Fabulous graphics and shader packs size their own buffers by the main target: those draw at window size
        if (mc.options.graphicsMode().get() == net.minecraft.client.GraphicsStatus.FABULOUS) {
            return false;
        }
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = c.getMethod("getInstance").invoke(null);
                irisInUse = c.getMethod("isShaderPackInUse");
            } catch (Throwable absent) {
                irisInUse = null;
            }
        }
        if (irisInUse == null) {
            return true;
        }
        try {
            return !(Boolean) irisInUse.invoke(irisApi);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean irisChecked;
    private static java.lang.reflect.Method irisInUse;
    private static Object irisApi;

    private static RenderTarget target(int w, int h) {
        return targets.computeIfAbsent(((long) w << 32) | h, k -> new TextureTarget(w, h, true, Minecraft.ON_OSX));
    }

    private static void renderCamera(Minecraft mc, Feed f) {
        var level = mc.level;
        if (!(level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        if (marker == null || marker.level() != level) {
            marker = EntityType.MARKER.create(level);
        }
        double x, y, z;
        float[] head = CamControlClient.rig(d, f.slot, mc.getFrameTime());   // pan, tilt, zoom, track as drawn now
        float yaw, pitch, zoom = head[2];
        if (d.men[f.slot] != null) {
            // a handheld camera: the picture comes from the operator's eyes (a little zoomed in, as a camera lens is)
            var man = level.getPlayerByUUID(d.men[f.slot]);
            if (man == null || d.status[f.slot] != DeskBlockEntity.OK) {
                f.valid = false;
                return;
            }
            var eye = man.getEyePosition(1.0F);
            x = eye.x;
            y = eye.y;
            z = eye.z;
            yaw = man.getViewYRot(1.0F);
            pitch = man.getViewXRot(1.0F);
            zoom = 0.2F;
        } else {
            BlockPos p = d.camPos(f.slot);
            if (p != null && d.status[f.slot] == DeskBlockEntity.OK) {
                // beyond the view distance the chunks come as a far area (the client asks; Sodium draws them), else the picture says why not
                if (RemoteClient.isFar(mc, p)) {
                    if (!RemoteClient.supported()) {
                        notice(mc, f, "FAR CAMERAS NEED SODIUM");
                        RemoteClient.hint(mc);
                        return;
                    }
                    RemoteClient.want(f.desk, f.slot);
                }
                if (!level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4)) {
                    notice(mc, f, RemoteClient.notice(f.desk, f.slot));
                    return;
                }
                RemoteClient.arrived(f.desk, f.slot);
            }
            if (p == null || !level.hasChunkAt(p) || !(level.getBlockState(p).getBlock() instanceof CameraBlock) || d.status[f.slot] != DeskBlockEntity.OK) {
                f.valid = false;
                return;
            }
            var cstate = level.getBlockState(p);
            CameraRig rig;
            if (((CameraBlock) cstate.getBlock()).kind == dev.tonyd365.directorsystem.CameraKind.CRANE && level.getBlockEntity(p) instanceof dev.tonyd365.directorsystem.CameraBlockEntity be) {
                // the arm as the model draws it now (between the last two states received), so picture and model agree
                be.ensureArm();
                rig = CameraRig.crane(p, be.armYaw(mc.getFrameTime()), be.armPitch(mc.getFrameTime()), head[0], head[1]);
            } else {
                rig = CameraRig.of(((CameraBlock) cstate.getBlock()).kind, p, cstate.getValue(CameraBlock.FACING), head[0], head[1], head[3]);
            }
            drawingFrom = p;
            x = rig.lens.x;
            y = rig.lens.y;
            z = rig.lens.z;
            yaw = rig.yaw;
            pitch = rig.pitch;
        }
        lastLens = new Vec3(x, y, z);
        // a camera beyond the view distance has no chunks here: say so, never a black or empty picture
        if (!level.getChunkSource().hasChunk(net.minecraft.util.Mth.floor(x) >> 4, net.minecraft.util.Mth.floor(z) >> 4)) {
            notice(mc, f, RemoteClient.notice(f.desk, f.slot));
            return;
        }
        marker.setPos(x, y, z);
        marker.xo = marker.xOld = x;
        marker.yo = marker.yOld = y;
        marker.zo = marker.zOld = z;
        marker.setYRot(yaw);
        marker.setXRot(pitch);
        marker.yRotO = yaw;
        marker.xRotO = pitch;
        Entity prev = mc.getCameraEntity();
        if (prev == marker || prev == null) {
            prev = mc.player;
        }
        var cam = (CameraAccessor) mc.gameRenderer.getMainCamera();
        Entity camEntity = cam.directorsystem$entity();
        float eyeHeight = cam.directorsystem$eyeHeight(), eyeHeightOld = cam.directorsystem$eyeHeightOld();
        boolean hand = true;
        boolean hideGui = mc.options.hideGui;
        // a camera always looks out of its own lens, whatever view the player has (third person would pull the picture back and show the player)
        net.minecraft.client.CameraType view = mc.options.getCameraType();
        // the world is drawn at the size of the picture: its own main target (not with Fabulous graphics or a shader pack)
        RenderTarget saved = mc.getMainRenderTarget();
        boolean small = small(mc);
        int tw = f.hq ? f.w : quality() == 0.5 ? 480 : quality() == 1.5 ? 960 : W;
        int th = tw * 9 / 16;
        RenderTarget draw = small ? target(tw, th) : saved;
        long t0 = System.nanoTime();
        drawing = true;
        operator = d.men[f.slot];
        try {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            if (small) {
                ((MinecraftAccessor) mc).directorsystem$setMainRenderTarget(draw);
            }
            if (small) {
                aspect = 16F / 9F;
            }
            // between frames the window's own framebuffer is bound: draw into the main one, or the picture is the last finished frame (hotbar and all)
            draw.bindWrite(true);
            RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT | GL30.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            mc.setCameraEntity(marker);
            mc.gameRenderer.setRenderHand(false);
            // the lens position is absolute: no eye height on top of it
            cam.directorsystem$setEyeHeight(0);
            cam.directorsystem$setEyeHeightOld(0);
            fovOverride = 70F - 58F * zoom;
            // the entity outline buffer is window-sized and swallows every entity when the main target is another size: no outlines in pictures
            var lra = (dev.tonyd365.directorsystem.mixin.LevelRendererAccessor) mc.levelRenderer;
            RenderTarget savedEntityTarget = lra.directorsystem$entityTarget();
            if (small) {
                lra.directorsystem$setEntityTarget(null);
            }
            try {
                mc.gameRenderer.renderLevel(1.0F, Util.getNanos(), new PoseStack());
            } finally {
                lra.directorsystem$setEntityTarget(savedEntityTarget);
            }
            int sw = Math.min(draw.width, draw.height * 16 / 9), sh = sw * 9 / 16, sx = (draw.width - sw) / 2, sy = (draw.height - sh) / 2;
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, f.rt.frameBufferId);
            GL30.glBlitFramebuffer(sx, sy, sx + sw, sy + sh, 0, 0, f.w, f.h, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_LINEAR);
            f.valid = true;
            f.seq++;
            // The world's clear colour has alpha 0 (the fog colour), and what neither terrain nor sky covers keeps it: set to full alpha, or the picture is
            // transparent there and the program (drawn over black) shows a black band along the horizon where the fog colour should be.
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.clearColor(0, 0, 0, 1);
            RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.colorMask(true, true, true, true);
            if (BENCH) {
                GL30.glFinish();
            }
            worldRenders++;
            worldNanos += System.nanoTime() - t0;
        } finally {
            drawing = false;
            operator = null;
            drawingFrom = null;
            aspect = 0;
            fovOverride = 0;
            if (small) {
                ((MinecraftAccessor) mc).directorsystem$setMainRenderTarget(saved);
            }
            cam.directorsystem$setEntity(camEntity);
            cam.directorsystem$setEyeHeight(eyeHeight);
            cam.directorsystem$setEyeHeightOld(eyeHeightOld);
            mc.gameRenderer.setRenderHand(hand);
            mc.options.hideGui = hideGui;
            mc.options.setCameraType(view);
            mc.setCameraEntity(prev);
            saved.bindWrite(true);
        }
    }

    /** A picture that says why there is none. */
    private static void notice(Minecraft mc, Feed f, String text) {
        f.rt.bindWrite(true);
        RenderSystem.clearColor(0.05F, 0.06F, 0.09F, 1);
        RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        Matrix4f savedProj = RenderSystem.getProjectionMatrix();
        var savedSort = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, W, H, 0, 1000, 21000), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.translate(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        g.pose().pushPose();
        g.pose().translate(W / 2F, H / 2F - 12, 0);
        g.pose().scale(2.5F, 2.5F, 1);
        g.drawCenteredString(mc.font, text, 0, 0, 0xFFFFB060);
        g.pose().popPose();
        g.flush();
        f.valid = true;
        f.seq++;
        f.renderedNs = System.nanoTime();
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(savedProj, savedSort);
        RenderSystem.enableDepthTest();
        mc.getMainRenderTarget().bindWrite(true);
    }

    // ---- the program picture: camera (or a mix of two) with the graphics over it ----

    private static void compose(Minecraft mc, Feed f) {
        if (!(mc.level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        Feed a = d.pgm >= 0 ? feeds.get(key(f.desk, d.pgm, f.tier)) : null;
        float mixed = TBar.blend(d, mc.getFrameTime());
        Feed b = d.pvw >= 0 && mixed > 0 ? feeds.get(key(f.desk, d.pvw, f.tier)) : null;
        f.rt.bindWrite(true);
        RenderSystem.clearColor(0, 0, 0, 1);
        RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        Matrix4f proj = new Matrix4f().setOrtho(0, W, H, 0, 1000, 21000);
        Matrix4f savedProj = RenderSystem.getProjectionMatrix();
        var savedSort = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(proj, com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.translate(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        boolean any = false;
        if (a != null && a.valid) {
            g.blit(a.tex, 0, 0, W, H, 0, H, W, -H, W, H);
            any = true;
        }
        if (b != null && b.valid) {
            RenderSystem.setShaderColor(1, 1, 1, mixed);
            g.blit(b.tex, 0, 0, W, H, 0, H, W, -H, W, H);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            any = true;
        }
        g.flush();
        drawGraphics(g, mc, d);
        g.flush();
        f.valid = true;
        f.seq++;
        f.renderedNs = System.nanoTime();
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(savedProj, savedSort);
        RenderSystem.enableDepthTest();
        mc.getMainRenderTarget().bindWrite(true);
    }

    /** All cameras at once, in a 4 x 4 grid with tally frames: for the multiview screen. */
    private static void composeMultiview(Minecraft mc, Feed f) {
        if (!(mc.level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        f.rt.bindWrite(true);
        RenderSystem.clearColor(0.03F, 0.04F, 0.06F, 1);
        RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        Matrix4f savedProj = RenderSystem.getProjectionMatrix();
        var savedSort = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, W, H, 0, 1000, 21000), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.translate(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        int cw = W / 4, ch = H / 4;
        for (int k = 0; k < DeskBlockEntity.KEYS; k++) {
            int i = (-2 - f.slot) * DeskBlockEntity.KEYS + k;
            int x = (k % 4) * cw, y = (k / 4) * ch;
            Feed c = feeds.get(key(f.desk, i, 0));
            g.fill(x, y, x + cw, y + ch, 0xFF0B0E18);
            if (c != null && c.valid && d.status[i] == DeskBlockEntity.OK) {
                g.blit(c.tex, x + 2, y + 2, cw - 4, ch - 4, 0, H, W, -H, W, H);
            }
            g.flush();
            var t = d.tallyOf(i);
            int col = t == dev.tonyd365.directorsystem.Tally.PGM ? 0xFFFF8A1F : t == dev.tonyd365.directorsystem.Tally.PVW ? 0xFF2EE86A : 0xFF30333B;
            g.fill(x, y, x + cw, y + 2, col);
            g.fill(x, y + ch - 2, x + cw, y + ch, col);
            g.fill(x, y, x + 2, y + ch, col);
            g.fill(x + cw - 2, y, x + cw, y + ch, col);
            g.fill(x + 3, y + 3, x + 40, y + 15, 0xB0000000);
            g.drawString(mc.font, "CAM " + (i + 1), x + 5, y + 5, d.status[i] == DeskBlockEntity.OK ? 0xFFFFFFFF : 0xFF777777, false);
        }
        g.flush();
        f.valid = true;
        f.seq++;
        f.renderedNs = System.nanoTime();
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(savedProj, savedSort);
        RenderSystem.enableDepthTest();
        mc.getMainRenderTarget().bindWrite(true);
    }

    private static void drawGraphics(GuiGraphics g, Minecraft mc, DeskBlockEntity d) {
        var font = mc.font;
        if (d.gfxOn[Gfx.TITLE]) {
            g.fill(0, H / 2 - 40, W, H / 2 + 40, 0xB0000000);
            g.fill(0, H / 2 - 40, W, H / 2 - 36, Gfx.PALETTE[d.gfxColor[Gfx.TITLE]]);
            g.pose().pushPose();
            g.pose().translate(W / 2F, H / 2F - 10, 0);
            g.pose().scale(3, 3, 1);
            g.drawCenteredString(font, d.text[3], 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
        }
        if (d.gfxOn[Gfx.LOWER]) {
            int c = Gfx.PALETTE[d.gfxColor[Gfx.LOWER]];
            g.fill(24, H - 96, 24 + 8, H - 48, c);
            g.fill(32, H - 96, 360, H - 70, 0xE0101216);
            g.fill(32, H - 70, 330, H - 48, 0xE0F0F0F0);
            g.pose().pushPose();
            g.pose().translate(40, H - 92, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, d.text[0], 0, 0, 0xFFFFFFFF, false);
            g.pose().popPose();
            g.pose().pushPose();
            g.pose().translate(40, H - 64, 0);
            g.pose().scale(1.5F, 1.5F, 1);
            g.drawString(font, d.text[1], 0, 0, 0xFF101216, false);
            g.pose().popPose();
        }
        if (d.gfxOn[Gfx.LOGO]) {
            int c = Gfx.PALETTE[d.gfxColor[Gfx.LOGO]];
            int w = font.width(d.text[2]) * 2 + 16;
            g.fill(W - 16 - w, 16, W - 16, 52, c);
            g.pose().pushPose();
            g.pose().translate(W - 16 - w + 8, 25, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, d.text[2], 0, 0, 0xFFFFFFFF, false);
            g.pose().popPose();
        }
        if (d.gfxOn[Gfx.TICKER]) {
            int c = Gfx.PALETTE[d.gfxColor[Gfx.TICKER]];
            g.fill(0, H - 30, W, H, 0xE0101216);
            g.fill(0, H - 30, 70, H, c);
            g.drawString(font, "NEWS", 12, H - 20, 0xFFFFFFFF, false);
            int tw = font.width(d.text[4]) * 2;
            int x = 80 + (int) (W - ((now * 3) % (W + tw)));
            g.pose().pushPose();
            g.pose().translate(Math.max(x, 80), H - 25, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, d.text[4], 0, 0, 0xFFFFFFFF, false);
            g.pose().popPose();
            g.fill(0, H - 30, 70, H, c);
            g.drawString(font, "NEWS", 12, H - 20, 0xFFFFFFFF, false);
        }
    }

    // ---- HTTP: pictures read back without waiting for the GPU, compressed on several threads ----

    /** Half the cores, never taking the last two (the game's render and server threads need them). */
    private static final int THREADS = Math.max(2, Math.min(6, Math.min(Runtime.getRuntime().availableProcessors() / 2, Runtime.getRuntime().availableProcessors() - 2)));
    private static final java.util.concurrent.ExecutorService JPEG = java.util.concurrent.Executors.newFixedThreadPool(THREADS, r -> {
        Thread t = new Thread(r, "directorsystem-jpeg");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** "stb" (LWJGL's stb_image_write) or "imageio": both kept to compare, the faster is the default. */
    private static final boolean STB = !"imageio".equals(System.getProperty("directorsystem.jpeg", "stb"));

    static {
        ImageIO.setUseCache(false);
    }

    // ---- where the time goes (-Pprofile=true) ----
    private static final boolean PROFILE = Boolean.getBoolean("directorsystem.profile");
    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.LongAdder[]> PROF = new java.util.concurrent.ConcurrentHashMap<>();
    private static long profAt;

    static void prof(String stage, long nanos) {
        if (PROFILE) {
            var a = PROF.computeIfAbsent(stage, k -> new java.util.concurrent.atomic.LongAdder[] {new java.util.concurrent.atomic.LongAdder(), new java.util.concurrent.atomic.LongAdder()});
            a[0].add(nanos);
            a[1].increment();
        }
    }

    private static void profReport(long ns) {
        if (!PROFILE) {
            return;
        }
        if (profAt == 0) {
            profAt = ns;
        }
        if (ns - profAt > 5_000_000_000L) {
            double sec = (ns - profAt) / 1e9;
            StringBuilder sb = new StringBuilder();
            new java.util.TreeMap<>(PROF).forEach((k, a) -> sb.append(String.format(" %s %.2f ms x %.1f/s;", k, a[0].sumThenReset() / 1e6 / Math.max(1, a[1].sum()), a[1].sumThenReset() / sec)));
            DirectorSystem.LOGGER.info("profile ({}x{} at {} fps, {} encoder threads, {}):{}", config.httpHeight * 16 / 9, config.httpHeight, config.httpFps, THREADS, STB ? "stb" : "imageio", sb);
            profAt = ns;
        }
    }

    /** Three pixel buffers in a ring: a picture is read into one while earlier ones are still being read by the GPU; a fence says when one is ready. */
    static final class Readback {
        static final int N = 3;
        final int[] pbo = new int[N];
        final long[] fence = new long[N];
        final long[] number = new long[N];
        int head, count;
        IntBuffer pixels;
        final java.util.concurrent.ArrayBlockingQueue<int[]> spare = new java.util.concurrent.ArrayBlockingQueue<>(THREADS + 2);

        Readback(int w, int h) {
            for (int i = 0; i < N; i++) {
                pbo[i] = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) w * h * 4, GL15.GL_STREAM_READ);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            pixels = org.lwjgl.BufferUtils.createIntBuffer(w * h);
        }
    }

    private static void encode(Req r, Feed f) {
        if (f.seq == r.encodedSeq) {
            return;
        }
        r.encodedSeq = f.seq;
        long t0 = System.nanoTime();
        if (r.readback == null) {
            r.readback = new Readback(f.w, f.h);
        }
        Readback rb = r.readback;
        // 1. pick up what the GPU has finished, oldest first
        while (rb.count > 0) {
            int slot = (rb.head - rb.count + Readback.N) % Readback.N;
            int st = org.lwjgl.opengl.GL32.glClientWaitSync(rb.fence[slot], 0, 0);
            if (st != org.lwjgl.opengl.GL32.GL_ALREADY_SIGNALED && st != org.lwjgl.opengl.GL32.GL_CONDITION_SATISFIED) {
                break;
            }
            org.lwjgl.opengl.GL32.glDeleteSync(rb.fence[slot]);
            rb.count--;
            if (r.inflight.get() < THREADS) {
                int[] px = rb.spare.poll();
                if (px == null || px.length != f.w * f.h) {
                    px = new int[f.w * f.h];
                }
                long t1 = System.nanoTime();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, rb.pbo[slot]);
                rb.pixels.clear();
                GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER, 0, rb.pixels);
                rb.pixels.get(px);
                prof("copy", System.nanoTime() - t1);
                submit(r, rb, px, f.w, f.h, rb.number[slot]);
            } else {
                prof("dropped", 0);   // every encoder is busy: this picture is never sent late, it is dropped
            }
        }
        // 2. start reading this picture, if a buffer is free
        if (rb.count < Readback.N) {
            int slot = rb.head;
            RenderSystem.bindTexture(f.rt.getColorTextureId());
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, rb.pbo[slot]);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, 0L);
            rb.fence[slot] = org.lwjgl.opengl.GL32.glFenceSync(org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            rb.number[slot] = ++r.issued;
            rb.head = (rb.head + 1) % Readback.N;
            rb.count++;
        } else {
            prof("dropped", 0);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        prof("readback", System.nanoTime() - t0);
    }

    private static void submit(Req r, Readback rb, int[] px, int w, int h, long number) {
        r.inflight.incrementAndGet();
        JPEG.execute(() -> {
            try {
                long t0 = System.nanoTime();
                byte[] j = STB ? jpegStb(px, w, h) : jpegImageIo(px, w, h);
                prof("jpeg", System.nanoTime() - t0);
                if (j != null) {
                    synchronized (r) {
                        // frames come out of the encoders in any order: an older one than what was published is dropped, never sent late
                        if (number > r.published) {
                            r.published = number;
                            r.jpeg = j;
                            r.seq++;
                            r.notifyAll();
                            prof("published", 0);
                        }
                    }
                }
            } finally {
                rb.spare.offer(px);
                r.inflight.decrementAndGet();
            }
        });
    }

    private static final class ImageIoCtx {
        BufferedImage image;
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        final ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
    }

    private static final ThreadLocal<ImageIoCtx> IIO = ThreadLocal.withInitial(ImageIoCtx::new);

    /** pixels: ARGB, bottom row first (as the GPU holds it). */
    private static byte[] jpegImageIo(int[] argb, int w, int h) {
        try {
            ImageIoCtx c = IIO.get();
            if (c.image == null || c.image.getWidth() != w || c.image.getHeight() != h) {
                c.image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            }
            int[] dst = ((DataBufferInt) c.image.getRaster().getDataBuffer()).getData();
            for (int row = 0; row < h; row++) {
                System.arraycopy(argb, (h - 1 - row) * w, dst, row * w, w);
            }
            ImageWriteParam param = c.writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(Math.max(1, Math.min(100, config.httpQuality)) / 100F);
            c.out.reset();
            try (var ios = new MemoryCacheImageOutputStream(c.out)) {
                c.writer.setOutput(ios);
                c.writer.write(null, new IIOImage(c.image, null, null), param);
            }
            return c.out.toByteArray();
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("JPEG encode failed: {}", e.toString());
            return null;
        }
    }

    private static final class StbCtx {
        java.nio.ByteBuffer rgb;
        final ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
        final org.lwjgl.stb.STBIWriteCallback callback = org.lwjgl.stb.STBIWriteCallback.create((context, data, size) -> {
            byte[] chunk = new byte[size];
            org.lwjgl.system.MemoryUtil.memByteBuffer(data, size).get(chunk);
            out.write(chunk, 0, size);
        });
    }

    private static final ThreadLocal<StbCtx> STBC = ThreadLocal.withInitial(StbCtx::new);

    private static byte[] jpegStb(int[] argb, int w, int h) {
        try {
            StbCtx c = STBC.get();
            if (c.rgb == null || c.rgb.capacity() != w * h * 3) {
                c.rgb = org.lwjgl.system.MemoryUtil.memAlloc(w * h * 3);
            }
            byte[] row = new byte[w * 3];
            c.rgb.clear();
            for (int y = 0; y < h; y++) {
                int base = (h - 1 - y) * w;
                for (int x = 0, o = 0; x < w; x++, o += 3) {
                    int p = argb[base + x];
                    row[o] = (byte) (p >> 16);
                    row[o + 1] = (byte) (p >> 8);
                    row[o + 2] = (byte) p;
                }
                c.rgb.put(row);
            }
            c.rgb.flip();
            c.out.reset();
            if (org.lwjgl.stb.STBImageWrite.stbi_write_jpg_to_func(c.callback, 0L, w, h, 3, c.rgb, Math.max(1, Math.min(100, config.httpQuality))) == 0) {
                return null;
            }
            return c.out.toByteArray();
        } catch (Throwable e) {
            DirectorSystem.LOGGER.warn("JPEG encode failed: {}", e.toString());
            return null;
        }
    }
}

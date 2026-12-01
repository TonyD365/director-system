package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tonyd365.directorsystem.CameraBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorSystem;
import dev.tonyd365.directorsystem.Gfx;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The pictures. Everything here happens on the CLIENT, because only a client has a GPU and the world rendered:
 * a camera's picture is the world drawn from the camera's lens (position, pan, tilt, zoom) into a texture, and the
 * program picture is a camera picture (or a mix of two) with the on-air graphics drawn over it. A feed is only
 * drawn while something wants it: an audience screen or desk monitor in view, or an HTTP request for it.
 */
public final class Feeds {
    public static final int W = 640, H = 360;
    private static final int MAX_PER_TICK = 1, KEEP_TICKS = 10;

    /** One picture: a camera (slot >= 0) or the program of a desk (slot == -1). */
    public static final class Feed {
        final BlockPos desk;
        final int slot;
        final TextureTarget rt = new TextureTarget(W, H, false, Minecraft.ON_OSX);
        public final ResourceLocation tex;
        long wanted = -100, rendered;
        boolean valid;

        Feed(BlockPos desk, int slot, int n) {
            this.desk = desk;
            this.slot = slot;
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
        long encodedFrame = -1;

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
    /** Where the main camera was at the start of the last tick, i.e. after the last real frame (for the self-test). */
    public static double frameCameraY;
    public static final List<DeskBlockEntity> desks = new ArrayList<>();

    private Feeds() {
    }

    // ---- asking for pictures ----

    private static Feed feed(BlockPos desk, int slot) {
        return feeds.computeIfAbsent(desk.asLong() + ":" + slot, k -> new Feed(desk, slot, feeds.size()));
    }

    /** Asks for the camera picture; the texture is valid once drawn. */
    public static Feed camera(BlockPos desk, int slot) {
        Feed f = feed(desk, slot);
        f.wanted = now;
        return f;
    }

    public static Feed multiview(BlockPos desk) {
        Feed f = feed(desk, -2);
        f.wanted = now;
        return f;
    }

    public static Feed program(BlockPos desk) {
        Feed f = feed(desk, -1);
        f.wanted = now;
        return f;
    }

    public static Req request(boolean program, int slot) {
        Req r = reqs.computeIfAbsent(program ? "p" : "c" + slot, k -> new Req(program, slot));
        r.touch();
        return r;
    }

    // ---- once per client tick ----

    public static void tick(Minecraft mc) {
        now++;
        frameCameraY = mc.gameRenderer.getMainCamera().getPosition().y;
        // a camera must never stay the player's view
        if (marker != null && mc.player != null && mc.getCameraEntity() == marker) {
            mc.setCameraEntity(mc.player);
        }
        if (mc.level == null || mc.player == null || skip) {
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
        if (best != null) {
            for (Req r : reqs.values()) {
                if (System.currentTimeMillis() - r.wantedAt < 3000) {
                    if (r.program) {
                        program(best);
                    } else {
                        camera(best, r.slot);
                    }
                }
            }
        }
        // cameras first (a program needs the pictures it is made of)
        List<Feed> list = new ArrayList<>(feeds.values());
        for (Feed f : list) {
            if (f.slot == -2 && now - f.wanted < KEEP_TICKS && mc.level.getBlockEntity(f.desk) instanceof DeskBlockEntity d) {
                for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                    if (d.status[i] == DeskBlockEntity.OK) {
                        camera(f.desk, i);
                    }
                }
            }
            if (f.slot == -1 && now - f.wanted < KEEP_TICKS && mc.level.getBlockEntity(f.desk) instanceof DeskBlockEntity d) {
                if (d.pgm >= 0) {
                    camera(f.desk, d.pgm);
                }
                if (d.pvw >= 0 && d.blend() > 0) {
                    camera(f.desk, d.pvw);
                }
            }
        }
        list.stream().filter(f -> f.slot >= 0 && now - f.wanted < KEEP_TICKS).sorted((a, b) -> Long.compare(a.rendered, b.rendered)).limit(MAX_PER_TICK)
                .forEach(f -> renderCamera(mc, f));
        for (Feed f : list) {
            if (f.slot == -1 && now - f.wanted < KEEP_TICKS) {
                compose(mc, f);
            } else if (f.slot == -2 && now - f.wanted < KEEP_TICKS) {
                composeMultiview(mc, f);
            }
        }
        for (Req r : reqs.values()) {
            if (System.currentTimeMillis() - r.wantedAt < 3000 && best != null) {
                Feed f = feeds.get(best.asLong() + ":" + (r.program ? -1 : r.slot));
                if (f != null && f.valid && f.rendered != r.encodedFrame) {
                    r.encodedFrame = f.rendered;
                    // the GPU read happens here; the (slow) JPEG compression on another thread
                    int[] px = download(f.rt);
                    JPEG.execute(() -> {
                        byte[] j = jpeg(px);
                        if (j != null) {
                            r.jpeg = j;
                            r.seq++;
                        }
                    });
                }
            }
        }
    }

    // ---- drawing a camera ----

    private static void renderCamera(Minecraft mc, Feed f) {
        var level = mc.level;
        if (!(level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        if (marker == null || marker.level() != level) {
            marker = EntityType.MARKER.create(level);
        }
        double x, y, z;
        float yaw, pitch, zoom = d.zoom[f.slot];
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
            if (p == null || !level.hasChunkAt(p) || !(level.getBlockState(p).getBlock() instanceof CameraBlock) || d.status[f.slot] != DeskBlockEntity.OK) {
                f.valid = false;
                return;
            }
            var cstate = level.getBlockState(p);
            CameraRig rig = CameraRig.of(((CameraBlock) cstate.getBlock()).kind, p, cstate.getValue(CameraBlock.FACING), d.pan[f.slot], d.tilt[f.slot], d.track[f.slot]);
            x = rig.lens.x;
            y = rig.lens.y;
            z = rig.lens.z;
            yaw = rig.yaw;
            pitch = rig.pitch;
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
        var cam = (dev.tonyd365.directorsystem.mixin.CameraAccessor) mc.gameRenderer.getMainCamera();
        Entity camEntity = cam.directorsystem$entity();
        float eyeHeight = cam.directorsystem$eyeHeight(), eyeHeightOld = cam.directorsystem$eyeHeightOld();
        boolean hand = true;
        boolean hideGui = mc.options.hideGui;
        // a camera always looks out of its own lens, whatever view the player has (third person would pull the picture back and show the player)
        net.minecraft.client.CameraType view = mc.options.getCameraType();
        try {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            // between frames the window's own framebuffer is bound: draw into the main one, or the picture is the last finished frame (hotbar and all)
            mc.getMainRenderTarget().bindWrite(true);
            RenderSystem.clear(GL30.GL_COLOR_BUFFER_BIT | GL30.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            mc.setCameraEntity(marker);
            mc.gameRenderer.setRenderHand(false);
            // the lens position is absolute: no eye height on top of it
            cam.directorsystem$setEyeHeight(0);
            cam.directorsystem$setEyeHeightOld(0);
            fovOverride = 70F - 58F * zoom;
            mc.gameRenderer.renderLevel(1.0F, Util.getNanos(), new PoseStack());
            RenderTarget main = mc.getMainRenderTarget();
            int sw = Math.min(main.width, main.height * 16 / 9), sh = sw * 9 / 16, sx = (main.width - sw) / 2, sy = (main.height - sh) / 2;
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, f.rt.frameBufferId);
            GL30.glBlitFramebuffer(sx, sy, sx + sw, sy + sh, 0, 0, W, H, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_LINEAR);
            f.valid = true;
            f.rendered = now;
        } finally {
            fovOverride = 0;
            cam.directorsystem$setEntity(camEntity);
            cam.directorsystem$setEyeHeight(eyeHeight);
            cam.directorsystem$setEyeHeightOld(eyeHeightOld);
            mc.gameRenderer.setRenderHand(hand);
            mc.options.hideGui = hideGui;
            mc.options.setCameraType(view);
            mc.setCameraEntity(prev);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    // ---- the program picture: camera (or a mix of two) with the graphics over it ----

    private static void compose(Minecraft mc, Feed f) {
        if (!(mc.level.getBlockEntity(f.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        Feed a = d.pgm >= 0 ? feeds.get(f.desk.asLong() + ":" + d.pgm) : null;
        Feed b = d.pvw >= 0 && d.blend() > 0 ? feeds.get(f.desk.asLong() + ":" + d.pvw) : null;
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
            RenderSystem.setShaderColor(1, 1, 1, a != null && a.valid ? d.blend() : d.blend());
            g.blit(b.tex, 0, 0, W, H, 0, H, W, -H, W, H);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            any = true;
        }
        g.flush();
        drawGraphics(g, mc, d);
        g.flush();
        f.valid = true;
        f.rendered = now;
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
        for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
            int x = (i % 4) * cw, y = (i / 4) * ch;
            Feed c = feeds.get(f.desk.asLong() + ":" + i);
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
        f.rendered = now;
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

    // ---- JPEG ----

    private static final java.util.concurrent.ExecutorService JPEG = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "directorsystem-jpeg");
        t.setDaemon(true);
        return t;
    });

    /** The picture's pixels (top row first), read from the GPU: render thread only. */
    private static int[] download(RenderTarget rt) {
        try (NativeImage img = new NativeImage(W, H, false)) {
            RenderSystem.bindTexture(rt.getColorTextureId());
            img.downloadTexture(0, false);
            img.flipY();
            return img.makePixelArray();
        }
    }

    private static byte[] jpeg(int[] argb) {
        try {
            BufferedImage bi = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            int[] rgb = new int[W * H];
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = argb[i] & 0xFFFFFF;   // makePixelArray already gives ARGB
            }
            bi.setRGB(0, 0, W, H, rgb, 0, W);
            ByteArrayOutputStream out = new ByteArrayOutputStream(40000);
            ImageIO.write(bi, "jpg", out);
            return out.toByteArray();
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("JPEG encode failed: {}", e.toString());
            return null;
        }
    }
}

package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.tonyd365.directorsystem.mixin.ShaderLightsAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A console drawn once and kept in video memory (the approach of StageDesk): drawn again only when its key (what it
 * shows, its light) changes, so a frame costs a draw call per render type instead of every box and letter.
 * With a shader pack on, the console is drawn the ordinary way, as shader packs expect.
 */
public final class Baked implements MultiBufferSource {
    /** Draw everything every frame (for comparing). */
    private static final boolean OFF = Boolean.getBoolean("directorsystem.nobake");
    private static final Map<Object, Baked> ALL = new HashMap<>();
    private static long frame;
    private static int epoch;

    private final Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();
    private Map<RenderType, BufferBuilder> building;
    private Object key;
    private long used;

    private Baked() {
    }

    static boolean direct() {
        return OFF || Shaders.inUse();
    }

    /** Draws what {@code draw} draws, kept under {@code owner} until {@code key} changes. The pose given to it is empty. */
    public static void draw(Object owner, Object key, PoseStack pose, MultiBufferSource out, java.util.function.BiConsumer<PoseStack, MultiBufferSource> draw) {
        if (direct()) {
            draw.accept(pose, out);
            return;
        }
        Baked b = ALL.computeIfAbsent(owner, o -> new Baked());
        b.used = frame;
        Object k = java.util.List.of(epoch, key);
        if (!k.equals(b.key)) {
            b.key = k;
            b.bake(draw);
        }
        b.show(pose);
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return building.computeIfAbsent(type, t -> {
            BufferBuilder b = new BufferBuilder(1 << 14);
            b.begin(t.mode(), t.format());
            return b;
        });
    }

    private void bake(java.util.function.BiConsumer<PoseStack, MultiBufferSource> draw) {
        close();
        building = new LinkedHashMap<>();
        draw.accept(new PoseStack(), this);
        building.forEach((type, b) -> {
            var data = b.endOrDiscardIfEmpty();
            if (data != null) {
                VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                vb.bind();
                vb.upload(data);
                buffers.put(type, vb);
            }
        });
        VertexBuffer.unbind();
        building = null;
    }

    private void show(PoseStack pose) {
        // the kept normals aren't turned with the pose, so the lights are turned the other way
        Vector3f[] lights = ShaderLightsAccessor.directorsystem$lights();
        Vector3f l0 = lights[0], l1 = lights[1];
        if (l0 != null && l1 != null) {
            Matrix3f back = new Matrix3f(pose.last().normal()).transpose();
            RenderSystem.setShaderLights(back.transform(new Vector3f(l0)), back.transform(new Vector3f(l1)));
        }
        Matrix4f m = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        buffers.forEach((type, vb) -> {
            type.setupRenderState();
            vb.bind();
            vb.drawWithShader(m, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
            type.clearRenderState();
        });
        VertexBuffer.unbind();
        if (l0 != null && l1 != null) {
            RenderSystem.setShaderLights(l0, l1);
        }
    }

    private void close() {
        buffers.values().forEach(VertexBuffer::close);
        buffers.clear();
    }

    /** Once a frame: forgets consoles not drawn for a while. */
    static void frame() {
        if (++frame % 200 == 0) {
            for (Iterator<Baked> it = ALL.values().iterator(); it.hasNext(); ) {
                Baked b = it.next();
                if (frame - b.used > 600) {
                    b.close();
                    it.remove();
                }
            }
        }
    }

    /** Resources were reloaded: letters may sit elsewhere in the font's texture. */
    static void reload() {
        epoch++;
    }

    /** Asks Iris, when it is there, whether a shader pack is on. */
    private static final class Shaders {
        private static java.lang.reflect.Method inUse;
        private static Object api;

        static {
            if (FabricLoader.getInstance().isModLoaded("iris")) {
                try {
                    Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    api = c.getMethod("getInstance").invoke(null);
                    inUse = c.getMethod("isShaderPackInUse");
                } catch (ReflectiveOperationException e) {
                    dev.tonyd365.directorsystem.DirectorSystem.LOGGER.warn("Can't ask Iris about shader packs", e);
                }
            }
        }

        static boolean inUse() {
            try {
                return inUse != null && (Boolean) inUse.invoke(api);
            } catch (ReflectiveOperationException e) {
                return true;
            }
        }
    }
}

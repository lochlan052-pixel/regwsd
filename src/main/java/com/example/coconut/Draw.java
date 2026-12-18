package com.example.coconut;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Draws translucent boxes and lines that show through walls.
 * Follows the Fabric docs "Rendering in the World" (1.21.11) custom render pipeline example.
 * Modules call Draw.box / Draw.outline / Draw.line from Feature#onRender.
 */
public final class Draw {
    private static final RenderPipeline FILLED = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("coconut", "pipeline/filled_through_walls"))
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .build());

    private static final ByteBufferBuilder ALLOCATOR = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();

    private static BufferBuilder buffer;
    private static MappableRingBuffer vertexBuffer;
    private static Matrix4fc pose;
    private static Vec3 cam = Vec3.ZERO;

    private Draw() {
    }

    public static void init() {
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(Draw::onWorld);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> close());
    }

    public static Vec3 camera() {
        return cam;
    }

    /** Entity bounding box smoothed between ticks so it doesn't jitter. */
    public static AABB lerped(Entity e) {
        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double dx = Mth.lerp(pt, e.xo, e.getX()) - e.getX();
        double dy = Mth.lerp(pt, e.yo, e.getY()) - e.getY();
        double dz = Mth.lerp(pt, e.zo, e.getZ()) - e.getZ();
        return e.getBoundingBox().move(dx, dy, dz);
    }

    private static BufferBuilder buf() {
        if (buffer == null) {
            buffer = new BufferBuilder(ALLOCATOR, FILLED.getVertexFormatMode(), FILLED.getVertexFormat());
        }
        return buffer;
    }

    private static void v(BufferBuilder b, double x, double y, double z, float r, float g, float bl, float a) {
        b.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, bl, a);
    }

    public static void box(AABB bb, float[] rgb, float a) {
        box(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, rgb[0], rgb[1], rgb[2], a);
    }

    public static void box(double x1, double y1, double z1, double x2, double y2, double z2,
                           float r, float g, float b, float a) {
        BufferBuilder f = buf();
        // Front
        v(f, x1, y1, z2, r, g, b, a); v(f, x2, y1, z2, r, g, b, a); v(f, x2, y2, z2, r, g, b, a); v(f, x1, y2, z2, r, g, b, a);
        // Back
        v(f, x2, y1, z1, r, g, b, a); v(f, x1, y1, z1, r, g, b, a); v(f, x1, y2, z1, r, g, b, a); v(f, x2, y2, z1, r, g, b, a);
        // Left
        v(f, x1, y1, z1, r, g, b, a); v(f, x1, y1, z2, r, g, b, a); v(f, x1, y2, z2, r, g, b, a); v(f, x1, y2, z1, r, g, b, a);
        // Right
        v(f, x2, y1, z2, r, g, b, a); v(f, x2, y1, z1, r, g, b, a); v(f, x2, y2, z1, r, g, b, a); v(f, x2, y2, z2, r, g, b, a);
        // Top
        v(f, x1, y2, z2, r, g, b, a); v(f, x2, y2, z2, r, g, b, a); v(f, x2, y2, z1, r, g, b, a); v(f, x1, y2, z1, r, g, b, a);
        // Bottom
        v(f, x1, y1, z1, r, g, b, a); v(f, x2, y1, z1, r, g, b, a); v(f, x2, y1, z2, r, g, b, a); v(f, x1, y1, z2, r, g, b, a);
    }

    public static void outline(AABB bb, float[] rgb, float a) {
        outline(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, rgb[0], rgb[1], rgb[2], a, 1f);
    }

    public static void outline(AABB bb, float[] rgb, float a, float widthMul) {
        outline(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, rgb[0], rgb[1], rgb[2], a, widthMul);
    }

    public static void outline(double x1, double y1, double z1, double x2, double y2, double z2,
                               float r, float g, float b, float a) {
        outline(x1, y1, z1, x2, y2, z2, r, g, b, a, 1f);
    }

    public static void outline(double x1, double y1, double z1, double x2, double y2, double z2,
                               float r, float g, float b, float a, float widthMul) {
        Vec3[] c = {
                new Vec3(x1, y1, z1), new Vec3(x2, y1, z1), new Vec3(x2, y1, z2), new Vec3(x1, y1, z2),
                new Vec3(x1, y2, z1), new Vec3(x2, y2, z1), new Vec3(x2, y2, z2), new Vec3(x1, y2, z2)
        };
        int[][] edges = {
                {0, 1}, {1, 2}, {2, 3}, {3, 0},
                {4, 5}, {5, 6}, {6, 7}, {7, 4},
                {0, 4}, {1, 5}, {2, 6}, {3, 7}
        };
        for (int[] e : edges) {
            line(c[e[0]], c[e[1]], r, g, b, a, widthMul);
        }
    }

    /** A line drawn as a thin ribbon that always faces the camera. Width scales with distance. */
    public static void line(Vec3 a, Vec3 b, float r, float g, float bl, float al) {
        line(a, b, r, g, bl, al, 1f);
    }

    /** Same as above with a width multiplier (1 = normal). */
    public static void line(Vec3 a, Vec3 b, float r, float g, float bl, float al, float widthMul) {
        Vec3 dir = b.subtract(a);
        Vec3 mid = a.add(b).scale(0.5);
        Vec3 toCam = cam.subtract(mid);
        Vec3 side = dir.cross(toCam);
        double len = side.length();
        if (len < 1.0e-6) return;
        double width = Math.max(0.008, toCam.length() * 0.0035) * widthMul;
        side = side.scale(width * 0.5 / len);

        BufferBuilder f = buf();
        // Drawn twice with opposite winding so it shows whichever way the pipeline culls.
        v(f, a.x + side.x, a.y + side.y, a.z + side.z, r, g, bl, al);
        v(f, a.x - side.x, a.y - side.y, a.z - side.z, r, g, bl, al);
        v(f, b.x - side.x, b.y - side.y, b.z - side.z, r, g, bl, al);
        v(f, b.x + side.x, b.y + side.y, b.z + side.z, r, g, bl, al);

        v(f, b.x + side.x, b.y + side.y, b.z + side.z, r, g, bl, al);
        v(f, b.x - side.x, b.y - side.y, b.z - side.z, r, g, bl, al);
        v(f, a.x - side.x, a.y - side.y, a.z - side.z, r, g, bl, al);
        v(f, a.x + side.x, a.y + side.y, a.z + side.z, r, g, bl, al);
    }

    private static void onWorld(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        PoseStack matrices = context.matrices();
        cam = context.worldState().cameraRenderState.pos;
        matrices.pushPose();
        try {
            matrices.translate(-cam.x, -cam.y, -cam.z);
            pose = matrices.last().pose();

            for (Feature f : Features.ALL) {
                if (!f.isEnabled()) continue;
                try {
                    f.onRender(mc);
                } catch (Exception e) {
                    System.err.println("[coconut] " + f.name + " render crashed and was disabled: " + e);
                    f.setEnabled(false);
                }
            }
        } finally {
            matrices.popPose();
            pose = null;
        }

        if (buffer != null) {
            try {
                drawBuffer(mc);
            } catch (Exception e) {
                System.err.println("[coconut] draw failed: " + e);
                buffer = null;
            }
        }
    }

    private static void drawBuffer(Minecraft client) {
        MeshData built = buffer.buildOrThrow();
        MeshData.DrawState params = built.drawState();
        VertexFormat format = params.format();

        GpuBuffer vertices = upload(params, format, built);
        draw(client, built, params, vertices, format);

        vertexBuffer.rotate();
        buffer = null;
    }

    private static GpuBuffer upload(MeshData.DrawState params, VertexFormat format, MeshData built) {
        int size = params.vertexCount() * format.getVertexSize();

        if (vertexBuffer == null || vertexBuffer.size() < size) {
            if (vertexBuffer != null) {
                vertexBuffer.close();
            }
            vertexBuffer = new MappableRingBuffer(() -> "coconut vertex buffer",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, size);
        }

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (GpuBuffer.MappedView view = encoder.mapBuffer(
                vertexBuffer.currentBuffer().slice(0, built.vertexBuffer().remaining()), false, true)) {
            MemoryUtil.memCopy(built.vertexBuffer(), view.data());
        }
        return vertexBuffer.currentBuffer();
    }

    private static void draw(Minecraft client, MeshData built, MeshData.DrawState params,
                             GpuBuffer vertices, VertexFormat format) {
        GpuBuffer indices;
        VertexFormat.IndexType indexType;

        if (FILLED.getVertexFormatMode() == VertexFormat.Mode.QUADS) {
            built.sortQuads(ALLOCATOR, RenderSystem.getProjectionType().vertexSorting());
            indices = FILLED.getVertexFormat().uploadImmediateIndexBuffer(built.indexBuffer());
            indexType = built.drawState().indexType();
        } else {
            RenderSystem.AutoStorageIndexBuffer shape = RenderSystem.getSequentialBuffer(FILLED.getVertexFormatMode());
            indices = shape.getBuffer(params.indexCount());
            indexType = shape.type();
        }

        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrix(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);

        try (RenderPass pass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(() -> "coconut render pass",
                        client.getMainRenderTarget().getColorTextureView(),
                        OptionalInt.empty(),
                        client.getMainRenderTarget().getDepthTextureView(),
                        OptionalDouble.empty())) {
            pass.setPipeline(FILLED);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.setVertexBuffer(0, vertices);
            pass.setIndexBuffer(indices, indexType);
            pass.drawIndexed(0, 0, params.indexCount(), 1);
        }

        built.close();
    }

    private static void close() {
        ALLOCATOR.close();
        if (vertexBuffer != null) {
            vertexBuffer.close();
            vertexBuffer = null;
        }
    }
}

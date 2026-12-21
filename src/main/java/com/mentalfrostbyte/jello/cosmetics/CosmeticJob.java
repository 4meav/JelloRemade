package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * One cosmetic part of one player, handed to Minecraft each frame and drawn later, when the frame's geometry is
 * collected. Each {@link CosmeticView} keeps its own few jobs and reuses them, so drawing cosmetics allocates nothing
 * per frame; the job keeps what it draws (the cosmetic, the wings' pose, the pass) until then.
 */
final class CosmeticJob implements SubmitNodeCollector.CustomGeometryRenderer, Mesh.Sink {
    /**
     * Vanilla's {@code addVertex(Pose, ...)} and {@code setNormal(Pose, ...)} put every vertex through two new vectors;
     * without Sodium (which replaces both with its own allocation-free maths) {@link #write} runs the same JOML calls on
     * a reused vector instead, so the values written are the same.
     */
    static final boolean OWN_TRANSFORM = !FabricLoader.getInstance().isModLoaded("sodium");
    enum Part {
        HAT,
        HALO,
        WINGS
    }

    private final Mesh mesh = new Mesh(this);
    /** The wings' pose at the time of the submit. */
    final WingPose wings = new WingPose();
    Part part = Part.HAT;
    @Nullable Cosmetic cosmetic;
    CosmeticPass pass = CosmeticPass.CUTOUT;
    boolean far;
    float glow;
    int light;

    private PoseStack.@Nullable Pose pose;
    private @Nullable VertexConsumer out;
    private final Vector3f scratch = new Vector3f();

    CosmeticJob set(Part part, Cosmetic cosmetic, CosmeticPass pass, boolean far, int light) {
        this.part = part;
        this.cosmetic = cosmetic;
        this.pass = pass;
        this.far = far;
        this.light = light;
        return this;
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        Cosmetic cosmetic = this.cosmetic;
        if (cosmetic == null) {
            return;
        }
        this.pose = pose;
        this.out = out;
        this.mesh.to(this);
        switch (this.part) {
            case HAT -> {
                if (CosmeticsCapture.devOldPaths) {
                    CosmeticModels.hat(this.mesh, cosmetic);
                } else {
                    StaticGeometry.hat(cosmetic).replay(this);
                }
            }
            case HALO -> {
                if (this.pass == CosmeticPass.CUTOUT && !CosmeticsCapture.devOldPaths) {
                    StaticGeometry.ring(cosmetic, this.far).replay(this);
                } else {
                    HaloModel.draw(this.mesh, cosmetic, this.far, this.pass, this.glow);
                }
            }
            case WINGS -> WingRig.draw(this.mesh, cosmetic, this.wings, this.far, this.pass);
        }
        this.pose = null;
        this.out = null;
    }

    @Override
    public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
        write(this.out, this.pose, CosmeticsCapture.devOldPaths ? null : this.scratch, this.light, x, y, z, argb, u, v, nx, ny, nz);
    }

    /** Writes one vertex to Minecraft's entity format. */
    static void write(@Nullable VertexConsumer out, PoseStack.@Nullable Pose pose, int light, float x, float y, float z, int argb, float u, float v,
                      float nx, float ny, float nz) {
        write(out, pose, null, light, x, y, z, argb, u, v, nx, ny, nz);
    }

    /** As above; {@code scratch}, when given, is the reused vector for the vertex's transform. */
    static void write(@Nullable VertexConsumer out, PoseStack.@Nullable Pose pose, @Nullable Vector3f scratch, int light, float x, float y, float z,
                      int argb, float u, float v, float nx, float ny, float nz) {
        if (out == null || pose == null) {
            return;
        }
        boolean own = scratch != null && OWN_TRANSFORM;
        VertexConsumer vertex;
        if (own) {
            pose.pose().transformPosition(x, y, z, scratch);
            vertex = out.addVertex(scratch.x, scratch.y, scratch.z);
        } else {
            vertex = out.addVertex(pose, x, y, z);
        }
        vertex.setColor(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, argb >>> 24)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light);
        if (own) {
            pose.transformNormal(nx, ny, nz, scratch);
            vertex.setNormal(scratch.x, scratch.y, scratch.z);
        } else {
            vertex.setNormal(pose, nx, ny, nz);
        }
    }
}

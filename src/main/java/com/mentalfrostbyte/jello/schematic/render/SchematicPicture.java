package com.mentalfrostbyte.jello.schematic.render;

import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6WorldShot;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.BlockStateModelWrapper;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;

/**
 * A schematic drawn with its real blocks inside a screen: every copy of a repeat, swapped blocks and all. Dragging turns
 * it, scrolling moves the camera closer. One per screen; it remembers how it was turned.
 */
public final class SchematicPicture {
    private static final int SKY_TOP = 0xFF7BA8F8;
    private static final int SKY_LOW = 0xFFC6DCFF;
    private static final float FOV = 40.0F;
    /** Drawn at twice the size and scaled down, for smooth edges. */
    private static final int SUPERSAMPLE = 2;
    private static final int MAX_SIDE = 3072;

    /** Only one big picture is on screen at a time, so all of them share the textures. */
    private static @Nullable Target target;
    private static @Nullable SchematicPicture drawn;
    private static boolean failed;

    /** This one has its own textures, for several pictures beside each other ({@link #own()}). */
    private boolean own;
    private @Nullable Target ownTarget;
    private @Nullable PlacementView wanted;
    private volatile int build;
    private @Nullable CompletableFuture<@Nullable SchematicMesh> building;
    private @Nullable SchematicMesh mesh;
    private float yaw = 0.62F;
    private float pitch = 0.36F;
    private float zoom = 1.0F;
    private boolean dirty = true;

    /** True while a picture of the wanted build is still being worked out. */
    public boolean busy() {
        return this.building != null;
    }

    /** Layers left out at the top because the build is too big for a picture; 0 for nearly every build. */
    public int layersLeftOut() {
        return this.mesh == null ? 0 : this.mesh.sizeY - this.mesh.layers;
    }

    /** A picture that can be drawn beside others with {@link #still}; {@link #release()} it when its screen closes. */
    public static SchematicPicture own() {
        SchematicPicture picture = new SchematicPicture();
        picture.own = true;
        return picture;
    }

    /** Only the build, without a sky and without taking the pointer; false while there is nothing to show yet. */
    public boolean still(Ui6Context ui, PlacementView view, float x, float y, float w, float h, float radius) {
        this.update(view);
        return this.paint(ui, x, y, w, h, radius);
    }

    public void release() {
        this.build++;
        if (this.ownTarget != null) {
            this.ownTarget.retire();
            this.ownTarget = null;
        }
    }

    /** Draws {@code view} (null: just the sky) in a rounded box, and takes the drag and scroll over it. */
    public void draw(Ui6Context ui, Object id, @Nullable PlacementView view, float x, float y, float w, float h, float radius) {
        this.update(view);
        this.input(ui, id, x, y, w, h);
        ui.canvas().gradientV(x, y, w, h, radius, SKY_TOP, SKY_LOW);
        if (view != null) {
            this.paint(ui, x, y, w, h, radius);
        }
    }

    private boolean paint(Ui6Context ui, float x, float y, float w, float h, float radius) {
        SchematicMesh shown = this.mesh;
        if (shown == null || failed) {
            return false;
        }

        float px = ui.canvas().unit() * SUPERSAMPLE;
        float fit = Math.min(1.0F, MAX_SIDE / (Math.max(w, h) * px));
        int tw = Math.max(16, Math.round(w * px * fit));
        int th = Math.max(16, Math.round(h * px * fit));
        Target to;
        try {
            to = this.own ? this.ownTarget : target;
            if (to == null || to.width != tw || to.height != th) {
                if (to != null) {
                    to.retire();
                }
                to = new Target(tw, th);
                if (this.own) {
                    this.ownTarget = to;
                } else {
                    target = to;
                }
                this.dirty = true;
            }
            if (this.dirty || !this.own && drawn != this) {
                this.render(shown, to);
                if (!this.own) {
                    drawn = this;
                }
                this.dirty = false;
            }
        } catch (RuntimeException e) {
            LogUtils.getLogger().error("The picture of a schematic failed", e);
            failed = true;
            return false;
        }
        ui.canvas().texture(to.shownView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), 0.0F, 0.0F, 1.0F, 1.0F,
                x, y, w, h, radius, -1);
        return true;
    }

    /** Has the faces of {@code view} built when it isn't the build they were made for. */
    private void update(@Nullable PlacementView view) {
        if (this.building != null && this.building.isDone()) {
            SchematicMesh done = this.building.isCompletedExceptionally() ? null : this.building.join();
            this.building = null;
            if (done != null) {
                this.mesh = done;
                this.dirty = true;
            }
        }
        if (same(this.wanted, view)) {
            return;
        }
        this.wanted = view;
        int mine = ++this.build;
        if (view == null) {
            this.building = null;
            this.mesh = null;
            return;
        }
        this.building = CompletableFuture.supplyAsync(() -> SchematicMesh.build(view, () -> this.build != mine), Util.backgroundExecutor())
                .whenComplete((m, error) -> {
                    if (error != null) {
                        LogUtils.getLogger().error("The faces of a schematic could not be built", error);
                    }
                });
    }

    /** A new view of an unchanged placement is the same picture. */
    private static boolean same(@Nullable PlacementView a, @Nullable PlacementView b) {
        return a == b || a != null && b != null && a.schematic() == b.schematic() && a.placement() == b.placement() && a.isCurrent();
    }

    private void input(Ui6Context ui, Object id, float x, float y, float w, float h) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, false);
        if (state.held()) {
            ui.input.ownDrag(id);
            this.yaw += ui.input.deltaX() * 0.008F;
            this.pitch = Math.clamp(this.pitch + ui.input.deltaY() * 0.006F, 0.06F, 1.45F);
            this.dirty |= ui.input.deltaX() != 0.0F || ui.input.deltaY() != 0.0F;
            ui.cursor(CursorTypes.RESIZE_ALL);
        } else if (state.hovered()) {
            ui.cursor(CursorTypes.RESIZE_ALL);
        }
        float wheel = ui.input.scroll(id, x, y, w, h);
        if (wheel != 0.0F) {
            this.zoom = Math.clamp(this.zoom * (float) Math.pow(1.12, -wheel), 0.25F, 2.5F);
            this.dirty = true;
        }
    }

    /**
     * How far from its middle the whole build is in the picture, seen from {@code pitch} above. It counts a circle around
     * the build, so turning it never changes its size.
     */
    private static float fit(SchematicMesh shown, float pitch, float aspect) {
        double edge = Math.tan(Math.toRadians(FOV * 0.5F)) * 0.88;
        double round = 0.5 * Math.hypot(shown.sizeX, shown.sizeZ);
        double sin = Math.sin(pitch);
        double cos = Math.cos(pitch);
        double far = 0.0;
        for (int i = 0; i < 16; i++) {
            double near = round * Math.cos(i * Math.PI / 8.0);
            double side = Math.abs(round * Math.sin(i * Math.PI / 8.0));
            for (double up : new double[]{-0.5 * shown.sizeY, 0.5 * shown.sizeY}) {
                double closer = up * sin + near * cos;
                far = Math.max(far, closer + Math.max(Math.abs(up * cos - near * sin) / edge, side / (edge * aspect)));
            }
        }
        return (float) far;
    }

    private void render(SchematicMesh shown, Target to) {
        GpuDevice device = RenderSystem.getDevice();
        float half = 0.5F * (float) Math.sqrt(shown.sizeX * shown.sizeX + shown.sizeY * shown.sizeY + shown.sizeZ * shown.sizeZ);
        float distance = Math.max(4.0F, fit(shown, this.pitch, (float) to.width / to.height)) * this.zoom;
        float cx = shown.sizeX * 0.5F;
        float cy = shown.sizeY * 0.5F;
        float cz = shown.sizeZ * 0.5F;
        float flat = (float) Math.cos(this.pitch) * distance;
        float eyeX = cx + (float) Math.sin(this.yaw) * flat;
        float eyeY = Math.max(0.6F, cy + (float) Math.sin(this.pitch) * distance);
        float eyeZ = cz + (float) Math.cos(this.yaw) * flat;

        device.createCommandEncoder().clearColorAndDepthTextures(to.color, new Vector4f(0.776F, 0.863F, 1.0F, 0.0F), to.depth, 0.0);
        to.projection.setupPerspective(0.1F, distance + half + 400.0F, FOV, to.width, to.height);
        GpuBufferSlice projectionBefore = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType typeBefore = RenderSystem.getProjectionType();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity().lookAt(eyeX, eyeY, eyeZ, cx, cy, cz, 0.0F, 1.0F, 0.0F);
        RenderSystem.setProjectionMatrix(to.projectionBuffer.getBuffer(to.projection), ProjectionType.PERSPECTIVE);
        Minecraft mc = Minecraft.getInstance();
        try {
            PoseStack pose = new PoseStack();
            to.nodes.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(), (at, out) -> shown.cutout.draw(out));
            for (SchematicMesh.Special special : shown.specials) {
                BlockModel model = mc.getModelManager().getBlockModelSet().get(special.state());
                if (model instanceof BlockStateModelWrapper) {
                    continue; // plain faces, already in the mesh
                }
                BlockModelRenderState state = new BlockModelRenderState();
                model.update(state, special.state(), BlockDisplayContext.create(), 42L);
                pose.pushPose();
                pose.translate(special.x(), special.y(), special.z());
                state.submit(pose, to.nodes, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
            }
            if (shown.translucent.count() > 0) {
                to.nodes.submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), (at, out) -> shown.translucent.draw(out));
            }
            try (FeatureRenderDispatcher.PreparedFrame prepared = mc.gameRenderer.featureRenderDispatcher().prepareFrame(to.nodes);
                 RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "Jello schematic picture", RenderPassLayouts.COLOR_DEPTH,
                         to.colorView, Optional.empty(), to.depthView, OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                FeatureRenderDispatcher.renderAllFeatures(pass, prepared);
            }
        } finally {
            modelView.popMatrix();
            if (projectionBefore != null) {
                RenderSystem.setProjectionMatrix(projectionBefore, typeBefore);
            }
        }
        Ui6WorldShot.flip(to.colorView, to.shownView);
    }

    private static final class Target {
        final int width;
        final int height;
        final GpuTexture color;
        final GpuTextureView colorView;
        final GpuTexture depth;
        final GpuTextureView depthView;
        /** The picture the right way up. */
        final GpuTexture shown;
        final GpuTextureView shownView;
        final Projection projection = new Projection();
        final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("Jello schematic picture");
        final SubmitNodeStorage nodes = new SubmitNodeStorage();

        Target(int width, int height) {
            this.width = width;
            this.height = height;
            GpuDevice device = RenderSystem.getDevice();
            int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
            this.color = device.createTexture(() -> "Jello schematic picture", usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            this.colorView = device.createTextureView(this.color);
            this.depth = device.createTexture(() -> "Jello schematic picture depth", usage, GpuFormat.D32_FLOAT, width, height, 1, 1);
            this.depthView = device.createTextureView(this.depth);
            this.shown = device.createTexture(() -> "Jello schematic picture, upright", usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            this.shownView = device.createTextureView(this.shown);
        }

        void retire() {
            com.mentalfrostbyte.jello.ui6.gfx.Ui6Gc.retire(() -> {
                this.colorView.close();
                this.color.close();
                this.depthView.close();
                this.depth.close();
                this.shownView.close();
                this.shown.close();
                this.projectionBuffer.close();
            });
        }
    }
}

package com.mentalfrostbyte.jello.schematic.render;

import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The visible faces of a placed schematic with their textures and shading, on a field of grass. Coordinates count from the
 * box's lowest corner. Built off the render thread from an immutable {@link PlacementView}; drawn by {@link SchematicPicture}.
 */
final class SchematicMesh {
    /** Past this many faces the rest of a very big build is left out, from the top. */
    private static final int MAX_QUADS = 220_000;
    private static final int MAX_SPECIALS = 2_000;
    private static final int GRASS_COLOR = 0xFF91BD59;
    private static final int FOLIAGE_COLOR = 0xFF77AB2F;
    private static final int WATER_COLOR = 0xFF3F76E4;

    /** A block that isn't made of plain faces (chest, sign, banner), drawn through its own renderer. */
    record Special(int x, int y, int z, BlockState state) {
    }

    /** Four corners per face: position, texture position and colour. */
    static final class Faces {
        private float[] at = new float[5 * 4 * 256];
        private int[] colors = new int[4 * 256];
        private int corners;

        private void add(float x, float y, float z, float u, float v, int color) {
            if (this.corners == this.colors.length) {
                this.colors = Arrays.copyOf(this.colors, this.corners * 2);
                this.at = Arrays.copyOf(this.at, this.corners * 10);
            }
            int i = this.corners * 5;
            this.at[i] = x;
            this.at[i + 1] = y;
            this.at[i + 2] = z;
            this.at[i + 3] = u;
            this.at[i + 4] = v;
            this.colors[this.corners++] = color;
        }

        int count() {
            return this.corners / 4;
        }

        void draw(VertexConsumer out) {
            for (int c = 0; c < this.corners; c++) {
                int i = c * 5;
                out.addVertex(this.at[i], this.at[i + 1], this.at[i + 2], this.colors[c], this.at[i + 3], this.at[i + 4],
                        OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
            }
        }
    }

    final Faces cutout = new Faces();
    final Faces translucent = new Faces();
    final List<Special> specials = new ArrayList<>();
    final int sizeX;
    final int sizeY;
    final int sizeZ;
    /** Layers drawn; fewer than {@link #sizeY} when the build has too many faces for a picture. */
    int layers;

    private SchematicMesh(Vec3i size) {
        this.sizeX = size.getX();
        this.sizeY = size.getY();
        this.sizeZ = size.getZ();
    }

    /** Builds the faces; null once {@code cancelled} says nobody wants them any more. */
    static @Nullable SchematicMesh build(PlacementView view, BooleanSupplier cancelled) {
        Minecraft mc = Minecraft.getInstance();
        SchematicMesh mesh = new SchematicMesh(view.size());
        Scene scene = new Scene(view);
        BlockStateModelSet models = mc.getModelManager().getBlockStateModelSet();
        ModelBlockRenderer blocks = new ModelBlockRenderer(true, true, mc.getBlockColors());
        FluidRenderer fluids = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());
        BlockQuadOutput output = (x, y, z, quad, instance) -> {
            Faces faces = mesh.faces(quad);
            for (int i = 0; i < 4; i++) {
                put(faces, quad, i, x, y, z, ARGB.scaleRGB(instance.getColor(), instance.getBrightness(i)));
            }
        };
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        mesh.layers = mesh.sizeY;
        for (int y = 0; y < mesh.sizeY; y++) {
            if (cancelled.getAsBoolean()) {
                return null;
            }
            if (mesh.cutout.count() + mesh.translucent.count() > MAX_QUADS) {
                mesh.layers = y;
                break;
            }
            for (int z = 0; z < mesh.sizeZ; z++) {
                for (int x = 0; x < mesh.sizeX; x++) {
                    BlockState state = scene.getBlockState(pos.set(x, y, z));
                    if (state.isAir()) {
                        continue;
                    }
                    FluidState fluid = state.getFluidState();
                    if (!fluid.isEmpty()) {
                        int bx = x & ~15;
                        int by = y & ~15;
                        int bz = z & ~15;
                        fluids.tesselate(scene, pos.immutable(), (layer, qx, qy, qz, quad, tint, brightness, light) -> {
                            Faces faces = layer.translucent() ? mesh.translucent : mesh.cutout;
                            for (int i = 0; i < 4; i++) {
                                put(faces, quad, i, qx + bx, qy + by, qz + bz, ARGB.scaleRGB(tint, brightness));
                            }
                        }, state, fluid);
                    }
                    if (state.getRenderShape() == RenderShape.MODEL) {
                        blocks.tesselateBlock(output, x, y, z, scene, pos, state, models.get(state), state.getSeed(pos));
                    }
                    if (state.hasBlockEntity() && mesh.specials.size() < MAX_SPECIALS) {
                        mesh.specials.add(new Special(x, y, z, state));
                    }
                }
            }
        }
        mesh.ground(blocks, output, models, scene);
        return mesh;
    }

    /** Grass around and under the build, wide enough to look like a field. */
    private void ground(ModelBlockRenderer blocks, BlockQuadOutput output, BlockStateModelSet models, Scene scene) {
        int around = 64;
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = -around; z < this.sizeZ + around; z++) {
            for (int x = -around; x < this.sizeX + around; x++) {
                blocks.tesselateBlock(output, x, -1, z, scene, pos.set(x, -1, z), grass, models.get(grass), grass.getSeed(pos));
            }
        }
    }

    private Faces faces(BakedQuad quad) {
        return quad.materialInfo().layer().translucent() ? this.translucent : this.cutout;
    }

    private static void put(Faces faces, BakedQuad quad, int corner, float x, float y, float z, int color) {
        Vector3fc at = quad.position(corner);
        long uv = quad.packedUV(corner);
        faces.add(x + at.x(), y + at.y(), z + at.z(), UVPair.unpackU(uv), UVPair.unpackV(uv), color);
    }

    /** The build on its field, as the block renderers want to see a world. */
    private record Scene(PlacementView view, BlockPos min, Vec3i size) implements BlockAndTintGetter {
        Scene(PlacementView view) {
            this(view, view.min(), view.size());
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (pos.getY() < 0) {
                return pos.getY() == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
            }
            if (pos.getX() < 0 || pos.getZ() < 0 || pos.getX() >= this.size.getX() || pos.getY() >= this.size.getY() || pos.getZ() >= this.size.getZ()) {
                return Blocks.AIR.defaultBlockState();
            }
            BlockState state = this.view.desiredAt(this.min.getX() + pos.getX(), this.min.getY() + pos.getY(), this.min.getZ() + pos.getZ());
            return state != null ? state : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return this.getBlockState(pos).getFluidState();
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getHeight() {
            return this.size.getY() + 2;
        }

        @Override
        public int getMinY() {
            return -2;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return LevelLightEngine.EMPTY;
        }

        @Override
        public CardinalLighting cardinalLighting() {
            return CardinalLighting.DEFAULT;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver color) {
            return color == BiomeColors.GRASS_COLOR_RESOLVER ? GRASS_COLOR : color == BiomeColors.WATER_COLOR_RESOLVER ? WATER_COLOR : FOLIAGE_COLOR;
        }
    }
}

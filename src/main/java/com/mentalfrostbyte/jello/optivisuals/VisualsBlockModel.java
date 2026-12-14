package com.mentalfrostbyte.jello.optivisuals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * The block models Natural textures and Better grass change (lane M3), wrapped once per resource reload. While both
 * options are off it hands the quads on unchanged; otherwise each quad passes through a per-thread transform:
 * <ul>
 *   <li>Better grass: a side of grass, mycelium or podzol takes the top texture (snow on snowy ones) and the grass
 *   side's overlay goes; Fast on every side, Fancy where the block below on that side is the same block, so the grass
 *   runs down a slope as OptiFine draws it.</li>
 *   <li>Natural textures: a quad whose texture is a natural one is turned and mirrored inside its sprite.</li>
 * </ul>
 */
final class VisualsBlockModel extends WrapperBlockStateModel {
    private static final ThreadLocal<Transform> TRANSFORM = ThreadLocal.withInitial(Transform::new);
    private static final Identifier SNOW = Identifier.withDefaultNamespace("block/snow");
    private static volatile Material.@Nullable Baked snow;

    /** Natural sprites in this model: u0, u1, v0, v1 and the mode bits (as a float) per sprite. */
    private final float @Nullable [] natural;
    /** Better grass: the top's texture and tint, or null for a block it does not change. */
    private final Material.@Nullable Baked top;
    private final int topTint;
    private final boolean snowy;

    private VisualsBlockModel(BlockStateModel wrapped, float @Nullable [] natural, Material.@Nullable Baked top, int topTint, boolean snowy) {
        super(wrapped);
        this.natural = natural;
        this.top = top;
        this.topTint = topTint;
        this.snowy = snowy;
    }

    /** The model wrapped when Natural textures or Better grass could change it, else the model itself. */
    static BlockStateModel wrap(BlockStateModel model, BlockState state) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(42L), parts);
        List<TextureAtlasSprite> sprites = new ArrayList<>();
        BakedQuad up = null;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : DIRECTIONS) {
                for (BakedQuad quad : part.getQuads(direction)) {
                    TextureAtlasSprite sprite = quad.materialInfo().sprite();
                    if (!sprites.contains(sprite)) {
                        sprites.add(sprite);
                    }
                    if (direction == Direction.UP && up == null) {
                        up = quad;
                    }
                }
            }
        }
        float[] natural = null;
        int count = 0;
        for (TextureAtlasSprite sprite : sprites) {
            int mode = NaturalTextures.mode(sprite.contents().name());
            if (mode != 0) {
                if (natural == null) {
                    natural = new float[sprites.size() * 5];
                }
                natural[count * 5] = sprite.getU0();
                natural[count * 5 + 1] = sprite.getU1();
                natural[count * 5 + 2] = sprite.getV0();
                natural[count * 5 + 3] = sprite.getV1();
                natural[count * 5 + 4] = mode;
                count++;
            }
        }
        if (natural != null && count * 5 < natural.length) {
            natural = Arrays.copyOf(natural, count * 5);
        }
        Block block = state.getBlock();
        boolean grassy = block == Blocks.GRASS_BLOCK || block == Blocks.MYCELIUM || block == Blocks.PODZOL;
        Material.Baked top = null;
        int topTint = -1;
        boolean snowy = false;
        if (grassy && up != null) {
            top = new Material.Baked(up.materialInfo().sprite(), false);
            topTint = up.materialInfo().tintIndex();
            snowy = state.hasProperty(BlockStateProperties.SNOWY) && state.getValue(BlockStateProperties.SNOWY);
        }
        if (natural == null && top == null) {
            return model;
        }
        return new VisualsBlockModel(model, natural, top, topTint, snowy);
    }

    /** A new reload: the snow texture is looked up again when Better grass next needs it. */
    static void reloaded() {
        snow = null;
    }

    private static final Direction[] DIRECTIONS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST,
            Direction.EAST, null};

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                          Predicate<@Nullable Direction> cullTest) {
        boolean naturalOn = this.natural != null && VisualsPrefs.naturalTextures;
        int grass = this.top != null ? VisualsPrefs.betterGrass : VisualsPrefs.OFF;
        if (!naturalOn && grass == VisualsPrefs.OFF) {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
            return;
        }
        Material.Baked side = this.top;
        int sideTint = this.topTint;
        if (grass != VisualsPrefs.OFF && this.snowy) {
            side = snowMaterial();
            sideTint = -1;
            if (side == null) {
                grass = VisualsPrefs.OFF;
            }
        }
        Transform transform = TRANSFORM.get();
        transform.setup(naturalOn ? this.natural : null, grass, side, sideTint, level, pos, state.getBlock());
        emitter.pushTransform(transform);
        try {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
        } finally {
            emitter.popTransform();
            transform.clear();
        }
    }

    private static Material.@Nullable Baked snowMaterial() {
        Material.Baked material = snow;
        if (material == null) {
            try {
                TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(SNOW);
                material = new Material.Baked(sprite, false);
                snow = material;
            } catch (RuntimeException e) {
                return null;
            }
        }
        return material;
    }

    /** One per chunk builder thread; set up for each block before its quads are emitted. */
    private static final class Transform implements QuadTransform {
        private float @Nullable [] natural;
        private int grass;
        private Material.@Nullable Baked side;
        private int sideTint;
        private @Nullable BlockAndTintGetter level;
        private int x;
        private int y;
        private int z;
        private @Nullable Block block;
        private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

        void setup(float @Nullable [] natural, int grass, Material.@Nullable Baked side, int sideTint, BlockAndTintGetter level,
                   BlockPos pos, Block block) {
            this.natural = natural;
            this.grass = grass;
            this.side = side;
            this.sideTint = sideTint;
            this.level = level;
            this.x = pos.getX();
            this.y = pos.getY();
            this.z = pos.getZ();
            this.block = block;
        }

        void clear() {
            this.level = null;
            this.block = null;
        }

        @Override
        public boolean transform(MutableQuadView quad) {
            Direction face = quad.nominalFace();
            if (this.grass != VisualsPrefs.OFF && this.side != null && face != null && face.getAxis().isHorizontal() && this.grassSide(face)) {
                // A grass side is the base and a tinted overlay; the base now shows the (tinted) top, the overlay goes.
                if (quad.tintIndex() != -1) {
                    return false;
                }
                quad.materialBake(this.side, MutableQuadView.BAKE_LOCK_UV);
                quad.tintIndex(this.sideTint);
            }
            float[] natural = this.natural;
            if (natural != null && face != null) {
                this.turn(quad, natural, face);
            }
            return true;
        }

        /** Fast: every side. Fancy: the block below on that side is the same block, so the grass continues down. */
        private boolean grassSide(Direction face) {
            if (this.grass == VisualsPrefs.FAST) {
                return true;
            }
            BlockAndTintGetter level = this.level;
            if (level == null) {
                return false;
            }
            this.probe.set(this.x + face.getStepX(), this.y - 1, this.z + face.getStepZ());
            return level.getBlockState(this.probe).getBlock() == this.block;
        }

        /** Turns and mirrors the quad's UVs inside its natural sprite. */
        private void turn(MutableQuadView quad, float[] natural, Direction face) {
            float cu = (quad.u(0) + quad.u(1) + quad.u(2) + quad.u(3)) * 0.25F;
            float cv = (quad.v(0) + quad.v(1) + quad.v(2) + quad.v(3)) * 0.25F;
            for (int i = 0; i < natural.length; i += 5) {
                float u0 = natural[i];
                float u1 = natural[i + 1];
                float v0 = natural[i + 2];
                float v1 = natural[i + 3];
                if (cu < u0 || cu > u1 || cv < v0 || cv > v1) {
                    continue;
                }
                int pick = NaturalTextures.pick((int) natural[i + 4], this.x, this.y, this.z, face);
                if (pick == 0) {
                    return;
                }
                int turns = pick & 3;
                boolean flip = (pick & 4) != 0;
                float du = u1 - u0;
                float dv = v1 - v0;
                for (int vertex = 0; vertex < 4; vertex++) {
                    float a = (quad.u(vertex) - u0) / du;
                    float b = (quad.v(vertex) - v0) / dv;
                    if (flip) {
                        a = 1.0F - a;
                    }
                    float ta;
                    float tb;
                    switch (turns) {
                        case 1 -> {
                            ta = 1.0F - b;
                            tb = a;
                        }
                        case 2 -> {
                            ta = 1.0F - a;
                            tb = 1.0F - b;
                        }
                        case 3 -> {
                            ta = b;
                            tb = 1.0F - a;
                        }
                        default -> {
                            ta = a;
                            tb = b;
                        }
                    }
                    quad.uv(vertex, u0 + ta * du, v0 + tb * dv);
                }
                return;
            }
        }
    }
}

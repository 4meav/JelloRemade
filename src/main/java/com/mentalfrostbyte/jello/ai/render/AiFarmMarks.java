package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * A Farm job in the world (board f03): coral boxes on the ripe crops it cuts next, the one it cuts now filled, flat mint
 * plus signs on the farmland it plants back, and a label for each. The farm's area shows on the maps, not on the ground.
 */
public final class AiFarmMarks {
    /** Coral for what it cuts, mint for what it plants (board f03): a mint that stands out on green crops. */
    public static final int CORAL = 0xFFFF6B5B;
    static final int MINT = 0xFF3EE0A1;
    /** Ripe crops boxed while it runs; the route names up to 32. */
    private static final int NEXT = 8;
    private static final double SEEN = 48.0;
    private static final double ARM = 0.27;
    private static final double HALF = 0.055;
    private static final double EDGE = 0.025;

    private static List<BlockPos> sortedFrom = List.of();
    private static BlockPos sortedAt = BlockPos.ZERO;
    private static List<BlockPos> sorted = List.of();

    private AiFarmMarks() {
    }

    /** A farm's preview is up. */
    static boolean previewing(JelloAi ai) {
        return ai.previewSpec() instanceof JobSpec.Farm && ai.previewRoute().state() == RouteView.State.READY;
    }

    /** On its way to a chest, to store the harvest or fetch seeds: that is where it goes, not to a crop. */
    static boolean toChest(AiStatus s) {
        return s.farming() != null && s.farming().chest() != null;
    }

    /** It cuts a crop now: the route's first. */
    private static boolean cutting(AiStatus s) {
        return s.farming() != null && s.farming().crop() != null && s.farming().stage() == AiStatus.Farming.Stage.HARVESTING;
    }

    /** The ripe crops in line, the one it cuts now first, then the nearest to {@code from}, at most {@code max}. */
    public static List<BlockPos> next(AiStatus s, RouteView view, BlockPos from, int max) {
        List<BlockPos> all = view.toBreak();
        if (all != sortedFrom || !from.equals(sortedAt)) {
            boolean first = cutting(s);
            List<BlockPos> rest = new ArrayList<>(all);
            BlockPos now = first && !rest.isEmpty() ? rest.removeFirst() : null;
            rest.sort(Comparator.comparingDouble(b -> b.distSqr(from)));
            if (now != null) {
                rest.addFirst(now);
            }

            sortedFrom = all;
            sortedAt = from;
            sorted = rest;
        }

        return sorted.subList(0, Math.min(max, sorted.size()));
    }

    static void draw(AiWorld.Pass p) {
        AiStatus s = p.farm;
        if (toChest(s)) {
            return;
        }

        BlockPos me = BlockPos.containing(p.eye);
        Ui6World w = p.w;
        w.depth(true);
        for (BlockPos b : p.view.toPlace()) {
            if (b.distSqr(me) < SEEN * SEEN) {
                plus(p, b);
            }
        }

        boolean preview = p.mode == AiWorld.Mode.PREVIEW;
        boolean filled = cutting(s);
        for (BlockPos b : next(s, p.view, me, preview ? Integer.MAX_VALUE : NEXT)) {
            if (b.distSqr(me) < SEEN * SEEN) {
                crop(p, b, filled);
            }

            filled = false;
        }

        w.depth(false);
    }

    /** A crop's own shape outlined in coral over a white edge. */
    private static void crop(AiWorld.Pass p, BlockPos b, boolean filled) {
        VoxelShape shape = p.level.getBlockState(b).getShape(p.level, b);
        AABB at = (shape.isEmpty() ? new AABB(0, 0, 0, 1, 0.62, 1) : shape.bounds())
                .move(b.getX() - p.cam.x, b.getY() - p.cam.y, b.getZ() - p.cam.z).inflate(0.004);
        if (filled) {
            p.w.box(at, AiWorld.argb(CORAL, 0.34F));
        }

        p.w.lineWidth(filled ? 4.8F : 4.0F).wireBox(at, AiWorld.argb(0xFFFFFF, 0.5F));
        p.w.lineWidth(filled ? 2.8F : 2.0F).wireBox(at, AiWorld.argb(CORAL, filled ? 1.0F : 0.9F));
    }

    /** A mint plus sign with a white edge, flat on the farmland. */
    private static void plus(AiWorld.Pass p, BlockPos b) {
        BlockState under = p.level.getBlockState(b.below());
        double top = FarmCrops.soft(under) ? -1.0 / 16.0 : 0.0;
        double x = b.getX() + 0.5 - p.cam.x;
        double y = b.getY() + top + 0.02 - p.cam.y;
        double z = b.getZ() + 0.5 - p.cam.z;
        cross(p.w, x, y, z, ARM + EDGE, HALF + EDGE, 0xFFFFFFFF);
        cross(p.w, x, y + 0.008, z, ARM, HALF, AiWorld.argb(MINT, 1.0F));
    }

    private static void cross(Ui6World w, double x, double y, double z, double arm, double half, int color) {
        w.start(Ui6World.Mode.QUADS);
        quad(w, x - arm, x + arm, z - half, z + half, y, color);
        quad(w, x - half, x + half, z - arm, z - half, y, color);
        quad(w, x - half, x + half, z + half, z + arm, y, color);
        w.end();
    }

    private static void quad(Ui6World w, double x0, double x1, double z0, double z1, double y, int color) {
        w.vertex(x0, y, z0, color);
        w.vertex(x0, y, z1, color);
        w.vertex(x1, y, z1, color);
        w.vertex(x1, y, z0, color);
    }

    // ------------------------------------------------------------------------------------------------ labels

    /** "Next 6 ripe carrots · then potatoes" over the boxed crops, "4 to replant right after" beside the mint signs. */
    static void labels(Ui6Canvas c, AiWorld.Projector p, AiStatus s, RouteView view, Vec3 eye) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || s.farming() == null) {
            return;
        }

        BlockPos me = BlockPos.containing(eye);
        List<BlockPos> next = next(s, view, me, NEXT);
        float[] over = null;
        float[] beside = null;
        JobSpec.Crop first = null;
        JobSpec.Crop then = null;
        int n = 0;
        for (BlockPos b : next) {
            JobSpec.Crop crop = FarmCrops.plantOf(level.getBlockState(b));
            first = first == null ? crop : first;
            if (crop != null && crop == first) {
                n++;
            } else if (then == null) {
                then = crop;
            }

            float[] at = b.distSqr(me) < SEEN * SEEN ? onScreen(p, p.at(b, 1.0)) : null;
            if (at != null && (over == null || at[1] < over[1])) { // the highest one, so the label covers none of them
                over = at;
            }
        }

        if (over != null && first != null) {
            String what = t("ai.farming.next_ripe_n", "{0} ripe {1}", AiWords.num(n), AiGrammar.cropWord(first));
            String rest = then == null ? "" : " · " + t("ai.farming.then_crop", "then {0}", AiGrammar.cropWord(then));
            String name = t("ai.world.next", "Next");
            float w = 50.0F + HudUx.advance(HudUx.LIGHT18, name) + HudUx.advance(HudUx.LIGHT18, what + rest);
            AiWorld.tag(c, clamp(over[0] - 30.0F, p.width() - w), Math.max(8.0F, over[1] - 66.0F), false, CORAL, name, what + rest);
        }

        int left = Math.max(s.farming().replantsLeft(), view.toPlace().size());
        for (BlockPos b : view.toPlace()) {
            float[] at = b.distSqr(me) < SEEN * SEEN ? onScreen(p, p.at(b, 0.0)) : null;
            if (at != null && (beside == null || at[1] > beside[1])) {
                beside = at;
            }
        }

        if (beside != null) {
            small(c, p, beside[0], beside[1], t("ai.farming.to_replant", "{0} to replant", AiWords.num(left)),
                    t("ai.farming.right_after", "right after the cut"));
        }
    }

    /** A label 30 high in 14 px type, left of the mark at {@code (x, y)}. */
    private static void small(Ui6Canvas c, AiWorld.Projector p, float x, float y, String name, String dim) {
        HudUx.Font font = HudUx.LIGHT14;
        float w = 10.0F + 17.0F + HudUx.advance(font, name) + 8.0F + HudUx.advance(font, dim) + 10.0F;
        float bx = clamp(x - w - 40.0F, p.width() - w);
        float by = Math.min(y - 15.0F, p.height() - 38.0F);
        c.rect(bx, by, w, 30.0F, 0xD1242424);
        c.circle(bx + 14.5F, by + 15.0F, 4.5F, AiWorld.argb(MINT, 1.0F));
        float ty = by + (30.0F - HudUx.height(font)) / 2.0F;
        HudUx.text(font, bx + 27.0F, ty, name, 0xFFFFFFFF);
        HudUx.text(font, bx + 27.0F + HudUx.advance(font, name) + 8.0F, ty, dim, HudLook.alpha(0xFFFFFF, 0.6F));
    }

    private static float clamp(float x, float max) {
        return Math.max(8.0F, Math.min(max - 8.0F, x));
    }

    private static float @Nullable [] onScreen(AiWorld.Projector p, float @Nullable [] at) {
        return at != null && at[0] >= 0.0F && at[0] <= p.width() && at[1] >= 0.0F && at[1] <= p.height() ? at : null;
    }
}

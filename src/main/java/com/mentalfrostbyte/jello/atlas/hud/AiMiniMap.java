package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.render.AiFarmMarks;
import com.mentalfrostbyte.jello.ai.render.AiRoute;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.DoubleBinaryOperator;

/**
 * B5-AI: Jello AI's route on MiniMap 2, for every Jello AI job and its preview, in the Jello AI look of the Atlas map
 * (round 2 boards {@code r2-w-*-7-atlas}) at the mini-map's size: the walked part grey, the way ahead as Waymarks (a
 * casing with blue dots and a chevron toward the goal) or Ribbon (a glowing line), the rough part past the loaded chunks
 * as beads, and a marker in its colour where the route bridges, breaks, swims or climbs; a mining job adds the face it
 * digs next (coral) and the ores it knows (rings). The pathing service's line
 * ({@code RouteOverlay}) steps aside while this draws, so a route is drawn once; it stays for jobs Jello AI didn't
 * start. The goal's dot and edge arrow are MiniMap 2's own, at Jello AI's goal.
 */
final class AiMiniMap {
    /** Points closer than this on the map are one point. */
    private static final float THIN = 2.5F;

    private static float[] xy = new float[256];

    private AiMiniMap() {
    }

    /** Jello AI has a route to show here: its preview, or the running job's route, in this dimension. */
    static boolean draws() {
        return route() != null || farm() != null;
    }

    /** The farm to outline: the running job's or its preview's, in this dimension. */
    private static JobSpec.@Nullable Farm farm() {
        Minecraft mc = Minecraft.getInstance();
        JelloAi ai = JelloAi.get();
        if (mc.level == null || !ai.available()) {
            return null;
        }

        if (ai.previewSpec() instanceof JobSpec.Farm farm && ai.previewRoute().state() == RouteView.State.READY) {
            return farm;
        }

        RouteView r = ai.route();
        return ai.status().active() && ai.status().job() instanceof JobSpec.Farm farm
                && (r.dimension() == null || r.dimension().equals(mc.level.dimension())) ? farm : null;
    }

    /** Jello AI's goal while it {@link #draws}; else {@code pathing}, the pathing service's. */
    static @Nullable Vec3 goal(@Nullable Vec3 pathing) {
        if (farm() != null && (JelloAi.get().status().farming() == null || JelloAi.get().status().farming().chest() == null)) {
            return null; // a farm goes from crop to crop: only its walk to a chest has a place to point at
        }

        RouteView r = route();
        if (r == null) {
            return pathing;
        }

        List<BlockPos> path = r.path();
        BlockPos goal = r.goal() != null ? r.goal() : !r.rough().isEmpty() ? r.rough().getLast() : path.size() > 1 ? path.getLast() : null;
        return goal == null ? null : Vec3.atBottomCenterOf(goal);
    }

    private static @Nullable RouteView route() {
        Minecraft mc = Minecraft.getInstance();
        JelloAi ai = JelloAi.get();
        if (mc.level == null || !ai.available()) {
            return null;
        }

        RouteView preview = ai.previewRoute();
        if (here(preview, mc)) {
            return preview;
        }

        RouteView route = ai.route();
        return ai.status().active() && here(route, mc) ? route : null;
    }

    private static boolean here(RouteView r, Minecraft mc) {
        // something to show: a route of two nodes at least (a route still being planned is where you stand), or a mine's
        // face and ores
        return r.state() != RouteView.State.NONE
                && (r.path().size() > 1 || !r.rough().isEmpty() || !r.nextDig().isEmpty() || !r.seenOres().isEmpty())
                && (r.dimension() == null || r.dimension().equals(mc.level.dimension()));
    }

    /** Draws the route; {@code sx} and {@code sy} take world x and z to the map's pixels. */
    static void draw(HudPainter p, DoubleBinaryOperator sx, DoubleBinaryOperator sy) {
        RouteView r = route();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        JobSpec.Farm farm = farm();
        if (farm != null) {
            area(p, farm, sx, sy);
        }

        if (r == null) {
            if (farm != null) {
                crops(p, mc, sx, sy);
            }

            return;
        }

        boolean preview = r == JelloAi.get().previewRoute();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        List<BlockPos> path = r.path();
        int index = preview || path.isEmpty() ? 0 : Math.max(0, Math.min(r.index(), path.size() - 1));
        int accent = HudStyle.accent();

        if (index > 0) {
            int n = points(path, 0, index + 1, null, sx, sy);
            p.stroke(xy, n, 5.0F, HudStyle.surface(0.6F), false);
            p.stroke(xy, n, 3.0F, Ui6Color.withAlpha(0xFF9AA3AE, 0.55F), false);
        }

        // ahead: from where the player is now while walking it, so the line stays on the player's arrow
        int n = points(path, index, path.size(), preview ? null : mc.player.position(), sx, sy);
        if (n >= 2) {
            if (ribbon) {
                p.stroke(xy, n, 9.0F, Ui6Color.withAlpha(accent, 0.22F), false);
                p.stroke(xy, n, 3.0F, accent, false);
            } else {
                p.stroke(xy, n, 6.5F, HudStyle.surface(0.95F), false);
                waymarks(p, n, accent);
            }
        }

        List<BlockPos> rough = r.rough();
        if (!rough.isEmpty()) {
            int m = points(rough, 0, rough.size(), path.isEmpty() ? null : Vec3.atBottomCenterOf(path.getLast()), sx, sy);
            beads(p, m, Ui6Color.withAlpha(accent, 0.85F));
        }

        if (farm != null) {
            crops(p, mc, sx, sy);
        }

        if (path.size() > 1 && farm == null) {
            AiRoute route = AiRoute.of(r);
            for (AiRoute.Move move : route.moves) {
                if (!move.kind().work() || move.end() <= index) {
                    continue;
                }

                float x = (float) sx.applyAsDouble(route.x(move.node()), route.z(move.node()));
                float y = (float) sy.applyAsDouble(route.x(move.node()), route.z(move.node()));
                if (ribbon) {
                    diamond(p, x, y, 6.0F, HudStyle.surface(0.95F));
                    diamond(p, x, y, 4.5F, move.color());
                } else {
                    p.disc(x, y, 5.5F, HudStyle.surface(0.95F));
                    p.disc(x, y, 4.0F, move.color());
                }
            }
        }

        // mining: the ores it knows (the first 64), then the face it digs next
        List<BlockPos> ores = r.seenOres();
        for (BlockPos ore : ores.subList(0, Math.min(64, ores.size()))) {
            float x = (float) sx.applyAsDouble(ore.getX() + 0.5, ore.getZ() + 0.5);
            float y = (float) sy.applyAsDouble(ore.getX() + 0.5, ore.getZ() + 0.5);
            p.disc(x, y, 3.4F, HudStyle.surface(0.95F));
            p.disc(x, y, 2.2F, accent);
        }

        List<BlockPos> dig = r.nextDig();
        if (!dig.isEmpty()) {
            double fx = 0;
            double fz = 0;
            for (BlockPos b : dig) {
                fx += b.getX() + 0.5;
                fz += b.getZ() + 0.5;
            }

            float x = (float) sx.applyAsDouble(fx / dig.size(), fz / dig.size());
            float y = (float) sy.applyAsDouble(fx / dig.size(), fz / dig.size());
            if (ribbon) {
                diamond(p, x, y, 6.0F, HudStyle.surface(0.95F));
                diamond(p, x, y, 4.5F, AiRoute.color(AiRoute.Kind.BREAK));
            } else {
                p.disc(x, y, 5.5F, HudStyle.surface(0.95F));
                p.disc(x, y, 4.0F, AiRoute.color(AiRoute.Kind.BREAK));
            }
        }
    }

    /** Board f03: the farm's area, the accent at 22% in a white and accent edge. */
    private static void area(HudPainter p, JobSpec.Farm farm, DoubleBinaryOperator sx, DoubleBinaryOperator sy) {
        double x0 = Math.min(farm.corner1().getX(), farm.corner2().getX());
        double z0 = Math.min(farm.corner1().getZ(), farm.corner2().getZ());
        double x1 = Math.max(farm.corner1().getX(), farm.corner2().getX()) + 1.0;
        double z1 = Math.max(farm.corner1().getZ(), farm.corner2().getZ()) + 1.0;
        double[][] corners = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        float[] box = new float[8];
        for (int i = 0; i < 4; i++) {
            box[i * 2] = (float) sx.applyAsDouble(corners[i][0], corners[i][1]);
            box[i * 2 + 1] = (float) sy.applyAsDouble(corners[i][0], corners[i][1]);
        }

        p.polygon(box, 4, Ui6Color.withAlpha(HudStyle.accent(), 0.22F));
        p.stroke(box, 4, 3.4F, HudStyle.surface(), true);
        p.stroke(box, 4, 1.6F, HudStyle.accent(), true);
    }

    /** The crops a farm cuts next, in coral; the first one, the one it cuts now, has a white edge. */
    private static void crops(HudPainter p, Minecraft mc, DoubleBinaryOperator sx, DoubleBinaryOperator sy) {
        JelloAi ai = JelloAi.get();
        boolean preview = ai.previewSpec() instanceof JobSpec.Farm;
        List<BlockPos> next = AiFarmMarks.next(preview ? AiStatus.IDLE : ai.status(), preview ? ai.previewRoute() : ai.route(),
                mc.player.blockPosition(), 8);
        if (!preview && ai.status().farming() != null && ai.status().farming().chest() != null) {
            return;
        }

        for (int i = next.size() - 1; i >= 0; i--) {
            float x = (float) sx.applyAsDouble(next.get(i).getX() + 0.5, next.get(i).getZ() + 0.5);
            float y = (float) sy.applyAsDouble(next.get(i).getX() + 0.5, next.get(i).getZ() + 0.5);
            if (i == 0) {
                p.disc(x, y, 3.2F, HudStyle.surface());
            }

            p.disc(x, y, i == 0 ? 2.3F : 1.5F, AiFarmMarks.CORAL);
        }
    }

    private static void diamond(HudPainter p, float x, float y, float r, int color) {
        p.polygon(new float[]{x, y - r, x + r, y, x, y + r, x - r, y}, 4, color);
    }

    /** Projects {@code nodes[from, to)} into {@link #xy}, after {@code start} if given, a point per {@link #THIN} px. */
    private static int points(List<BlockPos> nodes, int from, int to, @Nullable Vec3 start, DoubleBinaryOperator sx,
            DoubleBinaryOperator sy) {
        int most = (to - from + 1) * 2;
        if (xy.length < most) {
            xy = new float[Math.max(most, xy.length * 2)];
        }

        int n = 0;
        if (start != null) {
            xy[0] = (float) sx.applyAsDouble(start.x, start.z);
            xy[1] = (float) sy.applyAsDouble(start.x, start.z);
            n = 1;
        }

        for (int i = from; i < to; i++) {
            BlockPos b = nodes.get(i);
            float x = (float) sx.applyAsDouble(b.getX() + 0.5, b.getZ() + 0.5);
            float y = (float) sy.applyAsDouble(b.getX() + 0.5, b.getZ() + 0.5);
            boolean last = i == to - 1;
            if (n > 0 && !last && Math.hypot(x - xy[n * 2 - 2], y - xy[n * 2 - 1]) < THIN) {
                continue;
            }

            xy[n * 2] = x;
            xy[n * 2 + 1] = y;
            n++;
        }

        return n;
    }

    /** Waymarks on the casing: a blue dot every 5 px and a chevron every 25 px, pointing to the goal. */
    private static void waymarks(HudPainter p, int n, int accent) {
        float carry = 0;
        float sinceChevron = 12;
        for (int i = 1; i < n; i++) {
            float x0 = xy[i * 2 - 2];
            float y0 = xy[i * 2 - 1];
            float dx = xy[i * 2] - x0;
            float dy = xy[i * 2 + 1] - y0;
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float ux = dx / len;
            float uy = dy / len;
            float t = carry;
            for (; t <= len; t += 5) {
                float px = x0 + ux * t;
                float py = y0 + uy * t;
                sinceChevron += 5;
                if (sinceChevron >= 25) {
                    sinceChevron = 0;
                    p.stroke(new float[]{px - ux * 2.2F - uy * 2.6F, py - uy * 2.2F + ux * 2.6F, px + ux * 1.2F, py + uy * 1.2F,
                            px - ux * 2.2F + uy * 2.6F, py - uy * 2.2F - ux * 2.6F}, 3, 1.7F, accent, false);
                } else {
                    p.disc(px, py, 1.3F, accent);
                }
            }

            carry = t - len;
        }
    }

    /** Beads along the first {@code n} points, every 6 px. */
    private static void beads(HudPainter p, int n, int color) {
        float carry = 0;
        for (int i = 1; i < n; i++) {
            float x0 = xy[i * 2 - 2];
            float y0 = xy[i * 2 - 1];
            float dx = xy[i * 2] - x0;
            float dy = xy[i * 2 + 1] - y0;
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float t = carry;
            for (; t <= len; t += 6) {
                p.disc(x0 + dx / len * t, y0 + dy / len * t, 1.5F, color);
            }

            carry = t - len;
        }
    }
}

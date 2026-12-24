package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.render.AiFarmMarks;
import com.mentalfrostbyte.jello.ai.render.AiRoute;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello AI on the Atlas map (boards 16 and 17): the path it plans or walks, solid where it was planned block by block and
 * dotted past the loaded chunks, the edge of those chunks, blocks to break and to place, the goal pin, the player's
 * label, the Area panel's box, and farms: their area and the crops in line.
 */
final class AiAtlasMap {
    private AiAtlasMap() {
    }

    static void draw(Paint p, MapPane map, AtlasScreen screen, float x, float y, float w, float h) {
        if (!screen.way().isEmpty()) {
            way(p, map, screen.way());
        }

        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            return;
        }

        if (AiAtlas.current(screen) instanceof AiAreaView area) {
            area.drawBox(p, map, x, y, w, h);
        }

        boolean farming = farm(p, map, screen, ai);

        RouteView preview = ai.previewRoute();
        AiStatus status = ai.status();
        boolean previewing = here(preview, screen);
        if (farming) {
            // a farm goes from crop to crop: its area and its crops are drawn, not each little walk
        } else if (previewing) {
            route(p, map, preview, true, x, y, w, h);
        } else if (status.active() && here(ai.route(), screen)) {
            route(p, map, ai.route(), false, x, y, w, h);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && screen.dim.equals(screen.playerDim())) {
            float px = map.sx(mc.player.getX());
            float py = map.sy(mc.player.getZ());
            if (status.active()) {
                AiAtlas.tag(p, AiAtlas.t("ai.atlas.you_doing", "You · {0}", AiWords.lower(AiWords.phase(status))), px, py + 26);
            } else if (previewing) {
                AiAtlas.tag(p, AiAtlas.t("ai.atlas.you", "You"), px, py - 26);
            }
        }
    }

    /** The way a job went: one line, a ring where it began and the pin where it ended. */
    private static void way(Paint p, MapPane map, List<BlockPos> path) {
        float[][] line = points(map, path);
        int n = line[0].length;
        if (n > 1) {
            p.polyline(line[0], line[1], n, 9, Ui6Color.withAlpha(0xFFFFFFFF, 0.95F), 0, 0);
            p.polyline(line[0], line[1], n, 4, Style.accent(), 0, 0);
        }

        p.circle(line[0][0], line[1][0], 7, Style.card());
        p.circle(line[0][0], line[1][0], 4.5F, Style.accent());
        pin(p, line[0][n - 1], line[1][n - 1]);
    }

    /**
     * Farms on this map (board f06): the panel's box, else the area of the previewed or running farm with the crops in
     * line. Returns whether that takes the route's place; on its way to a chest a farm's path is drawn as any other.
     */
    private static boolean farm(Paint p, MapPane map, AtlasScreen screen, JelloAi ai) {
        AiStatus s = ai.status();
        boolean preview = ai.previewSpec() instanceof JobSpec.Farm && here(ai.previewRoute(), screen);
        boolean running = s.active() && s.job() instanceof JobSpec.Farm && here(ai.route(), screen);
        if (AiAtlas.current(screen) instanceof AiFarmView view) {
            view.drawBox(p, map);
        } else if (preview) {
            AiFarmView.outline(p, map, (JobSpec.Farm) ai.previewSpec());
        } else if (running) {
            AiFarmView.outline(p, map, (JobSpec.Farm) s.job());
        }

        if (!preview && !running || !preview && s.farming() != null && s.farming().chest() != null) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !(AiAtlas.current(screen) instanceof AiFarmView)) {
            AiFarmView.crops(p, map, AiFarmMarks.next(preview ? AiStatus.IDLE : s, preview ? ai.previewRoute() : ai.route(),
                    mc.player.blockPosition(), 8), AiFarmMarks.CORAL);
        }

        return true;
    }

    /** {@link #draw} draws a route on this map: the preview, or the running job's route, in this dimension. */
    static boolean drawsRoute(AtlasScreen screen) {
        JelloAi ai = JelloAi.get();
        return ai.available() && (here(ai.previewRoute(), screen) || ai.status().active() && here(ai.route(), screen));
    }

    private static boolean here(RouteView route, AtlasScreen screen) {
        return route.state() != RouteView.State.NONE && (route.dimension() == null || route.dimension().equals(screen.dim));
    }

    /**
     * The route in the chosen Path look (round 2 boards {@code r2-w-*-7-atlas}): Waymarks has a white casing with blue
     * dots ahead, a chevron every 34 px toward the goal and a numbered badge per move (the numbers the world signs and Go
     * to use); Ribbon has a glowing line ahead, mint and coral diamonds where its jobs are and the time every 30 s of
     * the trip. Both grey the walked part and bead the rough part past the loaded chunks.
     */
    private static void route(Paint p, MapPane map, RouteView r, boolean preview, float x, float y, float w, float h) {
        List<BlockPos> path = r.path();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        int index = preview || path.isEmpty() ? 0 : Math.max(0, Math.min(r.index(), path.size() - 1));
        if (index > 0) {
            float[][] walked = points(map, path.subList(0, index + 1));
            int n = walked[0].length;
            p.polyline(walked[0], walked[1], n, 6, Style.card(0.6F), 0, 0);
            p.polyline(walked[0], walked[1], n, 4, Style.wash(0.45F), 0, 0);
        }

        float[][] ahead = points(map, path.subList(index, path.size()));
        int n = ahead[0].length;
        if (n >= 2) {
            if (ribbon) {
                p.polyline(ahead[0], ahead[1], n, 12, Style.accent(0.22F), 0, 0);
                p.polyline(ahead[0], ahead[1], n, 3.5F, Style.accent(), 0, 0);
            } else {
                p.polyline(ahead[0], ahead[1], n, 9, Ui6Color.withAlpha(0xFFFFFFFF, 0.95F), 0, 0);
                along(p, ahead[0], ahead[1], n, x, y, w, h);
            }
        }

        List<BlockPos> rough = r.rough();
        if (!rough.isEmpty()) {
            List<BlockPos> dotted = new ArrayList<>();
            if (!path.isEmpty()) {
                dotted.add(path.getLast());
            }

            dotted.addAll(rough);
            float[][] d = points(map, dotted);
            dots(p, d[0], d[1], d[0].length, x, y, w, h);
            boundary(p, map, rough.getFirst(), x, y, w, h);
            if (preview && r.etaTicks() > 0 && path.size() >= 2 && r.detail().isEmpty()) {
                // the time the block-by-block part takes, on its middle
                double planned = length(path);
                double total = planned + length(dotted);
                BlockPos mid = path.get(path.size() / 2);
                AiAtlas.chip(p, AiWords.eta(r.etaTicks() * planned / total), map.sx(mid.getX() + 0.5), map.sy(mid.getZ() + 0.5) - 17,
                        Style.accent(), Style.onAccent());
            }
        }

        if (path.size() > 1) {
            AiRoute route = AiRoute.of(r);
            if (ribbon) {
                times(p, map, route, r, index);
                for (AiRoute.Move m : route.moves) {
                    if (m.kind().work() && m.end() > index) {
                        float px = map.sx(route.x(m.node()));
                        float py = map.sy(route.z(m.node()));
                        p.polygon(new float[]{px, px + 8, px, px - 8}, new float[]{py - 8, py, py + 8, py}, 4, Style.card(0.95F));
                        p.polygon(new float[]{px, px + 6, px, px - 6}, new float[]{py - 6, py, py + 6, py}, 4, m.color());
                        AiAtlas.tag(p, m.name() + (m.kind() == AiRoute.Kind.BRIDGE || m.kind() == AiRoute.Kind.BREAK ? " · " + m.size() : ""),
                                px, py + 22);
                    }
                }
            } else {
                int number = 0;
                for (AiRoute.Move m : route.moves) {
                    if (m.node() >= index || m.end() > index) {
                        badge(p, map.sx(route.x(m.node())), map.sy(route.z(m.node())), m, ++number);
                    }
                }
            }
        }

        BlockPos goal = r.goal() != null ? r.goal() : !rough.isEmpty() ? rough.getLast() : path.isEmpty() ? null : path.getLast();
        if (goal != null) {
            float gx = map.sx(goal.getX() + 0.5);
            float gy = map.sy(goal.getZ() + 0.5);
            pin(p, gx, gy);
            JelloAi ai = JelloAi.get();
            com.mentalfrostbyte.jello.ai.api.JobSpec spec = preview ? ai.previewSpec() : ai.status().job();
            if (spec != null) {
                double left = preview ? r.distance() : ai.status().distanceLeft();
                AiAtlas.tag(p, AiAtlas.join(spec.label(), left >= 0 ? AiWords.distance(left) : ""), gx, gy - 46);
            }
        }
    }

    /** A move's badge: its colour, a white edge, its number counted from the next move (1). */
    static void badge(Paint p, float cx, float cy, AiRoute.Move m, int number) {
        p.circle(cx, cy, 9.5F, Style.card());
        p.circle(cx, cy, 8.0F, m.color());
        p.mid(Integer.toString(number), cx, cy, 10, 0xFFFFFFFF, Paint.Weight.MEDIUM, com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas.Align.CENTER);
    }

    /** Waymarks on the map: blue dots along the casing every 7 px and a chevron every 34 px, pointing to the goal. */
    private static void along(Paint p, float[] xs, float[] ys, int n, float x, float y, float w, float h) {
        float carry = 0;
        float sinceChevron = 17;
        for (int i = 1; i < n; i++) {
            float dx = xs[i] - xs[i - 1];
            float dy = ys[i] - ys[i - 1];
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float ux = dx / len;
            float uy = dy / len;
            float t = carry;
            for (; t <= len; t += 7) {
                float px = xs[i - 1] + ux * t;
                float py = ys[i - 1] + uy * t;
                sinceChevron += 7;
                if (px < x - 8 || px > x + w + 8 || py < y - 8 || py > y + h + 8) {
                    continue;
                }

                if (sinceChevron >= 34) {
                    sinceChevron = 0;
                    p.polyline(new float[]{px - ux * 3 - uy * 3.5F, px + ux * 1.5F, px - ux * 3 + uy * 3.5F},
                            new float[]{py - uy * 3 + ux * 3.5F, py + uy * 1.5F, py - uy * 3 - ux * 3.5F}, 3, 2.2F, Style.accent(), 0, 0);
                } else {
                    p.circle(px, py, 2.0F, Style.accent());
                }
            }

            carry = t - len;
        }
    }

    /** Ribbon on the map: the time every 30 s of the trip, from the engine's time per node. */
    private static void times(Paint p, MapPane map, AiRoute route, RouteView r, int index) {
        if (r.detail().isEmpty() || r.detail().size() != route.n) {
            return;
        }

        float from = r.detail().ticksAt(index);
        int last = (int) (from / 600.0F);
        for (int i = index + 1; i < route.n; i++) {
            int step = (int) (r.detail().ticksAt(i) / 600.0F);
            if (step > last) {
                last = step;
                AiAtlas.chip(p, AiWords.clock((long) ((r.detail().ticksAt(i) - from) * 50.0F)), map.sx(route.x(i)), map.sy(route.z(i)) - 14,
                        Style.accent(), Style.onAccent());
            }
        }
    }

    /** Screen points of a path, one every few pixels (a long path has a node every block), ending on its last node. */
    private static float[][] points(MapPane map, List<BlockPos> path) {
        float[] xs = new float[path.size()];
        float[] ys = new float[path.size()];
        int n = 0;
        for (BlockPos b : path) {
            float px = map.sx(b.getX() + 0.5);
            float py = map.sy(b.getZ() + 0.5);
            if (n == 0 || Math.hypot(px - xs[n - 1], py - ys[n - 1]) > 2.0F) {
                xs[n] = px;
                ys[n] = py;
                n++;
            }
        }

        if (n > 1 && !path.isEmpty()) {
            BlockPos last = path.getLast();
            xs[n - 1] = map.sx(last.getX() + 0.5);
            ys[n - 1] = map.sy(last.getZ() + 0.5);
        }

        return new float[][]{java.util.Arrays.copyOf(xs, n), java.util.Arrays.copyOf(ys, n)};
    }

    private static double length(List<BlockPos> path) {
        double total = 0;
        for (int i = 1; i < path.size(); i++) {
            total += Math.sqrt(path.get(i).distSqr(path.get(i - 1)));
        }

        return total;
    }

    /** The rough part: round dots every 9 units along the line, the ones on the pane only. */
    static void dots(Paint p, float[] xs, float[] ys, int n, float x, float y, float w, float h) {
        float carry = 0;
        for (int i = 1; i < n; i++) {
            float dx = xs[i] - xs[i - 1];
            float dy = ys[i] - ys[i - 1];
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float t = carry;
            for (; t <= len; t += 9) {
                float px = xs[i - 1] + dx * t / len;
                float py = ys[i - 1] + dy * t / len;
                if (px > x - 6 && px < x + w + 6 && py > y - 6 && py < y + h + 6) {
                    p.circle(px, py, 3.4F, Style.card(0.95F));
                    p.circle(px, py, 2.3F, Style.accent());
                }
            }

            carry = t - len;
        }
    }

    /** Where the rough part leaves the loaded chunks: a dashed edge across the map, the side past it washed out, a label. */
    private static void boundary(Paint p, MapPane map, BlockPos firstRough, float x, float y, float w, float h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        int r = mc.options.getEffectiveRenderDistance();
        int cx = mc.player.getBlockX() >> 4;
        int cz = mc.player.getBlockZ() >> 4;
        int minX = (cx - r) << 4;
        int maxX = (cx + r + 1) << 4;
        int minZ = (cz - r) << 4;
        int maxZ = (cz + r + 1) << 4;
        int east = firstRough.getX() - maxX;
        int west = minX - firstRough.getX();
        int south = firstRough.getZ() - maxZ;
        int north = minZ - firstRough.getZ();
        int out = Math.max(Math.max(east, west), Math.max(south, north));
        if (out < -2) {
            return; // the rough part starts inside the loaded chunks: no edge to show
        }

        int wash = Ui6Color.withAlpha(0xFFFFFFFF, 0.2F);
        int edge = Ui6Color.withAlpha(0xFFFFFFFF, 0.9F);
        String label = AiAtlas.t("ai.atlas.not_loaded", "Not loaded yet");
        float half = AiAtlas.tagWidth(p, label) / 2;
        float lx;
        float ly;
        if (out == east || out == west) {
            float sx = map.sx(out == east ? maxX : minX);
            float left = out == east ? Math.max(x, sx) : x;
            float right = out == east ? x + w : Math.min(x + w, sx);
            if (right > left) {
                p.rect(left, y, right - left, h, wash);
            }

            p.polyline(new float[]{sx, sx}, new float[]{y, y + h}, 2, 1.6F, edge, 6, 5);
            lx = sx + (out == east ? half + 8 : -half - 8);
            ly = map.sy(firstRough.getZ() + 0.5) + 30;
        } else {
            float sy = map.sy(out == south ? maxZ : minZ);
            float top = out == south ? Math.max(y, sy) : y;
            float bottom = out == south ? y + h : Math.min(y + h, sy);
            if (bottom > top) {
                p.rect(x, top, w, bottom - top, wash);
            }

            p.polyline(new float[]{x, x + w}, new float[]{sy, sy}, 2, 1.6F, edge, 6, 5);
            lx = map.sx(firstRough.getX() + 0.5) + half + 12;
            ly = sy + (out == south ? 20 : -20);
        }

        AiAtlas.tag(p, label, lx, ly);
    }

    /** The goal: a pin standing on the spot. */
    static void pin(Paint p, float cx, float cy) {
        p.shadow(cx - 10, cy - 32, 20, 20, 10, Style.Elevation.CARD);
        p.triangle(cx - 8.6F, cy - 16, cx + 8.6F, cy - 16, cx, cy + 1.5F, Style.card());
        p.circle(cx, cy - 22, 11, Style.card());
        p.triangle(cx - 7, cy - 17, cx + 7, cy - 17, cx, cy - 1, Style.accent());
        p.circle(cx, cy - 22, 9, Style.accent());
        p.circle(cx, cy - 22, 3.4F, Style.card());
    }
}

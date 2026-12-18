package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Jello AI on the Atlas map (boards 16 and 17): the path it plans or walks, solid where it was planned block by block and
 * dotted past the loaded chunks, the edge of those chunks, blocks to break and to place, the goal pin, the player's
 * label, and the Area panel's box.
 */
final class AiAtlasMap {
    private AiAtlasMap() {
    }

    static void draw(Paint p, MapPane map, AtlasScreen screen, float x, float y, float w, float h) {
        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            return;
        }

        if (AiAtlas.current(screen) instanceof AiAreaView area) {
            area.drawBox(p, map, x, y, w, h);
        }

        RouteView preview = ai.previewRoute();
        AiStatus status = ai.status();
        boolean previewing = here(preview, screen);
        if (previewing) {
            route(p, map, preview, true, x, y, w, h);
        } else if (status.active() && here(ai.route(), screen)) {
            route(p, map, ai.route(), false, x, y, w, h);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && screen.dim.equals(screen.playerDim())) {
            float px = map.sx(mc.player.getX());
            float py = map.sy(mc.player.getZ());
            if (status.active()) {
                AiAtlas.tag(p, AiAtlas.t("ai.atlas.you_doing", "You · {0}", AiWords.phase(status).toLowerCase(Locale.ROOT)), px, py + 26);
            } else if (previewing) {
                AiAtlas.tag(p, AiAtlas.t("ai.atlas.you", "You"), px, py - 26);
            }
        }
    }

    private static boolean here(RouteView route, AtlasScreen screen) {
        return route.state() != RouteView.State.NONE && (route.dimension() == null || route.dimension().equals(screen.dim));
    }

    private static void route(Paint p, MapPane map, RouteView r, boolean preview, float x, float y, float w, float h) {
        List<BlockPos> path = r.path();
        int index = preview || path.isEmpty() ? 0 : Math.max(0, Math.min(r.index(), path.size() - 1));
        if (index > 0) {
            float[][] walked = points(map, path.subList(0, index + 1));
            int n = walked[0].length;
            p.polyline(walked[0], walked[1], n, 6, Style.card(0.6F), 0, 0);
            p.polyline(walked[0], walked[1], n, 4, Style.accentMuted(), 0, 0);
        }

        float[][] ahead = points(map, path.subList(index, path.size()));
        int n = ahead[0].length;
        if (n >= 2) {
            p.polyline(ahead[0], ahead[1], n, 11, Style.accent(0.24F), 0, 0);
            p.polyline(ahead[0], ahead[1], n, 7, Style.card(0.95F), 0, 0);
            p.polyline(ahead[0], ahead[1], n, 4.5F, Style.accent(), 0, 0);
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
            if (preview && r.etaTicks() > 0 && path.size() >= 2) {
                // the time the block-by-block part takes, on its middle
                double planned = length(path);
                double total = planned + length(dotted);
                BlockPos mid = path.get(path.size() / 2);
                AiAtlas.chip(p, AiWords.eta(r.etaTicks() * planned / total), map.sx(mid.getX() + 0.5), map.sy(mid.getZ() + 0.5) - 17,
                        Style.accent(), Style.onAccent());
            }
        }

        marks(p, map, r.toPlace(), false);
        marks(p, map, r.toBreak(), true);
        if (r.toPlace().size() >= 3) {
            double sx = 0;
            double sz = 0;
            for (BlockPos b : r.toPlace()) {
                sx += b.getX() + 0.5;
                sz += b.getZ() + 0.5;
            }

            int count = r.toPlace().size();
            AiAtlas.tag(p, AiAtlas.t("ai.atlas.bridge", "Bridge"), map.sx(sx / count), map.sy(sz / count) + 24);
        }

        BlockPos goal = r.goal() != null ? r.goal() : !rough.isEmpty() ? rough.getLast() : path.isEmpty() ? null : path.getLast();
        if (goal != null) {
            pin(p, map.sx(goal.getX() + 0.5), map.sy(goal.getZ() + 0.5));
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

    /** Red diamonds for blocks to break, green squares for blocks to place, one every few pixels. */
    private static void marks(Paint p, MapPane map, List<BlockPos> blocks, boolean breaking) {
        List<float[]> drawn = new ArrayList<>();
        for (BlockPos b : blocks) {
            float px = map.sx(b.getX() + 0.5);
            float py = map.sy(b.getZ() + 0.5);
            boolean near = false;
            for (float[] d : drawn) {
                if (Math.hypot(d[0] - px, d[1] - py) < 7) {
                    near = true;
                    break;
                }
            }

            if (near) {
                continue;
            }

            drawn.add(new float[]{px, py});
            if (breaking) {
                p.polygon(new float[]{px, px + 7, px, px - 7}, new float[]{py - 7, py, py + 7, py}, 4, Style.card(0.95F));
                p.polygon(new float[]{px, px + 5, px, px - 5}, new float[]{py - 5, py, py + 5, py}, 4, Style.danger());
            } else {
                p.round(px - 5.5F, py - 5.5F, 11, 11, 2, Style.card(0.95F));
                p.round(px - 4, py - 4, 8, 8, 1.5F, Style.success());
            }
        }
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

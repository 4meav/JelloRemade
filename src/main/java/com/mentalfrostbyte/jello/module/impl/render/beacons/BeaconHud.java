package com.mentalfrostbyte.jello.module.impl.render.beacons;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;

import java.util.Arrays;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The screen half of {@link Beacons}, under the vanilla HUD ({@code EventRender2DCustom}), from the anchors
 * {@link BeaconWorld} projected this frame:
 * <ul>
 *   <li><b>Tags:</b> a dark glass pill with the colour dot, name and distance at each beam's anchor, 18% smaller by
 *   512 blocks. Nearer tags keep their place; a farther tag that would overlap one moves up above it. With "Fade far
 *   tags" they fade out from 40% of "Max distance" to it.</li>
 *   <li><b>Card:</b> the white card beside the beam you look at (its tag gives way to it): name, coordinates,
 *   distance and a walking estimate, then "Go here ⏎" and "Hide beam". Tags it would cover move up above it.</li>
 *   <li><b>Edge arrows</b> ("Edge arrows"): beams whose anchor is off screen get a pill at the screen edge, its chevron
 *   pointing toward the waypoint, nudged along the edge clear of the others.</li>
 * </ul>
 * Buffers are reused and labels cached in {@link Beam}, so a frame allocates nothing here.
 */
final class BeaconHud {
    private static final float TAG_H = 20.0F;
    private static final float PAD = 8.0F;
    private static final float DOT = 6.0F;
    private static final float GAP = 5.0F;
    private static final float SPACE = 4.0F;
    private static final float NAME_MAX = 150.0F;
    private static final float EDGE = 10.0F;
    /** Bottom edge arrows stay above the hotbar. */
    private static final float EDGE_BOTTOM = 56.0F;
    private static final float CARD_W = 232.0F;
    private static final float CARD_H = 120.0F;
    private static final int GLASS = 0xFF24262A;
    private static final int INK = 0xFFFFFFFF;

    private static int[] order = new int[16];
    private static float[] placedX = new float[32];
    private static float[] placedY = new float[32];
    private static float[] placedW = new float[32];
    private static float[] placedH = new float[32];
    private static int placed;
    private static float cardX;
    private static float cardY;

    private BeaconHud() {
    }

    static void draw(Beacons module) {
        module.tagsShown = 0;
        module.arrowsShown = 0;
        if (!BeaconWorld.frameReady) {
            return;
        }
        BeaconWorld.frameReady = false;
        int n = module.count;
        if (order.length < n) {
            order = new int[n * 2];
        }
        if (placedX.length < n * 2) {
            placedX = Arrays.copyOf(placedX, n * 4);
            placedY = Arrays.copyOf(placedY, n * 4);
            placedW = Arrays.copyOf(placedW, n * 4);
            placedH = Arrays.copyOf(placedH, n * 4);
        }
        sortByDistance(module.beams, n);
        placed = 0;
        Beam card = module.cardAlpha > 0.0F ? module.cardBeam : null;
        if (card != null) {
            // the card is in the way first: tags it would cover move up above it
            cardRect(module, card);
            place(cardX, cardY, CARD_W, CARD_H);
        }
        float max = module.maxDistance();
        boolean fadeFar = module.fadeFarTags();

        for (int k = 0; k < n; k++) {
            Beam beam = module.beams[order[k]];
            beam.tagShown = false;
            beam.arrowShown = false;
            if (beam.alpha < 0.05F || !beam.onScreen || (beam == card && module.cardAlpha > 0.3F)) {
                continue;
            }
            float a = beam.alpha * (fadeFar ? 1.0F - smoothstep(max * 0.4F, max, (float) beam.dist) : 1.0F);
            if (a < 0.03F) {
                continue;
            }
            float s = 1.0F - 0.18F * clamp01(((float) beam.dist - 32.0F) / 480.0F);
            String name = beam.waypoint.name();
            String distance = beam.tagDistance();
            float w = pillWidth(name, distance, DOT) * s, h = TAG_H * s;
            float x = beam.sx - w / 2.0F;
            float y = nudgeUp(x, beam.sy - h / 2.0F, w, h);
            place(x, y, w, h);
            pill(x, y, s, name, distance, beam.color(), a, -1.0F);
            beam.tagShown = true;
            module.tagsShown++;
        }

        if (module.edgeArrows()) {
            for (int k = 0; k < n; k++) {
                Beam beam = module.beams[order[k]];
                if (beam.alpha >= 0.05F && !beam.onScreen) {
                    edgeArrow(beam);
                    beam.arrowShown = true;
                    module.arrowsShown++;
                }
            }
        }

        if (card != null) {
            card(module, card);
        }
    }

    // ---- tags and arrows ----

    private static float pillWidth(String name, String distance, float lead) {
        return PAD + lead + GAP + Math.min(NAME_MAX, UxRender.width(UxRender.LIGHT14, name)) + SPACE
                + UxRender.width(UxRender.LIGHT14, distance) + PAD;
    }

    /**
     * A glass pill at (x, y), scaled {@code s}: a colour dot, or with {@code chevronDegrees} >= 0 a chevron turned that
     * way (0 = right, clockwise), then the name and the distance.
     */
    private static void pill(float x, float y, float s, String name, String distance, int color, float a, float chevronDegrees) {
        boolean chevron = chevronDegrees >= 0.0F;
        float lead = chevron ? 10.0F : DOT;
        float w = pillWidth(name, distance, lead), h = TAG_H;
        float nameW = Math.min(NAME_MAX, UxRender.width(UxRender.LIGHT14, name));
        float ty = h / 2.0F - UxRender.height(UxRender.LIGHT14) / 2.0F;
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0.0F);
        GL11.glScalef(s, s, 1.0F);
        UxRender.round(0.0F, 0.0F, w, h, h / 2.0F, alpha(GLASS, 0.62F * a));
        UxRender.roundStroke(0.0F, 0.0F, w, h, h / 2.0F, 1.0F, alpha(INK, 0.1F * a));
        if (chevron) {
            GL11.glPushMatrix();
            GL11.glTranslatef(PAD + lead / 2.0F, h / 2.0F, 0.0F);
            GL11.glRotatef(chevronDegrees, 0.0F, 0.0F, 1.0F);
            UxIcons.CHEVRON_RIGHT.draw(0.0F, 0.0F, 11.0F, alpha(color, a));
            GL11.glPopMatrix();
        } else {
            UxRender.circle(PAD + DOT / 2.0F, h / 2.0F, 3.2F, alpha(color, a));
        }
        float tx = PAD + lead + GAP;
        UxRender.textFit(UxRender.LIGHT14, tx, ty, name, (int) NAME_MAX, alpha(INK, 0.95F * a));
        UxRender.text(UxRender.LIGHT14, tx + nameW + SPACE, ty, distance, alpha(INK, 0.6F * a));
        GL11.glPopMatrix();
    }

    /** The pill for an off-screen beam, where the line from the screen centre toward it meets the edge. */
    private static void edgeArrow(Beam beam) {
        float sw = BeaconWorld.screenW, sh = BeaconWorld.screenH;
        float len = (float) Math.hypot(beam.dirX, beam.dirY);
        float dx = len < 1.0E-5F ? 0.0F : beam.dirX / len, dy = len < 1.0E-5F ? 1.0F : beam.dirY / len;
        float cx = sw / 2.0F, cy = sh / 2.0F;
        float tx = Math.abs(dx) > 1.0E-5F ? (cx - EDGE) / Math.abs(dx) : Float.MAX_VALUE;
        float ty = Math.abs(dy) > 1.0E-5F ? (cy - EDGE) / Math.abs(dy) : Float.MAX_VALUE;
        boolean side = tx <= ty;
        float t = Math.min(tx, ty);
        String name = beam.waypoint.name();
        String distance = beam.tagDistance();
        float w = pillWidth(name, distance, 10.0F), h = TAG_H;
        float x, y;
        if (side) {
            x = dx > 0 ? sw - EDGE - w : EDGE;
            y = clamp(cy + dy * t - h / 2.0F, EDGE, sh - EDGE_BOTTOM - h);
        } else {
            x = clamp(cx + dx * t - w / 2.0F, EDGE, sw - EDGE - w);
            y = dy > 0 ? sh - EDGE_BOTTOM - h : EDGE;
        }
        // nudge along the edge: down a side, right along the top or bottom
        for (int guard = 0; guard <= placed; guard++) {
            int hit = overlap(x, y, w, h);
            if (hit < 0) {
                break;
            }
            if (side) {
                y = placedY[hit] + placedH[hit] + 3.0F;
            } else {
                x = placedX[hit] + placedW[hit] + 3.0F;
            }
        }
        place(x, y, w, h);
        float degrees = (float) Math.toDegrees(Math.atan2(dy, dx));
        pill(x, y, 1.0F, name, distance, beam.color(), beam.alpha, degrees < 0.0F ? degrees + 360.0F : degrees);
    }

    /** Moves a tag up above every placed tag it would overlap. */
    private static float nudgeUp(float x, float y, float w, float h) {
        for (int guard = 0; guard <= placed; guard++) {
            int hit = overlap(x, y, w, h);
            if (hit < 0) {
                break;
            }
            y = placedY[hit] - h - 3.0F;
        }
        return y;
    }

    /** The first placed rectangle within 2 units of this one, or -1. */
    private static int overlap(float x, float y, float w, float h) {
        for (int j = 0; j < placed; j++) {
            if (x < placedX[j] + placedW[j] + 2.0F && x + w + 2.0F > placedX[j]
                    && y < placedY[j] + placedH[j] + 2.0F && y + h + 2.0F > placedY[j]) {
                return j;
            }
        }
        return -1;
    }

    private static void place(float x, float y, float w, float h) {
        placedX[placed] = x;
        placedY[placed] = y;
        placedW[placed] = w;
        placedH[placed] = h;
        placed++;
    }

    // ---- card ----

    /** Where the card goes: beside the beam (right of it, or left near the screen edge), just above the crosshair. */
    private static void cardRect(Beacons module, Beam beam) {
        float sw = BeaconWorld.screenW, sh = BeaconWorld.screenH;
        float anchor = beam.onScreen ? beam.sx : sw / 2.0F;
        float x = anchor + 26.0F;
        if (x + CARD_W > sw - EDGE) {
            x = anchor - 26.0F - CARD_W;
        }
        cardX = clamp(x, EDGE, sw - EDGE - CARD_W);
        cardY = clamp(sh / 2.0F - 22.0F, EDGE, sh - EDGE - CARD_H);
    }

    /** The look card at {@link #cardRect}, rising a little as it fades in. */
    private static void card(Beacons module, Beam beam) {
        float a = module.cardAlpha;
        float x = cardX;
        float y = cardY + (1.0F - a) * 6.0F;
        float lh = UxRender.height(UxRender.LIGHT14);

        UxRender.panel(x, y, CARD_W, CARD_H, 10.0F, a);
        UxRender.circle(x + 20.0F, y + 22.0F, 4.5F, alpha(beam.color(), a));
        UxRender.textFit(UxRender.LIGHT20, x + 32.0F, y + 22.0F - UxRender.height(UxRender.LIGHT20) / 2.0F, beam.waypoint.name(),
                (int) (CARD_W - 48.0F), alpha(UxRender.TEXT, a));
        UxRender.text(UxRender.LIGHT14, x + 16.0F, y + 37.0F, beam.coords(), alpha(UxRender.TEXT, 0.5F * a));
        UxRender.text(UxRender.LIGHT14, x + 16.0F, y + 58.0F, beam.distance(), alpha(UxRender.TEXT, 0.85F * a));
        String travel = beam.travel();
        UxRender.text(UxRender.LIGHT14, x + CARD_W - 16.0F - UxRender.width(UxRender.LIGHT14, travel), y + 58.0F, travel,
                alpha(UxRender.TEXT, 0.5F * a));
        UxRender.hairline(x + 14.0F, y + 83.0F, CARD_W - 28.0F, alpha(0xFF000000, 0.08F * a));

        float row = y + 92.0F;
        String message = module.message();
        if (message != null) {
            UxRender.textFit(UxRender.LIGHT14, x + 16.0F, row, message, (int) (CARD_W - 32.0F),
                    alpha(module.messageError ? UxRender.RED : UxRender.ACCENT, a));
            return;
        }
        String go = Beacons.goLabel(beam.waypoint);
        float goW = UxRender.width(UxRender.LIGHT14, go);
        UxRender.text(UxRender.LIGHT14, x + 16.0F, row, go, alpha(UxRender.ACCENT, a));
        UxIcons.RETURN.draw(x + 16.0F + goW + 9.0F, row + lh / 2.0F, 11.0F, alpha(UxRender.ACCENT, a));
        // "Hide beam", then its key (Backspace or Delete) as a small keycap
        String key = JelloText.t("modtext.beacons.keyDel", "Del");
        float keyW = UxRender.width(UxRender.LIGHT12, key) + 8.0F, keyH = UxRender.height(UxRender.LIGHT12) + 2.0F;
        float keyX = x + CARD_W - 16.0F - keyW, keyY = row + lh / 2.0F - keyH / 2.0F;
        UxRender.roundStroke(keyX, keyY, keyW, keyH, 3.0F, 1.0F, alpha(UxRender.TEXT, 0.25F * a));
        UxRender.text(UxRender.LIGHT12, keyX + 4.0F, keyY + 1.0F, key, alpha(UxRender.TEXT, 0.45F * a));
        String hide = JelloText.t("modtext.beacons.hideBeam", "Hide beam");
        UxRender.text(UxRender.LIGHT14, keyX - 6.0F - UxRender.width(UxRender.LIGHT14, hide), row, hide, alpha(UxRender.TEXT, 0.5F * a));
    }

    // ---- helpers ----

    /** Insertion sort of {@code order[0..n)} by distance, nearest first (a handful of beams; no allocation). */
    private static void sortByDistance(Beam[] beams, int n) {
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        for (int i = 1; i < n; i++) {
            int index = order[i];
            double dist = beams[index].dist;
            int j = i - 1;
            while (j >= 0 && beams[order[j]].dist > dist) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = index;
        }
    }

    private static float clamp(float value, float min, float max) {
        return max < min ? min : Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0F - 2.0F * t);
    }
}

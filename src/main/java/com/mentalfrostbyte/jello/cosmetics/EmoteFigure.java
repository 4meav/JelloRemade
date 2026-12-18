package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An emote drawn flat, as a stick figure seen from the front in the emote's own pose (the Wardrobe's emote tiles and
 * the wheel's centre). Joints come from the same {@link EmotePose} the player model is bent with.
 */
final class EmoteFigure {
    private static final EmotePose POSE = new EmotePose();
    private static final Quaternionf Q = new Quaternionf();

    private EmoteFigure() {
    }

    /** What the figure is drawn with: round-capped lines and dots. */
    interface Pen {
        void line(float x0, float y0, float x1, float y1, float width, int color);

        void dot(float cx, float cy, float radius, int color);
    }

    /** The UX kit's pen (the emote wheel). */
    private static final Pen UX = new Pen() {
        @Override
        public void line(float x0, float y0, float x1, float y1, float width, int color) {
            UxRender.line(x0, y0, x1, y1, width, color, true);
        }

        @Override
        public void dot(float cx, float cy, float radius, int color) {
            UxRender.circle(cx, cy, radius, color);
        }
    };

    /** The figure {@code t} seconds into {@code emote}, centred on (cx, cy), about {@code size} tall. */
    static void draw(Emote emote, float t, float cx, float cy, float size, int color) {
        draw(UX, emote, t, cx, cy, size, color);
    }

    /** The same, with {@code pen} (a UI 6 canvas, for the Wardrobe). */
    static void draw(Pen pen, Emote emote, float t, float cx, float cy, float size, int color) {
        emote.frame(POSE, t);
        // The model runs from y -8 (top of the head) to 24 (the feet); 36 leaves room for raised arms.
        float k = size / 36.0F;
        float originY = cy - 8.0F * k;
        float bend = POSE.bend();
        float lift = POSE.lift();
        float spin = POSE.spin();

        float[] body = rot(EmotePose.BODY, 0.0F, 0.0F, 0.0F);
        body[0] += bend;
        Vector3f neck = new Vector3f(0.0F, 12.0F - 12.0F * (float) Math.cos(bend), -12.0F * (float) Math.sin(bend));
        Vector3f hip = add(neck, turn(body, 0.0F, 12.0F, 0.0F));
        float[] head = rot(EmotePose.HEAD, 0.0F, 0.0F, 0.0F);
        head[0] += bend * 0.6F;
        Vector3f headCentre = add(neck, turn(head, 0.0F, -4.2F, 0.0F));

        float width = Math.max(1.2F, 2.6F * k);
        // Legs.
        for (int side = -1; side <= 1; side += 2) {
            int part = side < 0 ? EmotePose.RIGHT_LEG : EmotePose.LEFT_LEG;
            float[] leg = rot(part, 0.0F, 0.0F, 0.0F);
            Vector3f top = add(hip, new Vector3f(side * 1.9F, 0.0F, 0.0F));
            Vector3f foot = add(top, turn(leg, 0.0F, 12.0F, 0.0F));
            line(pen, top, foot, cx, originY, k, lift, spin, width, color);
        }
        // Body.
        line(pen, neck, hip, cx, originY, k, lift, spin, width, color);
        // Arms from the shoulders.
        for (int side = -1; side <= 1; side += 2) {
            int part = side < 0 ? EmotePose.RIGHT_ARM : EmotePose.LEFT_ARM;
            float[] arm = rot(part, 0.0F, 0.0F, side * 0.08F);
            arm[0] += bend;
            Vector3f shoulder = add(neck, turn(body, side * 4.4F, 1.4F, 0.0F));
            Vector3f hand = add(shoulder, turn(arm, 0.0F, 10.0F, 0.0F));
            line(pen, shoulder, hand, cx, originY, k, lift, spin, width, color);
        }
        // Head.
        float[] h = project(headCentre, cx, originY, k, lift, spin);
        pen.dot(h[0], h[1], 3.9F * k, color);
    }

    private static float[] rot(int part, float x, float y, float z) {
        if (!POSE.isSet(part)) {
            return new float[]{x, y, z};
        }
        return new float[]{POSE.rot(part, 0), POSE.rot(part, 1), POSE.rot(part, 2)};
    }

    private static Vector3f turn(float[] rotation, float x, float y, float z) {
        return Q.rotationZYX(rotation[2], rotation[1], rotation[0]).transform(new Vector3f(x, y, z));
    }

    private static Vector3f add(Vector3f a, Vector3f b) {
        return new Vector3f(a).add(b);
    }

    /** Model point to screen: the figure faces the viewer, so model x is screen x and model y screen y. */
    private static float[] project(Vector3f p, float cx, float originY, float k, float lift, float spin) {
        float cos = (float) Math.cos(spin);
        float sin = (float) Math.sin(spin);
        float x = p.x * cos + p.z * sin;
        return new float[]{cx + x * k, originY + (p.y + lift) * k};
    }

    private static void line(Pen pen, Vector3f a, Vector3f b, float cx, float originY, float k, float lift, float spin, float width, int color) {
        float[] p = project(a, cx, originY, k, lift, spin);
        float[] q = project(b, cx, originY, k, lift, spin);
        pen.line(p[0], p[1], q[0], q[1], width, color);
    }
}

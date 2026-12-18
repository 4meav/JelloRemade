package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.JelloHudElement;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The E1 Profile card (round 2 board {@code r2-f5-e1-card}): Elytra Autopilot's trip on the HUD while it flies. The
 * state in its colour, the target with distance and time left, the side view of the course ahead
 * ({@link FlightCardProfile}), rockets, elytra time and height, and one status line ({@link FlightCardText}). In the
 * Jello 5 look in both styles, as the Jello AI card: frosted dark glass, square corners, Helvetica light. Sits in the
 * left column under the TabGUI until moved in the HUD editor (id {@code jello.elytra-card}).
 */
final class FlightCard extends JelloHudElement implements HudColumn.Member {
    static final float W = 380.0F;
    static final float H = 208.0F;
    private static final float PAD = 16.0F;
    /** The profile's box. */
    private static final float PX = PAD;
    private static final float PY = 80.0F;
    private static final float PW = W - PAD * 2.0F;
    private static final float PH = 63.0F;
    /** Rows by their baseline. */
    private static final float GOAL_BASE = 64.0F;
    private static final float FOOT_BASE = 169.0F;
    private static final float STATUS_BASE = 193.0F;
    /** Numbers and words refresh this often; the profile only when it changes. */
    private static final long TEXT_MS = 250L;

    private static final HudUx.Font SMALL = HudUx.LIGHT14;
    private static final HudUx.Font LABEL = HudUx.LIGHT20;
    /** The distance: drawn only, never measured for a line height. */
    private static final HudUx.Font BIG = new HudUx.Font(30);
    private static final GlassStyle GLASS = new GlassStyle(0xFF161618, 0.55F, 1.0F, 0.0F, 0.0F, null, false);
    private static final int WHITE = 0xFFFFFFFF;
    private static final int SOFT = 0xBFFFFFFF;
    private static final int DIM = 0x99FFFFFF;
    private static final int GROUND = 0xFF42403E;
    private static final int GOAL = 0xFFB48CFF;
    private static final int FLAG = 0xFF72C95C;

    private final ElytraAutopilot owner;
    private ItemStack elytra;
    private ItemStack rocket;

    /** What the card shows, kept for {@link #TEXT_MS}. */
    private Shown shown;
    private long shownAt;
    /** The profile's shape and what it was made from. */
    private FlightCardProfile.Shape shape;
    private Object shapeKey;

    FlightCard(ElytraAutopilot owner) {
        super(owner, "jello.elytra-card", JelloText.t("elytra.card.name", "Elytra Autopilot"), 800L);
        this.owner = owner;
    }

    @Override
    public Anchor defaultAnchor() {
        return HudColumn.Member.super.defaultAnchor();
    }

    @Override
    public int defaultOffsetX() {
        return HudColumn.Member.super.defaultOffsetX();
    }

    @Override
    public int defaultOffsetY() {
        return HudColumn.Member.super.defaultOffsetY();
    }

    @Override
    protected float designWidth() {
        return W;
    }

    @Override
    protected float designHeight() {
        return H;
    }

    @Override
    protected boolean relevant(float partialTicks) {
        return this.owner.view().flying();
    }

    /** The card's words and numbers at one moment. */
    private record Shown(FlightCardText.State state, String label, String distance, String eta, String rockets,
                         boolean rocketsShort, String elytra, float elytraLeft, float elytraNeed, boolean elytraShort,
                         String height, String status, int statusColor) {
    }

    @Override
    protected void draw(float alpha, boolean preview, float partialTicks) {
        LocalPlayer player = Minecraft.getInstance().player;
        FlightView v = preview || player == null ? sample() : this.owner.view();
        if (!v.flying()) {
            // fading out after the trip: keep what was last shown
            if (this.shown == null) {
                return;
            }
        } else {
            double x = preview || player == null ? 0.0 : player.getX();
            double y = preview || player == null ? 186.0 : player.getY();
            double z = preview || player == null ? 0.0 : player.getZ();
            long now = System.currentTimeMillis();
            if (this.shown == null || preview || now - this.shownAt >= TEXT_MS) {
                this.shown = shown(v, x, y, z);
                this.shownAt = now;
            }
            Object key = List.of(v.profile(), v.cruiseY(), Objects.toString(v.landing()), v.phase(), v.targetX(), v.targetZ(),
                    (int) Math.floor(y / 2.0));
            if (this.shape == null || !key.equals(this.shapeKey)) {
                this.shape = FlightCardProfile.of(v, y, PX, PY, PW, PH);
                this.shapeKey = key;
            }
        }
        if (this.elytra == null) {
            this.elytra = new ItemStack(Items.ELYTRA);
            this.rocket = new ItemStack(Items.FIREWORK_ROCKET);
        }

        Ui6Canvas c = HudUx.canvas();
        Shown s = this.shown;
        c.push();
        c.opacity(alpha);
        backdrop(c, 0.0F, 0.0F, W, H);

        // header: icon, name, the state in its colour
        HudUx.item(this.elytra, PAD, 13.0F, 14.0F);
        HudUx.text(SMALL, PAD + 22.0F, 13.0F, JelloText.t("elytra.card.name", "Elytra Autopilot"), SOFT);
        HudUx.text(SMALL, W - PAD - HudUx.width(SMALL, s.state().word()), 13.0F, s.state().word(), s.state().tone().argb);

        // target, distance, time
        float etaX = W - PAD - HudUx.tabularWidth(SMALL, s.eta());
        float mX = etaX - 18.0F - HudUx.width(SMALL, "m");
        float distanceX = mX - 6.0F - HudUx.tabularWidth(BIG, s.distance());
        HudUx.tabular(SMALL, etaX, top(SMALL, GOAL_BASE), s.eta(), SOFT);
        HudUx.text(SMALL, mX, top(SMALL, GOAL_BASE), "m", DIM);
        HudUx.tabular(BIG, distanceX, top(BIG, GOAL_BASE), s.distance(), WHITE);
        HudUx.circle(PAD + 4.5F, GOAL_BASE - 6.5F, 4.5F, GOAL);
        HudUx.textFit(LABEL, PAD + 18.0F, top(LABEL, GOAL_BASE), s.label(), (int) (distanceX - PAD - 30.0F), WHITE);

        this.profile(this.shape, s.state().tone());

        // rockets, elytra, height
        int rocketColor = s.rocketsShort() ? FlightCardText.Tone.AMBER.argb : WHITE;
        HudUx.item(this.rocket, PAD, FOOT_BASE - 12.0F, 14.0F);
        split(PAD + 20.0F, FOOT_BASE, s.rockets(), rocketColor, s.rocketsShort() ? rocketColor : DIM);

        float barX = 148.0F;
        float barW = 54.0F;
        int elytraColor = s.elytraShort() ? FlightCardText.Tone.CORAL.argb : WHITE;
        HudUx.item(this.elytra, barX - 20.0F, FOOT_BASE - 12.0F, 14.0F);
        HudUx.rect(barX, FOOT_BASE - 7.0F, barW, 4.0F, 0x33FFFFFF);
        HudUx.rect(barX, FOOT_BASE - 7.0F, barW * s.elytraLeft(), 4.0F, elytraColor);
        if (s.elytraNeed() > 0.0F) {
            HudUx.rect(barX + barW * s.elytraNeed() - 0.75F, FOOT_BASE - 10.5F, 1.5F, 11.0F, elytraColor);
        }
        HudUx.tabular(SMALL, barX + barW + 6.0F, top(SMALL, FOOT_BASE), s.elytra(), elytraColor);

        float heightW = width(s.height());
        float heightX = W - PAD - heightW;
        HudUx.convex(new float[]{heightX - 15.0F, FOOT_BASE - 1.0F, heightX - 10.0F, FOOT_BASE - 10.0F, heightX - 5.0F, FOOT_BASE - 1.0F}, WHITE);
        split(heightX, FOOT_BASE, s.height(), WHITE, DIM);

        HudUx.textFit(SMALL, PAD, top(SMALL, STATUS_BASE), s.status(), (int) (W - PAD * 2.0F), s.statusColor());
        c.pop();
    }

    /** The frosted dark panel of the Jello AI card. */
    private static void backdrop(Ui6Canvas c, float x, float y, float w, float h) {
        HudLook.softShadow(c, x, y, w, h, 10.0F, 0.6F);
        if (GuiManager.get().getHqIngameBlur()) {
            c.glass(x, y, w, h, 0.0F, GLASS);
        } else {
            c.rect(x, y, w, h, 0xC8161618);
        }
    }

    /** The side view: ground, the unloaded part hatched, the planned line, the landing spot, the target and you. */
    private void profile(FlightCardProfile.Shape p, FlightCardText.Tone tone) {
        Ui6Canvas c = HudUx.canvas();
        float bottom = PY + PH;
        int n = p.columns();
        float half = n > 1 ? (p.columnX()[1] - p.columnX()[0]) / 2.0F : 4.0F;

        // ground: a block under each pair of loaded columns, its slope on top
        for (int i = 0; i < n; i++) {
            if (p.kinds()[i] != FlightCardProfile.Kind.GROUND) {
                continue;
            }
            float x0 = p.columnX()[i];
            float t0 = p.groundTop()[i];
            boolean next = i + 1 < n && p.kinds()[i + 1] == FlightCardProfile.Kind.GROUND;
            if (!next) {
                // a lone or last column: a step half a column wide on each side
                boolean before = i > 0 && p.kinds()[i - 1] == FlightCardProfile.Kind.GROUND;
                float from = before ? x0 : Math.max(PX, x0 - half);
                c.rect(from, t0, Math.min(PX + PW, x0 + half) - from, bottom - t0, GROUND);
                continue;
            }
            float x1 = p.columnX()[i + 1];
            float t1 = p.groundTop()[i + 1];
            float low = Math.max(t0, t1);
            // a little over the next column, so no seam shows between them
            c.rect(x0 - 0.4F, low, x1 - x0 + 0.8F, bottom - low, GROUND);
            if (Math.abs(t1 - t0) > 0.05F) {
                c.triangle(x0, t0, x1, t1, t0 < t1 ? x0 : x1, low, 0.3F, GROUND);
            }
        }

        // the unloaded part: hatched up to two thirds of the box
        if (!Float.isNaN(p.edgeX())) {
            float from = p.edgeX();
            float to = PX + PW;
            float hatchTop = PY + PH * 0.4F;
            HudUx.clip(from, hatchTop, to - from, bottom - hatchTop);
            c.rect(from, hatchTop, to - from, bottom - hatchTop, 0x0AFFFFFF);
            for (float hx = from - PH; hx < to; hx += 7.0F) {
                c.line(hx, bottom, hx + (bottom - hatchTop), hatchTop, 1.0F, 0x1FFFFFFF);
            }
            HudUx.unclip();
            c.polyline(new float[]{from, PY - 2.0F, from, bottom}, 1.0F, 3.0F, 3.0F, 0x59FFFFFF);
            String notLoaded = JelloText.t("elytra.card.notLoaded", "not loaded");
            float labelW = HudUx.width(HudUx.LIGHT12, notLoaded);
            // right of the edge as on the board, or left of it when there is no room
            float labelX = from + 4.0F + labelW <= PX + PW ? from + 4.0F : from - 4.0F - labelW;
            HudUx.text(HudUx.LIGHT12, labelX, PY - 6.0F, notLoaded, DIM);
        }

        // the planned line: glowing to the loaded edge, dashed past it
        int blue = FlightCardText.Tone.BLUE.argb;
        float[][] parts = splitAt(p.line(), p.edgeX());
        if (parts[0].length >= 4) {
            c.polyline(parts[0], 7.0F, 0.0F, 0.0F, HudLook.alpha(blue, 0.18F));
            c.polyline(parts[0], 2.2F, 0.0F, 0.0F, blue);
        }
        if (parts[1].length >= 4) {
            c.polyline(parts[1], 2.0F, 5.0F, 4.0F, HudLook.alpha(blue, 0.8F));
        }

        // the landing spot: a ring seen from the side, filled once it is sure
        if (!Float.isNaN(p.landingX())) {
            FlightView v = this.lastView();
            int ring = v != null && FlightCardText.landingNow(v) ? FlightCardText.Tone.CORAL.argb
                    : v != null && v.landing() != null && v.landing().water() ? blue : FlightCardText.Tone.MINT.argb;
            float lx = p.landingX();
            float ly = p.landingY() - 1.0F;
            c.polyline(ellipse(lx, ly, 7.5F, 2.8F), 1.6F, 0.0F, 0.0F, ring);
            if (v == null || v.landing() == null || !v.landing().provisional()) {
                HudUx.circle(lx, ly, 2.2F, ring);
            }
        }

        // the target's flag
        if (!Float.isNaN(p.flagX())) {
            float fx = p.flagX();
            float fy = p.flagY();
            HudUx.line(fx, fy, fx, fy - 14.0F, 1.2F, 0xE6FFFFFF, false);
            HudUx.convex(new float[]{fx + 0.6F, fy - 14.0F, fx + 9.0F, fy - 10.5F, fx + 0.6F, fy - 7.0F}, FLAG);
        }

        // you
        HudUx.circle(p.youX(), p.youY(), 5.5F, WHITE);
        HudUx.circle(p.youX(), p.youY(), 3.6F, tone.argb);
    }

    /** The live view (null in the editor's preview). */
    private FlightView lastView() {
        FlightView v = this.owner.view();
        return v.flying() ? v : null;
    }

    private Shown shown(FlightView v, double x, double y, double z) {
        FlightCardText.State state = FlightCardText.state(v);
        FlightCardText.Tone statusTone = FlightCardText.statusTone(v);
        float scale = Math.max(432.0F, Math.max(v.elytraSeconds(), v.elytraSecondsNeeded()));
        int ground = v.profile().ground().isEmpty() ? FlightView.UNKNOWN : v.profile().ground().get(0);
        return new Shown(state, v.label(), FlightCardText.distance(FlightCardText.shownDistance(v, x, z)), FlightCardText.eta(v),
                FlightCardText.rockets(v.rockets(), v.rocketsKept()), FlightCardText.rocketsShort(v),
                FlightCardText.clock(v.elytraSeconds()), Math.min(1.0F, v.elytraSeconds() / scale),
                Math.min(1.0F, v.elytraSecondsNeeded() / scale), FlightCardText.elytraShort(v), FlightCardText.height(y, ground),
                FlightCardText.status(v), statusTone == FlightCardText.Tone.BLUE ? SOFT : statusTone.argb);
    }

    /** The HUD editor's sample: cruising home over hills, as on the board. */
    static FlightView sample() {
        List<Integer> ground = List.of(134, 132, 126, 121, 125, 131, 135, 132, 128, 126, 132, 140, 146, 142, 134, 127, 125,
                128, 132, 130, 126, 122, 120, 123, 121, 118, 116, 114, 113, 112, 112, 111, 111);
        FlightView.Profile profile = new FlightView.Profile(0.0, 0.0, 1.0, 0.0, 39, ground);
        return new FlightView(FlightView.Phase.CRUISE, FlightView.Note.NONE, 1240.0, 0.0, JelloText.t("elytra.card.sampleHome", "Home"),
                new FlightView.Landing(1237, 112, 0, false, false),
                new FlightView.Course(FlightView.Course.Shape.STRAIGHT, 1240.0, 0.0, 0.0, 0.0, 0.0), 186, 146, 1248, profile,
                1240.0, 41, 23, 4, 2, 312, 41);
    }

    /** {@code first · rest} with the first part in {@code main} and the rest in {@code rest}. */
    private static void split(float x, float base, String text, int main, int rest) {
        int dot = text.indexOf(" · ");
        String head = dot < 0 ? text : text.substring(0, dot);
        HudUx.tabular(SMALL, x, top(SMALL, base), head, main);
        if (dot >= 0) {
            HudUx.text(SMALL, x + HudUx.tabularWidth(SMALL, head), top(SMALL, base), text.substring(dot), rest);
        }
    }

    private static float width(String text) {
        int dot = text.indexOf(" · ");
        String head = dot < 0 ? text : text.substring(0, dot);
        return HudUx.tabularWidth(SMALL, head) + (dot < 0 ? 0 : HudUx.width(SMALL, text.substring(dot)));
    }

    /** The top of a line of {@code font} whose baseline is {@code base}. */
    private static float top(HudUx.Font font, float base) {
        return base - HudLook.text().ascent(font.size());
    }

    /** The line cut at {@code x}: the part before and the part after (both with the cut point). */
    static float[][] splitAt(float[] line, float x) {
        if (Float.isNaN(x) || line.length < 4 || line[line.length - 2] <= x) {
            return new float[][]{line, new float[0]};
        }
        if (line[0] >= x) {
            return new float[][]{new float[0], line};
        }
        List<Float> before = new ArrayList<>();
        List<Float> after = new ArrayList<>();
        for (int i = 0; i + 1 < line.length; i += 2) {
            float px = line[i];
            float py = line[i + 1];
            if (px <= x) {
                before.add(px);
                before.add(py);
            }
            if (i + 3 < line.length && px <= x && line[i + 2] > x) {
                float t = (x - px) / (line[i + 2] - px);
                float cy = py + (line[i + 3] - py) * t;
                before.add(x);
                before.add(cy);
                after.add(x);
                after.add(cy);
            }
            if (px > x) {
                after.add(px);
                after.add(py);
            }
        }
        return new float[][]{toArray(before), toArray(after)};
    }

    private static float[] toArray(List<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static float[] ellipse(float cx, float cy, float rx, float ry) {
        int n = 20;
        float[] out = new float[(n + 1) * 2];
        for (int i = 0; i <= n; i++) {
            double a = Math.PI * 2.0 * i / n;
            out[i * 2] = cx + (float) (Math.cos(a) * rx);
            out[i * 2 + 1] = cy + (float) (Math.sin(a) * ry);
        }
        return out;
    }
}

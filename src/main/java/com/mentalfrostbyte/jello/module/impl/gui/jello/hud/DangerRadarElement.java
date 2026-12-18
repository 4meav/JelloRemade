package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DangerRadar.Threat;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DangerRadar.ThreatType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Danger Radar's corner disc ({@code docs/HUD_ELEMENTS.md}, mockup 1b): dark glass with faint range rings, your arrow
 * in the middle and the threats as dots where they are; red for urgent (a fusing creeper, a projectile on its way),
 * orange for hostile, grey for players, orange diamonds for lava and drops, brighter when closer. Low health is a soft
 * red inner glow. The legend beside it names the nearest three, on the side away from the screen edge. Distances are on
 * a square-root scale so the near ones get the room.
 */
final class DangerRadarElement extends JelloHudElement {
    private static final float R = 70.0F;
    /** Room around the disc for its soft shadow. */
    private static final float PAD = 16.0F;
    private static final float BOX = 2.0F * (R + PAD);
    private static final float LEGEND_W = 150.0F;
    private static final float LINE = 23.0F;
    private static final int GLASS = 0xFF262E3D;
    private static final int GLASS_LIGHT = 0xFF3A4660;
    private static final int GREY = 0xFFB9C0CC;
    private static final int MAX_DOTS = 24;

    /** A threat as the disc draws it: angle in degrees clockwise from up, horizontal distance in blocks. */
    private record Mark(String key, ThreatType type, float angle, double distance, boolean urgent, float pulse, String name) {
    }

    private static final class Dot {
        final Spring alpha = new Spring(0.0F, Spring.SOFT_OMEGA);
        Mark mark;
    }

    /** The HUD editor's sample: the scene of the mockup. */
    private static List<Mark> sample() {
        return List.of(
            new Mark("s1", ThreatType.PLAYER, 38.0F, 22.0, false, 0.0F, "Steve"),
            new Mark("s2", ThreatType.MOB, -72.0F, 11.0, false, 0.0F, JelloText.t("modtext.dangerradar.sampleZombie", "Zombie")),
            new Mark("s3", ThreatType.LAVA, 0.0F, 5.0, false, 0.0F, JelloText.t("modtext.dangerradar.lava", "Lava")),
            new Mark("s4", ThreatType.CREEPER, -140.0F, 3.0, true, 0.6F, JelloText.t("modtext.dangerradar.sampleCreeper", "Creeper")));
    }

    private final DangerRadar radar;
    private final Map<String, Dot> dots = new HashMap<>();
    private final Spring lowHealth = new Spring(0.0F, Spring.SOFT_OMEGA);
    private float healthUrgency = 0.6F;

    DangerRadarElement(DangerRadar radar) {
        super(radar, "jello.danger-radar", "Danger Radar", 1500L);
        this.radar = radar;
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_RIGHT;
    }

    @Override
    public int defaultOffsetX() {
        return 12;
    }

    /** Above the potion effects, which sit in the same corner. */
    @Override
    public int defaultOffsetY() {
        return 96;
    }

    @Override
    protected float designWidth() {
        return BOX + (this.radar.legend.getCurrentValue() ? LEGEND_W : 0.0F);
    }

    @Override
    protected float designHeight() {
        return BOX;
    }

    @Override
    protected boolean relevant(float partialTicks) {
        return this.radar.alwaysShow.getCurrentValue() || !DangerRadar.currentThreats().isEmpty();
    }

    /** The legend goes on the left when the element sits in the right third of the screen. */
    private boolean legendLeft() {
        return HudLayout.column(HudLayoutStore.get(this).anchor()) == 2;
    }

    @Override
    protected void draw(float alpha, boolean preview, float partialTicks) {
        boolean legend = this.radar.legend.getCurrentValue();
        boolean left = legend && this.legendLeft();
        float cx = left ? LEGEND_W + BOX / 2.0F : BOX / 2.0F;
        float cy = BOX / 2.0F;
        float range = this.radar.range.getCurrentValue();

        List<Mark> marks;
        float health;
        float arrow;
        if (preview) {
            marks = sample();
            health = 1.0F;
            this.healthUrgency = 0.7F;
            arrow = 0.0F;
        } else {
            Player self = Minecraft.getInstance().player;
            float yaw = self.getViewYRot(partialTicks);
            boolean rotate = this.radar.rotate.getCurrentValue();
            marks = this.marks(self, yaw, rotate, partialTicks);
            this.track(marks);
            Threat low = DangerRadar.currentThreat(ThreatType.LOW_HEALTH);
            if (low != null) {
                this.healthUrgency = low.urgency();
            }
            this.lowHealth.target(low != null ? 1.0F : 0.0F);
            health = Math.max(0.0F, Math.min(1.0F, this.lowHealth.get()));
            arrow = rotate ? 0.0F : Mth.wrapDegrees(yaw - 180.0F);
        }

        this.drawDisc(cx, cy, health, alpha);
        if (preview) {
            for (Mark mark : sample()) {
                this.drawMark(cx, cy, mark, range, alpha);
            }
        } else {
            List<Dot> order = new ArrayList<>(this.dots.values());
            order.sort(Comparator.comparing((Dot dot) -> dot.mark.urgent()).thenComparing(dot -> -dot.mark.distance()));
            for (Dot dot : order) {
                float fade = Math.max(0.0F, Math.min(1.0F, dot.alpha.get())) * alpha;
                if (fade > 0.004F) {
                    this.drawMark(cx, cy, dot.mark, range, fade);
                }
            }
        }
        this.drawArrow(cx, cy, arrow, alpha);
        if (legend) {
            this.drawLegend(left, cy, marks, alpha);
        }
    }

    /** This frame's directional threats as marks, positions interpolated. */
    private List<Mark> marks(Player self, float yaw, boolean rotate, float partialTicks) {
        Vec3 you = self.getPosition(partialTicks);
        List<Mark> marks = new ArrayList<>();
        for (Threat threat : DangerRadar.currentThreats()) {
            if (!threat.directional()) {
                continue;
            }
            if (marks.size() >= MAX_DOTS) {
                break;
            }
            Vec3 at = threat.entity() != null && threat.entity().isAlive() ? threat.entity().getPosition(partialTicks) : threat.position();
            double dx = at.x - you.x;
            double dz = at.z - you.z;
            float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float angle = Mth.wrapDegrees(bearing - (rotate ? yaw : 180.0F));
            String key = threat.entity() != null ? "e" + threat.entity().getId() : threat.type().name();
            marks.add(new Mark(key, threat.type(), angle, Math.sqrt(dx * dx + dz * dz), threat.urgent(), threat.pulse(),
                    threat.name()));
        }
        return marks;
    }

    /** New marks fade in, gone ones fade out where they were last seen, then are dropped. */
    private void track(List<Mark> marks) {
        List<String> live = new ArrayList<>(marks.size());
        for (Mark mark : marks) {
            Dot dot = this.dots.computeIfAbsent(mark.key(), key -> new Dot());
            dot.mark = mark;
            dot.alpha.target(1.0F);
            live.add(mark.key());
        }
        for (Iterator<Map.Entry<String, Dot>> it = this.dots.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Dot> entry = it.next();
            if (!live.contains(entry.getKey())) {
                entry.getValue().alpha.target(0.0F);
                if (entry.getValue().alpha.get() < 0.01F) {
                    it.remove();
                }
            }
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    /** The glass disc: a soft shadow, the dark glass, the low-health glow, the range rings and the cross. */
    private void drawDisc(float cx, float cy, float health, float alpha) {
        HudUx.glow(cx, cy + 4.0F, R + PAD + 8.0F, HudUx.alpha(0xFF000000, 0.5F * alpha));
        HudUx.circle(cx, cy, R, HudUx.alpha(GLASS, 0.82F * alpha));
        if (health > 0.004F) {
            // a red tint over the disc, then the glass again from the middle out: red at the rim, eased to clear inside;
            // very low health breathes slowly
            float breathe = this.healthUrgency >= 0.85F ? 0.8F + 0.2F * JelloHud.pulse(0.5F) : 1.0F;
            float strength = (0.45F + 0.3F * Math.min(1.0F, (this.healthUrgency - 0.6F) / 0.4F)) * breathe * health;
            HudUx.circle(cx, cy, R, HudUx.alpha(JelloHud.RED, strength * alpha));
            HudUx.glow(cx, cy, R * 1.02F, HudUx.alpha(GLASS, 0.92F * health * alpha));
        }
        HudUx.glow(cx, cy, R * 0.95F, HudUx.alpha(GLASS_LIGHT, 0.55F * alpha));

        int faint = HudUx.alpha(JelloHud.WHITE, 0.09F * alpha);
        HudUx.arc(cx, cy, R / 3.0F, 1.2F, 0.0F, 360.0F, faint);
        HudUx.arc(cx, cy, R * 2.0F / 3.0F, 1.2F, 0.0F, 360.0F, faint);
        HudUx.line(cx - R + 2.0F, cy, cx + R - 2.0F, cy, 1.2F, HudUx.alpha(JelloHud.WHITE, 0.06F * alpha), false);
        HudUx.line(cx, cy - R + 2.0F, cx, cy + R - 2.0F, 1.2F, HudUx.alpha(JelloHud.WHITE, 0.06F * alpha), false);
        HudUx.arc(cx, cy, R - 0.6F, 1.2F, 0.0F, 360.0F, HudUx.alpha(JelloHud.WHITE, 0.14F * alpha));
    }

    private static int colorOf(Mark mark) {
        return mark.urgent() ? JelloHud.RED : mark.type() == ThreatType.PLAYER ? GREY : JelloHud.ORANGE;
    }

    /** One threat: a dot (a diamond for lava and drops), brighter when closer, an urgent one in a slow red pulse. */
    private void drawMark(float cx, float cy, Mark mark, float range, float alpha) {
        double t = Math.min(1.0, mark.distance() / range);
        float r = (R - 8.0F) * (float) Math.sqrt(t);
        float a = (float) Math.toRadians(mark.angle());
        float x = cx + (float) Math.sin(a) * r;
        float y = cy - (float) Math.cos(a) * r;
        float bright = 0.45F + 0.55F * (float) (1.0 - t);
        int color = colorOf(mark);

        if (mark.urgent()) {
            float beat = JelloHud.pulse(mark.pulse() > 0.0F ? 0.8F + 2.4F * mark.pulse() : 0.8F);
            HudUx.glow(x, y, 12.0F + 4.0F * beat, HudUx.alpha(JelloHud.RED, (0.35F + 0.25F * beat) * alpha));
        }
        if (mark.type() == ThreatType.LAVA || mark.type() == ThreatType.DROP) {
            float s = 5.6F;
            HudUx.convex(new float[]{x, y - s, x + s, y, x, y + s, x - s, y}, HudUx.alpha(color, bright * alpha));
        } else {
            HudUx.circle(x, y, mark.urgent() ? 5.0F : 4.2F, HudUx.alpha(color, bright * alpha));
        }
    }

    /** You: a white arrow, turned to your heading when north is up. */
    private void drawArrow(float cx, float cy, float angle, float alpha) {
        float a = (float) Math.toRadians(angle);
        float sin = (float) Math.sin(a);
        float cos = (float) Math.cos(a);
        float[] shape = {0.0F, -8.8F, 6.5F, 6.8F, 0.0F, 3.2F, -6.5F, 6.8F};
        float[] p = new float[8];
        for (int i = 0; i < 4; i++) {
            float x = shape[i * 2];
            float y = shape[i * 2 + 1];
            p[i * 2] = cx + x * cos - y * sin;
            p[i * 2 + 1] = cy + x * sin + y * cos;
        }
        int color = HudUx.alpha(JelloHud.WHITE, 0.95F * alpha);
        // the arrow is concave at its notch: two triangles
        HudUx.convex(new float[]{p[0], p[1], p[2], p[3], p[4], p[5]}, color);
        HudUx.convex(new float[]{p[0], p[1], p[4], p[5], p[6], p[7]}, color);
    }

    /** The nearest three, a marker and "Creeper 3 m" each, against the disc. */
    private void drawLegend(boolean left, float cy, List<Mark> marks, float alpha) {
        List<Mark> nearest = new ArrayList<>(marks);
        nearest.sort(Comparator.comparingDouble(Mark::distance));
        int count = Math.min(3, nearest.size());
        if (count == 0) {
            return;
        }
        float top = cy - count * LINE / 2.0F;
        int textHeight = HudUx.height(HudUx.LIGHT18);
        float widest = 0.0F;
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) {
            Mark mark = nearest.get(i);
            labels[i] = mark.name() + " " + Math.max(1, Math.round(mark.distance())) + " m";
            widest = Math.max(widest, 15.0F + HudUx.width(HudUx.LIGHT18, labels[i]));
        }
        float x0 = left ? LEGEND_W - 8.0F - widest : BOX + 2.0F;
        JelloHud.glow(x0, top, widest, count * LINE, 0.8F * alpha);
        for (int i = 0; i < count; i++) {
            Mark mark = nearest.get(i);
            Dot dot = this.dots.get(mark.key());
            float fade = (dot == null ? 1.0F : Math.max(0.0F, Math.min(1.0F, dot.alpha.get()))) * alpha;
            float my = top + i * LINE + LINE / 2.0F;
            int color = colorOf(mark);
            if (mark.type() == ThreatType.LAVA || mark.type() == ThreatType.DROP) {
                float s = 4.2F;
                float mx = x0 + 4.5F;
                HudUx.convex(new float[]{mx, my - s, mx + s, my, mx, my + s, mx - s, my}, HudUx.alpha(color, fade));
            } else {
                HudUx.circle(x0 + 4.5F, my, 3.3F, HudUx.alpha(color, fade));
            }
            int text = mark.type() == ThreatType.PLAYER ? GREY : JelloHud.WHITE;
            HudUx.text(HudUx.LIGHT18, x0 + 15.0F, my - textHeight / 2.0F, labels[i], HudUx.alpha(text, 0.94F * fade));
        }
    }
}

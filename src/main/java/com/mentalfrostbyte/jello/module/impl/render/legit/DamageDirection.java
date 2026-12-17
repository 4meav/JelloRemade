package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Damage Direction (Jello Legit visuals): when you are hurt, a mark around the crosshair on the side the hit came
 * from. It uses the damage event the server already sends with each hit (its cause, the entity that hit you directly
 * and, for explosions, where it went off), so it reads nothing extra. The mark points at where the source was when it
 * hit, and turns as you turn. Jello 6 draws a soft arc fading at both ends; Jello 5 a flat wedge pointing out.
 * A fresh hit from the same source replaces the old mark; older marks fade out over "Stays for".
 */
public class DamageDirection extends Module {
    private static final String ARC = "Arc";
    private static final String WEDGE = "Wedge";
    private static final String BY_STYLE = "By UI style";
    private static final int MAX_MARKS = 6;
    private static final float SPAN = 70.0F;
    private static final int PIECES = 16;

    private final ModeSetting style;
    private final NumberSetting<Float> distance;
    private final NumberSetting<Float> stays;
    private final ColorSetting color;
    private final BooleanSetting players;
    private final BooleanSetting mobs;
    private final BooleanSetting projectiles;
    private final BooleanSetting explosions;
    private final BooleanSetting onlyHidden;

    /**
     * A hit: where it came from, as a point in the world, or (for a projectile) as a direction.
     *
     * @param source the entity id it came from, or -1
     */
    private record Mark(int source, Vec3 from, boolean direction, long born) {
    }

    private final List<Mark> marks = new ArrayList<>();

    public DamageDirection() {
        super(ModuleCategory.RENDER, "Damage Direction", "Shows which side a hit came from");
        this.registerSetting(this.style = new ModeSetting("Style", "Arc, wedge, or each UI style's own (arc in Jello 6, wedge in Jello 5)", BY_STYLE, BY_STYLE, ARC, WEDGE));
        this.registerSetting(this.distance = new NumberSetting<Float>("Distance", "How far from the crosshair, in pixels", 120.0F, 60.0F, 300.0F, 5.0F));
        this.registerSetting(this.stays = new NumberSetting<Float>("Stays for", "Seconds a mark stays", 1.5F, 0.5F, 4.0F, 0.1F));
        this.registerSetting(this.color = new ColorSetting("Colour", "The mark's colour", 0xFFE5534B));
        this.registerSetting(this.players = new BooleanSetting("Players", "Hits from players", true));
        this.registerSetting(this.mobs = new BooleanSetting("Mobs", "Hits from mobs", true));
        this.registerSetting(this.projectiles = new BooleanSetting("Arrows and tridents", "Hits from arrows, tridents and other projectiles", true));
        this.registerSetting(this.explosions = new BooleanSetting("Explosions", "Hits from explosions", true));
        this.registerSetting(this.onlyHidden = new BooleanSetting("Only when hidden", "Only for hits from outside your view", false));
    }

    @Override
    public void onDisable() {
        this.marks.clear();
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.marks.clear();
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (!event.cancelled && event.getPacket() instanceof ClientboundDamageEventPacket damage) {
            mc.execute(() -> this.hurt(damage));
        }
    }

    private void hurt(ClientboundDamageEventPacket damage) {
        if (mc.player == null || mc.level == null || damage.entityId() != mc.player.getId()) {
            return;
        }
        Entity cause = mc.level.getEntity(damage.sourceCauseId());
        Entity direct = mc.level.getEntity(damage.sourceDirectId());
        Mark mark = null;
        long now = SigmaClock.millis();
        if (damage.sourceType().is(DamageTypeTags.IS_EXPLOSION)) {
            if (!this.explosions.getCurrentValue()) {
                return;
            }
            Vec3 at = damage.sourcePosition().orElse(direct != null ? direct.position() : cause != null ? cause.position() : null);
            if (at != null) {
                mark = new Mark(direct != null ? direct.getId() : -1, at, false, now);
            }
        } else if (direct instanceof Projectile projectile) {
            if (!this.projectiles.getCurrentValue()) {
                return;
            }
            // it came from where it was flying from; a projectile that already stopped points at its shooter
            Vec3 motion = projectile.getDeltaMovement();
            if (motion.horizontalDistanceSqr() > 1.0E-4) {
                mark = new Mark(projectile.getId(), new Vec3(-motion.x, 0.0, -motion.z), true, now);
            } else if (cause != null) {
                mark = new Mark(cause.getId(), cause.position(), false, now);
            }
        } else if (cause instanceof Player && cause != mc.player) {
            if (this.players.getCurrentValue()) {
                mark = new Mark(cause.getId(), cause.position(), false, now);
            }
        } else if (cause instanceof LivingEntity && cause != mc.player) {
            if (this.mobs.getCurrentValue()) {
                mark = new Mark(cause.getId(), cause.position(), false, now);
            }
        }
        if (mark == null) {
            return;
        }
        int source = mark.source();
        if (source != -1) {
            this.marks.removeIf(old -> old.source() == source);
        }
        this.marks.add(mark);
        if (this.marks.size() > MAX_MARKS) {
            this.marks.removeFirst();
        }
    }

    /** Degrees clockwise from straight ahead to where the mark came from. */
    private float bearing(Mark mark) {
        double dx;
        double dz;
        if (mark.direction()) {
            dx = mark.from().x;
            dz = mark.from().z;
        } else {
            dx = mark.from().x - mc.player.getX();
            dz = mark.from().z - mc.player.getZ();
        }
        if (dx * dx + dz * dz < 1.0E-6) {
            return Float.NaN;
        }
        float towards = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees(towards - mc.player.getViewYRot(1.0F));
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (mc.player == null || this.marks.isEmpty()) {
            return;
        }
        long now = SigmaClock.millis();
        float life = this.stays.getCurrentValue() * 1000.0F;
        this.marks.removeIf(mark -> now - mark.born() >= life);
        if (this.marks.isEmpty()) {
            return;
        }
        boolean six = HudLook.six();
        String mode = this.style.getCurrentValue();
        boolean arc = ARC.equals(mode) || BY_STYLE.equals(mode) && six;
        float halfView = this.halfViewDegrees();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            float cx = c.rootWidth() / 2.0F;
            float cy = c.rootHeight() / 2.0F;
            float r = this.distance.getCurrentValue();
            int colour = 0xFF000000 | this.color.getCurrentValue();
            for (Mark mark : this.marks) {
                float bearing = this.bearing(mark);
                if (Float.isNaN(bearing) || this.onlyHidden.getCurrentValue() && Math.abs(bearing) < halfView) {
                    continue;
                }
                float age = (now - mark.born()) / life;
                // full for the first third, then fading out
                float alpha = age < 0.33F ? 1.0F : Math.max(0.0F, 1.0F - (age - 0.33F) / 0.67F);
                if (arc) {
                    drawArc(c, cx, cy, r, bearing, colour, alpha);
                } else {
                    drawWedge(c, cx, cy, r, bearing, colour, alpha);
                }
            }
        });
    }

    /** Half the horizontal field of view, from the vertical one and the window's shape. */
    private float halfViewDegrees() {
        double vertical = Math.toRadians(mc.options.fov().get());
        double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        return (float) Math.toDegrees(Math.atan(Math.tan(vertical / 2.0) * aspect));
    }

    /** A soft arc: a wide faint band, a narrower one and the core, each fading toward both ends. */
    private static void drawArc(Ui6Canvas c, float cx, float cy, float r, float bearing, int colour, float alpha) {
        float start = bearing - SPAN / 2.0F;
        float step = SPAN / PIECES;
        float[][] layers = {{22.0F, 0.14F}, {14.0F, 0.24F}, {8.0F, 1.0F}};
        for (float[] layer : layers) {
            float half = layer[0] / 2.0F;
            for (int i = 0; i < PIECES; i++) {
                float t = (i + 0.5F) / PIECES;
                float shape = (float) Math.sin(Math.PI * t);
                int col = HudUx.alpha(colour, alpha * layer[1] * shape * shape);
                // a hair of overlap so no seam shows between the pieces
                float a0 = start + step * i - 0.15F;
                HudUx.sector(cx, cy, r - half, r + half, a0, a0 + step + 0.3F, 1.0F, col);
            }
        }
    }

    /** A flat wedge pointing out, with a thin dark edge. */
    private static void drawWedge(Ui6Canvas c, float cx, float cy, float r, float bearing, int colour, float alpha) {
        float[] tip = point(cx, cy, bearing, r + 30.0F);
        float[] left = point(cx, cy, bearing - 11.0F, r - 2.0F);
        float[] right = point(cx, cy, bearing + 11.0F, r - 2.0F);
        float[] tipOut = point(cx, cy, bearing, r + 31.5F);
        float[] leftOut = point(cx, cy, bearing - 11.8F, r - 3.0F);
        float[] rightOut = point(cx, cy, bearing + 11.8F, r - 3.0F);
        c.triangle(tipOut[0], tipOut[1], rightOut[0], rightOut[1], leftOut[0], leftOut[1], 0.0F, HudUx.alpha(0xFF000000, 0.35F * alpha));
        c.triangle(tip[0], tip[1], right[0], right[1], left[0], left[1], 0.0F, HudUx.alpha(colour, 0.95F * alpha));
    }

    /** The point {@code radius} from the centre at {@code degrees} clockwise from 12 o'clock. */
    private static float[] point(float cx, float cy, float degrees, float radius) {
        double t = Math.toRadians(degrees - 90.0F);
        return new float[]{cx + (float) Math.cos(t) * radius, cy + (float) Math.sin(t) * radius};
    }
}

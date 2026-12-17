package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;

/**
 * Hit Markers (Jello Legit visuals): a mark at the crosshair once the server confirms a hit you swung. Your swing at
 * an entity is remembered for half a second; the mark shows when that entity's damage event names you as its cause, so
 * a miss or a blocked swing shows nothing. A critical hit (its animation within a few ticks) is drawn in "Crit colour";
 * if the entity dies within half a second of your hit, a red kill mark with a ring follows. It adds to Damage Numbers
 * (where the hit landed) and Hit Color (the flash on the target), and plays no sound: Hit Sounds does that.
 */
public class HitMarkers extends Module {
    private static final String TICKS = "Ticks";
    private static final String PLUS = "Plus";
    private static final int SWING_TICKS = 10;
    private static final int CRIT_TICKS = 4;
    private static final int KILL_TICKS = 10;
    private static final int KILL_RED = 0xFFFF4D4D;

    private final ModeSetting shape;
    private final NumberSetting<Integer> size;
    private final NumberSetting<Float> stays;
    private final ColorSetting color;
    private final BooleanSetting crits;
    private final ColorSetting critColor;
    private final BooleanSetting kills;
    private final BooleanSetting players;
    private final BooleanSetting mobs;

    /** Entity id to the tick you swung at it. */
    private final Map<Integer, Integer> swings = new HashMap<>();
    /** Entity id to the tick of its last critical-hit animation. */
    private final Map<Integer, Integer> critAt = new HashMap<>();
    /** Entity id to the tick of your last confirmed hit on it, for the kill mark. */
    private final Map<Integer, Integer> hitAt = new HashMap<>();
    private int tick;

    /** Until when a mark is on screen (SigmaClock ms), for Crosshair's attack indicator, which waits for it. */
    private static volatile long visibleUntil;

    private long shownAt;
    private boolean shownCrit;
    private long killAt;

    public HitMarkers() {
        super(ModuleCategory.RENDER, "Hit Markers", "A mark at the crosshair when your hit lands");
        this.registerSetting(this.shape = new ModeSetting("Shape", "Ticks: four diagonal marks; Plus: four straight ones", TICKS, TICKS, PLUS));
        this.registerSetting(this.size = new NumberSetting<Integer>("Size", "How big the mark is, in percent", 100.0F, 50.0F, 200.0F, 5.0F));
        this.registerSetting(this.stays = new NumberSetting<Float>("Stays for", "Seconds the mark stays", 0.3F, 0.1F, 1.0F, 0.05F));
        this.registerSetting(this.color = new ColorSetting("Colour", "The mark's colour", 0xFFFFFFFF));
        this.registerSetting(this.crits = new BooleanSetting("Crits", "Critical hits get their own colour", true));
        this.registerSetting(this.critColor = new ColorSetting("Crit colour", "The colour of a critical hit", 0xFFF5A524));
        this.registerSetting(this.kills = new BooleanSetting("Kill marker", "A red mark with a ring when your hit kills", true));
        this.registerSetting(this.players = new BooleanSetting("Players", "Marks for hits on players", true));
        this.registerSetting(this.mobs = new BooleanSetting("Mobs", "Marks for hits on mobs and animals", true));
    }

    @Override
    public void onDisable() {
        this.reset();
        super.onDisable();
    }

    private void reset() {
        this.swings.clear();
        this.critAt.clear();
        this.hitAt.clear();
        this.shownAt = 0L;
        this.killAt = 0L;
        visibleUntil = 0L;
    }

    /** True while a hit or kill mark is on screen. */
    public static boolean showing() {
        return SigmaClock.millis() < visibleUntil;
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.reset();
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (event.isHovering() && !event.cancelled && event.getEntity() instanceof LivingEntity target) {
            this.swings.put(target.getId(), this.tick);
        }
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (event.cancelled) {
            return;
        }
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundDamageEventPacket damage) {
            mc.execute(() -> this.damaged(damage));
        } else if (packet instanceof ClientboundAnimatePacket animate && animate.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) {
            mc.execute(() -> {
                this.critAt.put(animate.getId(), this.tick);
                // the animation can come just after the damage event: upgrade a mark shown this tick
                Integer swung = this.swings.get(animate.getId());
                if (swung != null && SigmaClock.millis() - this.shownAt < 120L) {
                    this.shownCrit = true;
                }
            });
        } else if (packet instanceof ClientboundEntityEventPacket entityEvent && entityEvent.getEventId() == 3) {
            // 3 is the death event
            mc.execute(() -> {
                if (mc.level != null) {
                    Entity entity = entityEvent.getEntity(mc.level);
                    if (entity != null) {
                        this.died(entity.getId());
                    }
                }
            });
        }
    }

    private void damaged(ClientboundDamageEventPacket damage) {
        if (mc.player == null || mc.level == null || damage.sourceCauseId() != mc.player.getId()) {
            return;
        }
        int id = damage.entityId();
        Integer swung = this.swings.get(id);
        if (swung == null || this.tick - swung > SWING_TICKS || !(mc.level.getEntity(id) instanceof LivingEntity target)
                || !this.shows(target)) {
            return;
        }
        Integer crit = this.critAt.get(id);
        this.shownCrit = crit != null && Math.abs(this.tick - crit) <= CRIT_TICKS;
        this.shownAt = SigmaClock.millis();
        visibleUntil = Math.max(visibleUntil, this.shownAt + (long) (this.stays.getCurrentValue() * 1000.0F));
        this.hitAt.put(id, this.tick);
        if (target.isDeadOrDying()) {
            this.died(id);
        }
    }

    private void died(int id) {
        Integer hit = this.hitAt.remove(id);
        if (hit != null && this.tick - hit <= KILL_TICKS && this.kills.getCurrentValue()) {
            this.killAt = SigmaClock.millis();
            visibleUntil = Math.max(visibleUntil, this.killAt + (long) (this.stays.getCurrentValue() * 2000.0F));
        }
    }

    private boolean shows(LivingEntity entity) {
        return entity instanceof Player ? this.players.getCurrentValue() : entity instanceof Mob && this.mobs.getCurrentValue();
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.level == null) {
            return;
        }
        this.tick++;
        // a kill shows as health reaching 0 too, where a server sends no death event
        for (Map.Entry<Integer, Integer> entry : Map.copyOf(this.hitAt).entrySet()) {
            if (mc.level.getEntity(entry.getKey()) instanceof LivingEntity living && living.isDeadOrDying()) {
                this.died(entry.getKey());
            }
        }
        this.swings.values().removeIf(at -> this.tick - at > SWING_TICKS);
        this.critAt.values().removeIf(at -> this.tick - at > SWING_TICKS);
        this.hitAt.values().removeIf(at -> this.tick - at > KILL_TICKS);
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        long now = SigmaClock.millis();
        float life = this.stays.getCurrentValue() * 1000.0F;
        float hit = (now - this.shownAt) / life;
        // a kill mark stays twice as long
        float kill = (now - this.killAt) / (life * 2.0F);
        if (hit >= 1.0F && kill >= 1.0F) {
            return;
        }
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            float cx = c.rootWidth() / 2.0F;
            float cy = c.rootHeight() / 2.0F;
            float k = this.size.getCurrentValue() / 100.0F;
            if (kill < 1.0F) {
                this.mark(c, cx, cy, k, KILL_RED, true, fade(kill));
            } else {
                int colour = this.shownCrit && this.crits.getCurrentValue() ? this.critColor.getCurrentValue() : this.color.getCurrentValue();
                this.mark(c, cx, cy, k, 0xFF000000 | colour, false, fade(hit));
            }
        });
    }

    /** Full for the first half, then fading out. */
    private static float fade(float life) {
        return life < 0.5F ? 1.0F : Math.max(0.0F, 1.0F - (life - 0.5F) * 2.0F);
    }

    private void mark(Ui6Canvas c, float cx, float cy, float k, int colour, boolean kill, float alpha) {
        boolean six = HudLook.six();
        float r0 = 8.0F * k;
        float r1 = (kill ? 20.0F : 17.0F) * k;
        float width = (six ? kill ? 3.6F : 3.0F : kill ? 2.6F : 2.0F) * k;
        float start = PLUS.equals(this.shape.getCurrentValue()) ? 0.0F : 45.0F;
        int shadow = CombatDraw.alpha(0, (six ? 0.45F : 0.55F) * alpha);
        float shadowWidth = width + (six ? 2.2F : 1.0F) * k;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(start + 90.0 * i);
                float ux = (float) Math.cos(a);
                float uy = (float) Math.sin(a);
                float w = pass == 0 ? shadowWidth : width;
                int col = pass == 0 ? shadow : HudUx.alpha(colour, alpha);
                HudUx.line(cx + ux * r0, cy + uy * r0, cx + ux * r1, cy + uy * r1, w, col, six);
            }
        }
        if (kill) {
            float r = 25.0F * k;
            HudUx.arc(cx, cy, r, 3.4F * k, 0.0F, 360.0F, CombatDraw.alpha(0, 0.4F * alpha));
            HudUx.arc(cx, cy, r, 1.6F * k, 0.0F, 360.0F, HudUx.alpha(colour, 0.9F * alpha));
        }
    }
}

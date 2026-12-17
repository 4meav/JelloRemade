package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Numbers where your hits land: the newest at the hit, older ones rising and fading, critical hits in gold and a combo
 * total. A number is a drop of the health the server sends for that entity, matched with its damage event (whose cause
 * says whether the hit was yours) and, for gold, its critical-hit animation; where a server hides health there is no
 * number. It only reads what the client is sent and never draws through walls or for entities you cannot see.
 */
public class DamageNumbers extends Module {
    private static final double RANGE = 48.0;
    /** Ticks either side of a health drop in which its damage event, attack or critical animation may arrive. */
    private static final int MATCH_TICKS = 10;
    private static final int CRIT_TICKS = 4;
    private static final int MAX_SHOWN = 40;

    private final BooleanSetting yoursOnly;
    private final BooleanSetting players;
    private final BooleanSetting mobs;
    private final ModeSetting crits;
    private final BooleanSetting stack;
    private final NumberSetting<Float> window;
    private final NumberSetting<Float> stays;
    private final NumberSetting<Float> riseSpeed;
    private final NumberSetting<Integer> size;
    private final ModeSetting show;

    private record DamageEvent(int tick, boolean mine) {
    }

    /** Your own swing at an entity: where on it the crosshair was. */
    private record Attack(int tick, @Nullable Vec3 offset) {
    }

    private record Drop(LivingEntity entity, float amount, int tick) {
    }

    /** A number on screen. {@code side} is -1 or 1: they alternate so that they do not cover each other. */
    record Hit(Vec3 anchor, float amount, boolean crit, long born, int side) {
    }

    private final Map<Integer, Float> health = new HashMap<>();
    private final Map<Integer, DamageEvent> events = new HashMap<>();
    private final Map<Integer, Attack> attacks = new HashMap<>();
    private final Map<Integer, Integer> critAt = new HashMap<>();
    private final List<Drop> drops = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<DamageNumberPainter.Placed> placed = new ArrayList<>();
    private DamageNumberPainter.@Nullable Combo placedCombo;
    private int tick;
    private int side = 1;

    private int comboEntity = -1;
    private int comboCount;
    private float comboTotal;
    private long comboAt;
    private @Nullable Vec3 comboAnchor;

    public DamageNumbers() {
        super(ModuleCategory.RENDER, "DamageNumbers", "Numbers where your hits land");
        this.registerSetting(this.yoursOnly = new BooleanSetting("Your hits only", "Leave out damage from others and the world", true));
        this.registerSetting(this.players = new BooleanSetting("Players", "Numbers on players", true));
        this.registerSetting(this.mobs = new BooleanSetting("Mobs", "Numbers on mobs and animals", true));
        this.registerSetting(this.crits = new ModeSetting("Crits", "How a critical hit stands out", "Burst", "Burst", "Gold", "Off"));
        this.registerSetting(this.stack = new BooleanSetting("Stack combos", "Count quick hits on one target and add them up", true));
        this.registerSetting(this.window = new NumberSetting<Float>("Combo window", "Seconds between hits that still count as one combo", 1.0F, 0.5F, 2.0F, 0.1F));
        this.registerSetting(this.stays = new NumberSetting<Float>("Stays for", "Seconds a number is on screen", 1.2F, 0.4F, 2.4F, 0.1F));
        this.registerSetting(this.riseSpeed = new NumberSetting<Float>("Rise speed", "How fast numbers float up", 1.0F, 0.0F, 2.0F, 0.1F));
        this.registerSetting(this.size = new NumberSetting<Integer>("Size", "How big the numbers are, in percent", 100.0F, 50.0F, 150.0F, 1.0F));
        this.registerSetting(this.show = new ModeSetting("Show", "Health points or hearts", "Health", "Health", "Hearts"));
    }

    @Override
    public void onDisable() {
        this.reset();
        super.onDisable();
    }

    private void reset() {
        this.health.clear();
        this.events.clear();
        this.attacks.clear();
        this.critAt.clear();
        this.drops.clear();
        this.hits.clear();
        this.placed.clear();
        this.placedCombo = null;
        this.comboEntity = -1;
        this.comboCount = 0;
        this.comboAnchor = null;
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.reset();
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        Packet<?> packet = event.getPacket();
        if (event.cancelled) {
            return;
        }
        if (packet instanceof ClientboundDamageEventPacket damage) {
            mc.execute(() -> {
                if (mc.player != null) {
                    this.events.put(damage.entityId(), new DamageEvent(this.tick, damage.sourceCauseId() == mc.player.getId()));
                }
            });
        } else if (packet instanceof ClientboundAnimatePacket animate && animate.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) {
            mc.execute(() -> this.critAt.put(animate.getId(), this.tick));
        }
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (!event.isHovering() || event.cancelled || !(event.getEntity() instanceof LivingEntity target)) {
            return;
        }
        Vec3 offset = null;
        if (mc.hitResult instanceof EntityHitResult result && result.getEntity() == target) {
            offset = result.getLocation().subtract(target.position());
        }
        this.attacks.put(target.getId(), new Attack(this.tick, offset));
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.tick++;
        Set<Integer> present = new HashSet<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == mc.player || entity.distanceTo(mc.player) > RANGE) {
                continue;
            }
            present.add(entity.getId());
            float now = living.getHealth() + living.getAbsorptionAmount();
            Float before = this.health.put(entity.getId(), now);
            if (before != null && before - now > 0.04F) {
                this.drops.add(new Drop(living, before - now, this.tick));
            }
        }
        this.health.keySet().retainAll(present);
        this.resolve();
        this.events.values().removeIf(e -> this.tick - e.tick() > MATCH_TICKS);
        this.attacks.values().removeIf(a -> this.tick - a.tick() > MATCH_TICKS);
        this.critAt.values().removeIf(at -> this.tick - at > MATCH_TICKS);
    }

    private void resolve() {
        for (Iterator<Drop> each = this.drops.iterator(); each.hasNext(); ) {
            Drop drop = each.next();
            int id = drop.entity().getId();
            DamageEvent event = this.events.get(id);
            Attack attack = this.attacks.get(id);
            int waited = this.tick - drop.tick();
            // the event says whose hit it was: give it a moment to arrive
            if (event == null && waited < 2) {
                continue;
            }
            each.remove();
            // health also falls without damage (absorption running out): that is neither an event nor your swing
            if (event == null && attack == null) {
                continue;
            }
            boolean mine = event != null ? event.mine() : true;
            if (this.yoursOnly.getCurrentValue() && !mine || !this.shows(drop.entity())) {
                continue;
            }
            Integer critical = this.critAt.get(id);
            boolean crit = mine && critical != null && Math.abs(drop.tick() - critical) <= CRIT_TICKS;
            Vec3 offset = mine && attack != null && attack.offset() != null ? attack.offset()
                    : new Vec3(0.0, drop.entity().getBbHeight() * 0.8, 0.0);
            this.add(id, drop.entity().position().add(offset), drop.amount(), crit, mine);
        }
    }

    private boolean shows(LivingEntity entity) {
        if (entity.isInvisibleTo(mc.player)) {
            return false;
        }
        return entity instanceof Player ? this.players.getCurrentValue() : entity instanceof Mob && this.mobs.getCurrentValue();
    }

    private void add(int entity, Vec3 anchor, float amount, boolean crit, boolean mine) {
        long now = SigmaClock.millis();
        this.hits.add(new Hit(anchor, amount, crit, now, this.side));
        this.side = -this.side;
        if (this.hits.size() > MAX_SHOWN) {
            this.hits.removeFirst();
        }
        if (!mine) {
            return;
        }
        boolean goesOn = entity == this.comboEntity && now - this.comboAt <= (long) (this.window.getCurrentValue() * 1000.0F);
        this.comboCount = goesOn ? this.comboCount + 1 : 1;
        this.comboTotal = goesOn ? this.comboTotal + amount : amount;
        this.comboEntity = entity;
        this.comboAt = now;
        this.comboAnchor = anchor;
    }

    /** Projects the numbers while the world matrices are active, leaving out those behind a block. */
    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.placed.clear();
        this.placedCombo = null;
        if (mc.player == null || mc.level == null) {
            return;
        }
        long now = SigmaClock.millis();
        float life = this.stays.getCurrentValue() * 1000.0F;
        this.hits.removeIf(hit -> now - hit.born() >= life);
        Vec3 camera = WorldRender.cameraPos();
        float scale = this.show.getCurrentValue().equals("Hearts") ? 0.5F : 1.0F;
        for (Hit hit : this.hits) {
            float[] at = this.project(camera, hit.anchor());
            if (at != null) {
                this.placed.add(new DamageNumberPainter.Placed(at[0], at[1], hit.amount() * scale, hit.crit(),
                        (now - hit.born()) / life, (now - hit.born()) / 1000.0F, hit.side()));
            }
        }
        if (this.stack.getCurrentValue() && this.comboCount >= 2 && this.comboAnchor != null && now - this.comboAt < life) {
            float[] at = this.project(camera, this.comboAnchor);
            if (at != null) {
                this.placedCombo = new DamageNumberPainter.Combo(at[0], at[1], this.comboCount, this.comboTotal * scale,
                        (now - this.comboAt) / life);
            }
        }
    }

    private float @Nullable [] project(Vec3 camera, Vec3 world) {
        if (mc.level.clip(new ClipContext(camera, world, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
                .getType() != HitResult.Type.MISS) {
            return null;
        }
        double[] screen = RenderUtil.worldToScreen(world.x - camera.x, world.y - camera.y, world.z - camera.z);
        if (screen == null || screen[2] < 0.0 || screen[2] >= 1.0) {
            return null;
        }
        return new float[]{(float) screen[0], (float) screen[1]};
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (!this.placed.isEmpty() || this.placedCombo != null) {
            DamageNumberPainter.draw(this.placed, this.placedCombo, this.crits.getCurrentValue(),
                    this.riseSpeed.getCurrentValue(), this.size.getCurrentValue() / 100.0F);
        }
    }
}

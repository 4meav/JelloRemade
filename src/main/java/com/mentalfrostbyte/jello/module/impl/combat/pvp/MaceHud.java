package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * While you fall with a mace: how far you have fallen, what the smash would do to the player or mob you are aiming at,
 * and whether that kills. Information only: it reads the target's visible armour, enchantments and health and sends
 * nothing.
 */
public class MaceHud extends Module {
    private static final double RANGE = 40.0;
    /** How far off the crosshair, as a cosine, a target you are not pointing at may still be. */
    private static final double CONE = Math.cos(Math.toRadians(10.0));

    private final ModeSetting targets;
    private final BooleanSetting ring;
    private final BooleanSetting number;
    private final BooleanSetting height;
    private final BooleanSetting lethalMark;
    private final BooleanSetting lethalSound;
    private final BooleanSetting armour;
    private final BooleanSetting enchants;
    private final BooleanSetting protection;
    private final ModeSetting show;
    private final NumberSetting<Integer> size;

    private boolean wasLethal;

    public MaceHud() {
        super(ModuleCategory.COMBAT, "Mace HUD", "Smash damage while you fall with a mace");
        this.registerSetting(this.targets = new ModeSetting("Targets", "Whom to work it out for", "Everyone", "Everyone", "Players", "Mobs"));
        this.registerSetting(this.ring = new BooleanSetting("Crosshair ring", "The damage as a share of their health, around the crosshair", true));
        this.registerSetting(this.number = new BooleanSetting("Damage number", "The damage, their health and the enchantment", true));
        this.registerSetting(this.height = new BooleanSetting("Fall height", "How far you have fallen", true));
        this.registerSetting(this.lethalMark = new BooleanSetting("Lethal mark", "Turn red when the hit kills, and mark the height that would", true));
        this.registerSetting(this.lethalSound = new BooleanSetting("Lethal sound", "A sound when the hit would kill", false));
        this.registerSetting(this.armour = new BooleanSetting("Count armour", "Take their armour into account", true));
        this.registerSetting(this.enchants = new BooleanSetting("Density and Breach", "Take your mace's enchantment into account", true));
        this.registerSetting(this.protection = new BooleanSetting("Count Protection", "Take their Protection into account", true));
        this.registerSetting(this.show = new ModeSetting("Show", "Health points or hearts", "Health", "Health", "Hearts"));
        this.registerSetting(this.size = new NumberSetting<Integer>("Size", "How big it is, in percent", 100.0F, 50.0F, 150.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.wasLethal = false;
        super.onDisable();
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (mc.player == null || mc.level == null || mc.player.isSpectator() || HudState.isDebugOpen()) {
            return;
        }
        ItemStack mace = mc.player.getMainHandItem();
        if (!(mace.getItem() instanceof MaceItem) || mc.player.onGround() || !MaceItem.canSmashAttack(mc.player)) {
            this.wasLethal = false;
            return;
        }

        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double fall = mc.player.fallDistance;
        LivingEntity target = this.target(partial);
        MaceHudPainter.Reading reading = null;
        if (target != null) {
            MaceDamage damage = MaceDamage.of(mc.player, mace, target, this.armour.getCurrentValue(),
                    this.enchants.getCurrentValue(), this.protection.getCurrentValue());
            float health = target.getHealth() + target.getAbsorptionAmount();
            float dealt = damage.after(fall);
            reading = new MaceHudPainter.Reading(dealt, health, damage.killsFrom(health), this.enchantment(mace));
        }
        boolean lethal = reading != null && reading.lethal();
        if (lethal && !this.wasLethal && this.lethalSound.getCurrentValue()) {
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_PLING, 2.0F));
        }
        this.wasLethal = lethal;

        MaceHudPainter.draw(reading, fall, new MaceHudPainter.Options(this.ring.getCurrentValue(), this.number.getCurrentValue(),
                this.height.getCurrentValue(), this.lethalMark.getCurrentValue(),
                "Hearts".equals(this.show.getCurrentValue()), this.size.getCurrentValue() / 100.0F));
    }

    private String enchantment(ItemStack mace) {
        if (!this.enchants.getCurrentValue()) {
            return JelloText.t("modtext.macehud.mace", "Mace");
        }
        int density = MaceDamage.level(mace, Enchantments.DENSITY);
        if (density > 0) {
            return JelloText.t("modtext.macehud.density", "Density {0}", roman(density));
        }
        int breach = MaceDamage.level(mace, Enchantments.BREACH);
        return breach > 0 ? JelloText.t("modtext.macehud.breach", "Breach {0}", roman(breach)) : JelloText.t("modtext.macehud.mace", "Mace");
    }

    private static String roman(int level) {
        String[] numerals = {"I", "II", "III", "IV", "V"};
        return level <= numerals.length ? numerals[level - 1] : Integer.toString(level);
    }

    /** The one the crosshair is on, else the nearest to it, that you can see. */
    private @Nullable LivingEntity target(float partial) {
        Vec3 eye = mc.player.getEyePosition(partial);
        Vec3 look = mc.player.getViewVector(partial);
        Vec3 end = eye.add(look.scale(RANGE));
        LivingEntity on = null;
        double onDistance = Double.MAX_VALUE;
        LivingEntity near = null;
        double nearest = CONE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !this.counts(living) || living.distanceTo(mc.player) > RANGE) {
                continue;
            }
            // the line-of-sight raycast last, and only for one that would win: this runs every frame
            if (living.getBoundingBox().inflate(0.3).clip(eye, end).isPresent()) {
                double distance = living.distanceToSqr(eye);
                if (distance < onDistance && mc.player.hasLineOfSight(living)) {
                    on = living;
                    onDistance = distance;
                }
            } else {
                double cos = living.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
                if (cos > nearest && mc.player.hasLineOfSight(living)) {
                    near = living;
                    nearest = cos;
                }
            }
        }
        return on != null ? on : near;
    }

    private boolean counts(LivingEntity entity) {
        if (entity == mc.player || !entity.isAlive() || entity.isSpectator() || entity.isInvisibleTo(mc.player)) {
            return false;
        }
        String who = this.targets.getCurrentValue();
        return entity instanceof Player ? !"Mobs".equals(who) : entity instanceof Mob && !"Players".equals(who);
    }
}

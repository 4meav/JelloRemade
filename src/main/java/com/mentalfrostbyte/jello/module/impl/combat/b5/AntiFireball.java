package com.mentalfrostbyte.jello.module.impl.combat.b5;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jello only (beta 5, B5-COMBAT): hits ghast and player fireballs flying at you back the way they came, with an ordinary
 * attack (vanilla turns a redirectable projectile round when it is hit). Small blaze fireballs cannot be hit back and are
 * left alone. One hit per "Click delay".
 */
public class AntiFireball extends Module {
    private @Nullable Entity target;
    private int cooldown;

    public AntiFireball() {
        super(ModuleCategory.COMBAT, "AntiFireball", "Hits fireballs flying at you back");
        this.registerSetting(new BooleanSetting("Wind charges", "Also hits wind charges back", false));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the fireball as it is hit", true));
        this.registerSetting(new NumberSetting<Float>("Click delay", "Ticks between two hits", 2.0F, 0.0F, 20.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.target = null;
        this.cooldown = 0;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!event.isPre()) {
            Entity hit = this.target;
            this.target = null;
            if (hit != null && player != null && hit.isAlive()) {
                mc.gameMode.attack(player, hit);
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
                this.cooldown = (int) this.getNumberValueBySettingName("Click delay");
            }
            return;
        }
        this.target = null;
        if (this.cooldown > 0) {
            this.cooldown--;
            return;
        }
        if (player == null || mc.level == null || mc.gameMode == null || !player.isAlive() || mc.gui.screen() != null) {
            return;
        }
        boolean windCharges = this.getBooleanValueFromSettingName("Wind charges");
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof AbstractHurtingProjectile projectile) || !entity.is(EntityTypeTags.REDIRECTABLE_PROJECTILE)
                    || !windCharges && !(entity instanceof Fireball) || projectile.getOwner() == player
                    || !approaching(player, entity) || !player.isWithinEntityInteractionRange(entity, 0.0)) {
                continue;
            }
            double distance = entity.distanceToSqr(player);
            if (distance < bestDistance) {
                best = entity;
                bestDistance = distance;
            }
        }
        if (best == null) {
            return;
        }
        this.target = best;
        if (this.getBooleanValueFromSettingName("Rotate")) {
            CombatHelper.rotate(event, CombatHelper.aim(best.getBoundingBox().getCenter()));
        }
    }

    /** Moving toward you (or still, once it is right next to you). */
    static boolean approaching(LocalPlayer player, Entity entity) {
        Vec3 toPlayer = player.getBoundingBox().getCenter().subtract(entity.position());
        Vec3 motion = entity.getDeltaMovement();
        return motion.lengthSqr() < 1.0E-4 ? toPlayer.lengthSqr() < 9.0 : motion.dot(toPlayer) > 0.0;
    }
}

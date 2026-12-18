package com.mentalfrostbyte.jello.module.impl.combat.b5;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.combat.util.PhysicalKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jello only (beta 5, B5-COMBAT): raises your shield when an arrow or trident is flying at you, or when a player in reach
 * swings at you, and lowers it again a little later. It holds the use key the way you would, so only a shield in either
 * hand counts and food or a bow in the main hand wins (the shield stays down). One raise per "Click delay".
 */
public class AutoShield extends Module {
    /** Ticks of flight checked ahead for an arrow. */
    private static final int LOOKAHEAD = 30;

    private int holdTicks;
    private int cooldown;
    private boolean pressing;

    public AutoShield() {
        super(ModuleCategory.COMBAT, "AutoShield", "Raises your shield at arrows and swings");
        this.registerSetting(new BooleanSetting("Arrows", "Arrows and tridents flying at you", true));
        this.registerSetting(new BooleanSetting("Swings", "Players in reach swinging at you", true));
        this.registerSetting(new NumberSetting<Float>("Reach", "How close a swinging player has to be", 4.0F, 2.0F, 6.0F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Hold", "Ticks the shield stays up after the danger", 6.0F, 1.0F, 20.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Click delay", "Ticks before the shield is raised again", 4.0F, 0.0F, 20.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.release();
        this.holdTicks = 0;
        this.cooldown = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) {
            this.release();
            return;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
        }
        ItemStack shield = shieldStack(player);
        boolean danger = shield != null && !player.getCooldowns().isOnCooldown(shield) && this.danger(player);
        if (danger) {
            if (!this.pressing && this.cooldown > 0) {
                return;
            }
            this.holdTicks = (int) this.getNumberValueBySettingName("Hold");
        } else if (this.holdTicks > 0) {
            this.holdTicks--;
        }

        if (this.holdTicks > 0 && shield != null) {
            if (!this.pressing) {
                this.pressing = true;
                this.cooldown = (int) this.getNumberValueBySettingName("Click delay");
            }
            mc.options.keyUse.setDown(true);
        } else {
            this.release();
        }
    }

    /** Gives the use key back: down only while you hold it yourself. */
    private void release() {
        if (this.pressing) {
            this.pressing = false;
            mc.options.keyUse.setDown(PhysicalKeys.isDown(mc.options.keyUse));
        }
    }

    /** The shield the use key would raise: in the offhand with a main hand that has no use of its own, or in the main hand. */
    private static ItemStack shieldStack(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getUseAnimation() == ItemUseAnimation.BLOCK) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getUseAnimation() == ItemUseAnimation.BLOCK && main.getUseAnimation() == ItemUseAnimation.NONE) {
            return off;
        }
        return null;
    }

    private boolean danger(LocalPlayer player) {
        if (this.getBooleanValueFromSettingName("Arrows")) {
            AABB box = player.getBoundingBox().inflate(0.4);
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity instanceof Projectile projectile && isIncoming(player, projectile)
                        && willHit(projectile.position(), projectile.getDeltaMovement(), box)) {
                    return true;
                }
            }
        }
        if (this.getBooleanValueFromSettingName("Swings")) {
            double reach = this.getNumberValueBySettingName("Reach");
            for (LivingEntity enemy : CombatTargets.enemies(reach + 2.0, false)) {
                if (enemy instanceof Player other && other.getCurrentSwing() != null && facing(other, player)
                        && CombatHelper.distanceToBox(other.getEyePosition(), player.getBoundingBox()) <= reach) {
                    return true;
                }
            }
        }
        return false;
    }

    /** An arrow or trident in flight, not yours. */
    private static boolean isIncoming(LocalPlayer player, Projectile projectile) {
        if (!(projectile instanceof AbstractArrow arrow) || projectile.getOwner() == player) {
            return false;
        }
        return !arrow.onGround() && arrow.getDeltaMovement().lengthSqr() > 0.04;
    }

    /** Steps the projectile along a plain arrow path (drag 0.99, gravity 0.05) and tests each segment against {@code box}. */
    static boolean willHit(Vec3 start, Vec3 velocity, AABB box) {
        Vec3 pos = start;
        Vec3 motion = velocity;
        for (int tick = 0; tick < LOOKAHEAD; tick++) {
            Vec3 next = pos.add(motion);
            if (box.contains(pos) || box.clip(pos, next).isPresent()) {
                return true;
            }
            pos = next;
            motion = motion.scale(0.99).add(0.0, -0.05, 0.0);
            if (pos.y < box.minY - 8.0) {
                return false;
            }
        }
        return false;
    }

    /** {@code attacker} looks at {@code target} within about 30 degrees. */
    private static boolean facing(Player attacker, LocalPlayer target) {
        Vec3 look = attacker.getViewVector(1.0F);
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(attacker.getEyePosition()).normalize();
        return look.dot(toTarget) > 0.86;
    }
}

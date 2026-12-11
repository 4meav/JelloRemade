package com.mentalfrostbyte.jello.module.impl.combat.killaura;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.module.impl.combat.AutoWeapon;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.EventBus;

import java.util.ArrayList;
import java.util.List;

/**
 * One KillAura attack volley. Upstream had this class only for the dead KillAuraOG; the port uses it as KillAura's
 * single attack routine (both the HitEvent path and the tick path run it).
 * <p>
 * The attack itself follows vanilla 26.x {@code Minecraft.startAttack}: the item's minimum-charge gate, then
 * {@code MultiPlayerGameMode.attack} (the {@code ServerboundAttackPacket}, the local attack, the attack-strength
 * reset), then the swing animation plus {@code ServerboundPunchPacket}. Upstream swung before attacking (1.8 order).
 */
public class AttackRunnable implements Runnable {
    private static final Minecraft mc = Minecraft.getInstance();
    public final KillAura killAura;
    private boolean attacked;

    public AttackRunnable(KillAura killAura) {
        this.killAura = killAura;
    }

    /** Whether the last {@link #run()} attacked at least one entity. */
    public boolean hasAttacked() {
        return this.attacked;
    }

    @Override
    public void run() {
        this.attacked = false;
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }

        List<Entity> victims = new ArrayList<>();
        if (this.killAura.getStringSettingValueByName("Mode").equals("Multi")) {
            for (TimedEntity target : KillAura.getTargets(this.killAura)) {
                if (target != null && target.getEntity() != null) {
                    victims.add(target.getEntity());
                }
            }
        } else if (KillAura.targetData != null && KillAura.targetData.getEntity() != null) {
            victims.add(KillAura.targetData.getEntity());
        }

        float range = this.killAura.getNumberValueBySettingName("Range");
        boolean raytrace = this.killAura.getBooleanValueFromSettingName("Raytrace");
        boolean animate = !this.killAura.getBooleanValueFromSettingName("No swing");

        for (Entity entity : victims) {
            if (entity.distanceTo(player) > range) {
                continue;
            }
            // Raytrace: the crosshair pick (done with the aura's server rotation, see RotationService) must hit the
            // target itself.
            if (raytrace && !isPointedAt(entity)) {
                continue;
            }

            // Lower the shield first, whether the aura or the player raised it (vanilla never attacks while using an item).
            if (KillAura.autoBlock.isBlocking()
                    || (player.isUsingItem() && player.getUseItem().has(DataComponents.BLOCKS_ATTACKS))) {
                KillAura.autoBlock.stopAutoBlock();
            }

            AutoWeapon autoWeapon = Client.getInstance().getModule(AutoWeapon.class);
            if (autoWeapon != null && autoWeapon.isEnabled()) {
                autoWeapon.selectWeaponFor(entity);
            }

            if (attackEntity(entity, animate)) {
                this.attacked = true;
            }
        }
    }

    private static boolean isPointedAt(Entity entity) {
        HitResult hitResult = mc.hitResult;
        return hitResult != null
                && hitResult.getType() == HitResult.Type.ENTITY
                && hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() == entity;
    }

    /**
     * Attacks {@code target} the way vanilla does for a left click on an entity, wrapped in
     * {@link EventRayTraceResult} like a player click (upstream's Raytrace path went through {@code clickMouse}, so
     * Criticals, WTap and HitSounds reacted to aura hits; now they do in both paths).
     * <p>
     * {@code animate == false} is "No swing": the punch packet is still sent (the server sees the swing, as upstream's
     * packet-only swing), only the local arm animation is skipped.
     * <p>
     * Returns false when the held item cannot attack yet (minimum attack charge), is a piercing weapon (spears hit
     * along the look vector, not a chosen entity; not supported by the aura) or a listener cancelled the hit.
     */
    public static boolean attackEntity(Entity target, boolean animate) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || player.isSpectator()) {
            return false;
        }

        ItemStack stack = player.getMainHandItem();
        if (player.cannotAttackWithItem(stack, 0) || stack.has(DataComponents.PIERCING_WEAPON)) {
            return false;
        }

        EventRayTraceResult event = new EventRayTraceResult(target, true);
        EventBus.call(event);
        if (event.cancelled) {
            return false;
        }

        mc.gameMode.attack(player, target);
        if (animate) {
            player.swing(InteractionHand.MAIN_HAND, stack.getAttackAnimation(), false);
        }
        player.connection.send(ServerboundPunchPacket.INSTANCE);

        event.unhover();
        EventBus.call(event);
        return true;
    }
}

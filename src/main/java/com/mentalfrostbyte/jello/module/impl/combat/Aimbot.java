package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.aimbot.BasicAimbot;
import com.mentalfrostbyte.jello.module.impl.combat.aimbot.SmoothAimbot;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

/**
 * Turns the camera towards the nearest valid target. Settings and target rules as upstream; the modes do the turning.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class Aimbot extends ModuleWithModuleSettings {
    public Aimbot() {
        super(ModuleCategory.COMBAT, "Aimbot", "Automatically aim at players", new BasicAimbot(), new SmoothAimbot());
        this.registerSetting(new BooleanSetting("Players", "Aim at players", true));
        this.registerSetting(new BooleanSetting("Animals/Monsters", "Aim at animals and monsters", false));
        this.registerSetting(new BooleanSetting("Invisible", "Aim at invisible entites", true));
    }

    /** The closest valid target within {@code maxDistance}, or null. */
    public Entity getTarget(float maxDistance) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return null;
        }

        Entity target = null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (this.isValidTarget(player, entity, maxDistance)
                    && (target == null || player.distanceTo(entity) < player.distanceTo(target))) {
                target = entity;
            }
        }
        return target;
    }

    private boolean isValidTarget(LocalPlayer player, Entity entity, float maxDistance) {
        Client client = Client.getInstance();
        if (entity == player || client.friendManager.isFriend(entity)) {
            return false;
        }
        if (!(entity instanceof LivingEntity living) || entity instanceof ArmorStand) {
            return false;
        }
        if (living.getHealth() == 0.0F || player.distanceTo(entity) > maxDistance || !player.canAttack(living)) {
            return false;
        }
        if (entity instanceof Player) {
            if (!this.getBooleanValueFromSettingName("Players") || client.botManager.isBot(entity)) {
                return false;
            }
        } else if (!this.getBooleanValueFromSettingName("Animals/Monsters")) {
            return false;
        }
        if (!this.getBooleanValueFromSettingName("Invisible") && entity.isInvisible()) {
            return false;
        }
        if (entity.equals(player.getVehicle()) || entity.isInvulnerable()) {
            return false;
        }
        return !(entity instanceof Player other && client.isModuleEnabled(Teams.class) && CombatUtil.arePlayersOnSameTeam(other));
    }
}

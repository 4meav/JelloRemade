package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * While a bow is drawn, aims at the best target with arrow-drop compensation ({@code RotationService.getBowRotations}).
 * "Silent" sends the rotation to the server only; otherwise the camera turns. Settings as upstream.
 * <p>
 * Changes from upstream: the two sorter classes are one {@code Comparator} with a consistent tie-break (upstream's
 * violated the comparator contract on ties).
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class BowAimbot extends Module {
    private List<LivingEntity> targets = new ArrayList<>();

    public BowAimbot() {
        super(ModuleCategory.COMBAT, "BowAimbot", "Automatically aims at players while using a bow");
        this.registerSetting(new ModeSetting("Sort mode", "Sort mode", 0, "Angle", "Range"));
        this.registerSetting(new NumberSetting<Float>("Range", "Range value", 70.0F, 10.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Silent", "Server-sided rotations.", false));
        this.registerSetting(new BooleanSetting("Teams", "Target team", true));
        this.registerSetting(new BooleanSetting("Players", "Target players", true));
        this.registerSetting(new BooleanSetting("Animals/Monsters", "Target animals and monsters", false));
        this.registerSetting(new BooleanSetting("Anti-Bot", "Doesn't target bots", true));
        this.registerSetting(new BooleanSetting("Invisible", "Target invisible entites", true));
    }

    @Override
    public void onDisable() {
        this.targets.clear();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!event.isPre() || player == null) {
            return;
        }

        this.targets = player.getUseItem().getItem() instanceof BowItem
                ? this.findTargets(this.getNumberValueBySettingName("Range"))
                : new ArrayList<>();

        if (!this.targets.isEmpty() && this.getBooleanValueFromSettingName("Silent")) {
            float[] rotation = RotationService.getBowRotations(this.targets.get(0));
            event.setYaw(rotation[0]);
            event.setPitch(rotation[1]);
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || this.getBooleanValueFromSettingName("Silent") || this.targets.isEmpty()) {
            return;
        }
        float[] rotation = RotationService.getBowRotations(this.targets.get(0));
        mc.player.setYRot(rotation[0]);
        mc.player.setXRot(rotation[1]);
    }

    private List<LivingEntity> findTargets(float range) {
        List<LivingEntity> found = new ArrayList<>();
        if (mc.level == null) {
            return found;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && this.isValidTarget(living, range)) {
                found.add(living);
            }
        }

        LocalPlayer player = mc.player;
        Comparator<LivingEntity> byRange = Comparator.comparingDouble(player::distanceTo);
        if ("Angle".equals(this.getStringSettingValueByName("Sort mode"))) {
            found.sort(Comparator.<LivingEntity>comparingDouble(
                    e -> RotationService.angleDiff(RotationService.getEntityRotation(e).yaw, player.getYRot())).thenComparing(byRange));
        } else {
            found.sort(byRange);
        }
        return found;
    }

    private boolean isValidTarget(LivingEntity entity, float range) {
        LocalPlayer player = mc.player;
        Client client = Client.getInstance();
        if (entity == player || client.friendManager.isFriend(entity) || entity instanceof ArmorStand) {
            return false;
        }
        if (entity.getHealth() == 0.0F || player.distanceTo(entity) > range || !player.canAttack(entity)) {
            return false;
        }
        if (entity instanceof Player) {
            if (!this.getBooleanValueFromSettingName("Players")) {
                return false;
            }
            if (this.getBooleanValueFromSettingName("Anti-Bot") && client.botManager.isBot(entity)) {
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
        return !(entity instanceof Player other && !this.getBooleanValueFromSettingName("Teams") && CombatUtil.arePlayersOnSameTeam(other));
    }
}

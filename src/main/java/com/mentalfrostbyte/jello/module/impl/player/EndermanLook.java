package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Controls whether endermen see you staring at them. New module (module wave, player lane). Only the rotation sent to
 * the server changes; your own view does not move.
 * <ul>
 *   <li>Away: when the rotation about to be sent would count as staring at an enderman (the server's own test: your
 *       look within a small cone of its eyes, with a clear line of sight, a bit widened here for safety), the pitch
 *       sent is straight down instead, so it never gets angry. Not needed, and skipped, with a carved pumpkin on.</li>
 *   <li>At: looks at the eyes of the nearest calm enderman in sight within "Range", which makes it come for you (an
 *       enderman farm). Angry ones are left alone.</li>
 * </ul>
 */
public class EndermanLook extends Module {
    /** The server's stare cone is 0.025 (scaled by distance); a little wider so a tick of lag cannot catch you. */
    private static final double SAFE_CONE = 0.05;

    private final ModeSetting mode;
    private final NumberSetting<Float> range;

    public EndermanLook() {
        super(ModuleCategory.PLAYER, "EndermanLook", "Look at endermen, or never look at them");
        this.registerSetting(this.mode = new ModeSetting("Mode", "Away: never anger them. At: stare at them to pull them in", 0, "Away", "At"));
        this.registerSetting(this.range = new NumberSetting<>("Range", "At: how far away an enderman can be", 32.0F, 4.0F, 64.0F, 1.0F));
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || !event.isPre() || player == null || mc.level == null || player.isSpectator()) {
            return;
        }

        if ("At".equals(this.mode.getCurrentValue())) {
            Enderman target = this.nearestCalm(player);
            if (target != null) {
                float[] rotation = ItemModuleUtil.rotationTo(new Vec3(target.getX(), target.getEyeY(), target.getZ()));
                event.setYaw(rotation[0]);
                event.setPitch(rotation[1]);
            }
        } else if (LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player)
                && this.anyStaredAt(player, Entity.calculateViewVector(event.getPitch(), event.getYaw()))) {
            event.setPitch(90.0F);
        }
    }

    /** Whether {@code look} from the player's eyes stares at any enderman in the server's stare range (64 blocks). */
    private boolean anyStaredAt(LocalPlayer player, Vec3 look) {
        for (Enderman enderman : mc.level.getEntitiesOfClass(Enderman.class, player.getBoundingBox().inflate(64.0), Entity::isAlive)) {
            Vec3 toEyes = new Vec3(enderman.getX() - player.getX(), enderman.getEyeY() - player.getEyeY(), enderman.getZ() - player.getZ());
            double distance = toEyes.length();
            if (distance > 0.0 && distance <= 64.0
                    && look.dot(toEyes.normalize()) > 1.0 - SAFE_CONE / distance
                    && player.hasLineOfSight(enderman, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, enderman.getEyeY())) {
                return true;
            }
        }
        return false;
    }

    private @Nullable Enderman nearestCalm(LocalPlayer player) {
        double reach = this.range.getCurrentValue();
        Enderman nearest = null;
        double best = reach * reach;
        AABB box = player.getBoundingBox().inflate(reach);
        for (Enderman enderman : mc.level.getEntitiesOfClass(Enderman.class, box, Entity::isAlive)) {
            double distance = enderman.distanceToSqr(player);
            if (distance < best && !enderman.isCreepy()
                    && player.hasLineOfSight(enderman, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, enderman.getEyeY())) {
                nearest = enderman;
                best = distance;
            }
        }
        return nearest;
    }
}

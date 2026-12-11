package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/BoatFly}: the ridden entity flies at "Speed", up with jump, down with sneak.
 * Upstream swallowed the sneak key (GLFW codes) while airborne so sneaking descended instead of dismounting; here
 * {@link EventMoveInput} clears the sneak input instead (CR-M2-3), which is what dismounting reads on 26.x.
 * <p>Before 1.9 the server moved boats itself (no vehicle-move packet), so on older servers (ViaFabricPlus) BoatFly
 * could only rubber-band: enabling it in such a world says so and turns it off, and it stays idle after a switch to one.
 */
public class BoatFly extends Module {
    private boolean descending;

    public BoatFly() {
        super(ModuleCategory.MOVEMENT, "BoatFly", "Fly with a boat");
        this.registerSetting(new NumberSetting<Float>("Speed", "Fly speed", 4.0F, 0.28F, 10.0F, 0.01F));
    }

    @Override
    public void onEnable() {
        if (mc.player != null && !MovementVersions.clientDrivesBoats(ViaCompat.targetVersion())) {
            if (Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send("BoatFly", "BoatFly needs a 1.9+ server");
            }
            this.setEnabled(false);
            return;
        }
        this.descending = false;
    }

    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        Entity vehicle = mc.player.getVehicle();
        this.descending = event.sneaking && vehicle != null && !vehicle.onGround()
                && MovementVersions.clientDrivesBoats(ViaCompat.targetVersion());
        if (this.descending) {
            event.sneaking = false;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null || !MovementVersions.clientDrivesBoats(ViaCompat.targetVersion())) {
            return;
        }

        float speed = this.getNumberValueBySettingName("Speed");
        double x = 0.0;
        double z = 0.0;
        if (MovementUtil.isMoving()) {
            float yaw = MovementUtil.getYaw();
            x = Math.cos(Math.toRadians(yaw)) * speed;
            z = Math.sin(Math.toRadians(yaw)) * speed;
        }

        double y = mc.options.keyJump.isDown() ? speed : this.descending ? -speed : 0.0;
        vehicle.setYRot(mc.player.getYRot());
        vehicle.setDeltaMovement(x, y, z);
    }
}

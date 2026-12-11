package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of upstream {@code fly/VanillaFly}.
 * <ul>
 *   <li>Sneak capture: upstream cancelled the sneak key press/release events so holding sneak flew down without
 *       crouching. Here {@link EventMoveInput} clears the shift input instead (CR-M2-3) and remembers it.</li>
 *   <li>Upstream read jump with {@code isPressed()} (consumes clicks, so it stuttered on key repeat); {@code isDown()}
 *       here.</li>
 *   <li>Kick bypass: every 30 airborne ticks the move packet goes 0.04 lower, which resets the server's floating
 *       counter. On 1.8 servers (ViaFabricPlus) upstream's branch instead touches the ground by packet: down to the
 *       highest block below in steps of at most 9 blocks, then back up the same way. Each position ends its own tick
 *       (26.x rule; ViaFabricPlus drops the tick ends for old servers). Upstream sent the way down twice; once here.</li>
 * </ul>
 */
public class VanillaFly extends Module {
    private boolean descending;
    private int ticksInAir;

    public VanillaFly() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Regular vanilla fly");
        this.registerSetting(new NumberSetting<>("Speed", "Fly speed", 4.0F, 0.28F, 10.0F, 0.01F));
        this.registerSetting(new BooleanSetting("Kick bypass", "Bypass vanilla kick for flying", true));
    }

    @Override
    public void onEnable() {
        this.descending = false;
        this.ticksInAir = 0;
    }

    @Override
    public void onDisable() {
        if (mc.player == null) {
            return;
        }

        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, -0.08, motion.z);
        MovementUtil.moveInDirection(MovementUtil.getSmartSpeed());
    }

    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        this.descending = event.sneaking;
        event.sneaking = false;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player.onGround() || !this.getBooleanValueFromSettingName("Kick bypass")) {
            return;
        }

        if (this.ticksInAir > 0 && this.ticksInAir % 30 == 0 && !BlockUtil.isAboveBounds(mc.player, 0.01F)) {
            if (!MovementVersions.kickBypassTouchesGround(ViaCompat.targetVersion())) {
                event.setY(event.getY() - 0.04);
            } else if (this.touchGround(event.getX(), event.getY(), event.getZ())) {
                this.ticksInAir = 0;
            }
        }
    }

    /** Upstream's 1.8 kick bypass: ground positions by packet, 9 blocks at a time. False with no ground below. */
    private boolean touchGround(double x, double y, double z) {
        double ground = this.groundBelow();
        if (ground < 0.0) {
            return false;
        }

        List<Double> steps = new ArrayList<>();
        for (double stepY = y; stepY > ground + 9.0; ) {
            stepY -= 9.0;
            steps.add(stepY);
        }
        for (double stepY : steps) {
            sendGroundPosition(x, stepY, z);
        }
        sendGroundPosition(x, ground, z);
        for (int i = steps.size() - 1; i >= 0; i--) {
            sendGroundPosition(x, steps.get(i), z);
        }
        sendGroundPosition(x, y, z);
        return true;
    }

    private static void sendGroundPosition(double x, double y, double z) {
        // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
        mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, true, false));
        mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
    }

    /** Top of the highest collision under the player down to y = 0 (upstream's range), or -1 below y = 1. */
    private double groundBelow() {
        if (mc.player.getY() < 1.0) {
            return -1.0;
        }
        if (mc.player.onGround()) {
            return mc.player.getY();
        }
        AABB box = mc.player.getBoundingBox().expandTowards(0.0, -mc.player.getY(), 0.0);
        double top = -1.0;
        for (VoxelShape shape : mc.level.getBlockCollisions(mc.player, box)) {
            if (!shape.isEmpty()) {
                top = Math.max(top, shape.bounds().maxY);
            }
        }
        return top;
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (!BlockUtil.isAboveBounds(mc.player, 0.01F)) {
            this.ticksInAir++;
        } else {
            this.ticksInAir = 0;
        }

        double speed = this.getNumberValueBySettingName("Speed");
        boolean jump = mc.options.keyJump.isDown();
        double vertical = 0.0;
        if (jump && !this.descending) {
            vertical = speed / 2.0;
        } else if (this.descending && !jump) {
            vertical = -speed / 2.0;
        }

        MovementUtil.setMotion(event, speed);
        event.setY(vertical);
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, vertical, motion.z);
    }
}

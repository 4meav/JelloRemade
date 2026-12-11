package com.mentalfrostbyte.jello.module.impl.movement.longjump;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.LongJump;
import com.mentalfrostbyte.jello.module.impl.movement.Step;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code longjump/NCPLongJump}: a boosted jump whose speed decays per "Speed Mode" for "Duration"
 * air ticks, with an optional scripted glide ({@link LongJump#getNCPBasicY}, {@link LongJump#getNCPHighY}).
 * <ul>
 *   <li>Not ported: the Hypixel self-damage packets (1.8 only, a no-op on modern servers), the Hypixel-and-NoFall Y
 *       alignment on air ticks 8 and 21, and a speed cut that could never run (it tested ground ticks in the air).</li>
 *   <li>"High" still sends the three jump-step positions before the 0.599 jump, as upstream.</li>
 * </ul>
 */
public class NCPLongJump extends Module {
    private int groundTicks;
    private int airTicks;
    private boolean jumped;
    private double strafeSpeed;

    public NCPLongJump() {
        super(ModuleCategory.MOVEMENT, "NCP", "Longjump for NoCheatPlus.");
        this.registerSetting(new NumberSetting<>("Boost", "Longjump boost", 3.0F, 1.0F, 5.0F, 0.01F));
        this.registerSetting(new NumberSetting<>("Duration", "Speed duration", 10.0F, 7.0F, 200.0F, 1.0F));
        this.registerSetting(new ModeSetting("Glide Mode", "The way you will glide", 1, "None", "Basic", "High"));
        this.registerSetting(new ModeSetting("Speed Mode", "The way you will speed", 0, "Basic", "Funcraft", "Hypixel"));
    }

    @Override
    public void onEnable() {
        this.jumped = false;
        this.groundTicks = 0;
    }

    @Override
    public void onDisable() {
        this.jumped = false;
        GameTimer.reset();
        if (mc.player != null) {
            MovementUtil.moveInDirection(MovementUtil.getDumberSpeed() * 0.7);
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        LongJump parent = (LongJump) this.access();
        if (mc.player.onGround()) {
            this.airTicks = 0;
            this.groundTicks++;
            if (this.jumped && event.getY() != 0.599 && parent.getBooleanValueFromSettingName("Auto Disable")) {
                parent.toggle();
                MovementUtil.setMotion(event, MovementUtil.getDumberSpeed() * 0.8);
                return;
            }

            if (Step.updateTicksBeforeStep > 1 && MovementUtil.isMoving()) {
                BlockPos below = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.4, mc.player.getZ());
                boolean border = parent.getBooleanValueFromSettingName("BorderJump") && !BlockUtil.isValidBlockPosition(below) && this.groundTicks > 0;
                boolean auto = parent.getBooleanValueFromSettingName("Auto Jump") && this.groundTicks > (this.jumped ? 1 : 0);
                if (border || auto) {
                    mc.player.jumpFromGround();
                    event.setVector(mc.player.getDeltaMovement());
                }
            }
        } else {
            this.airTicks++;
            this.groundTicks = 0;
            if (this.jumped) {
                this.glide(event, parent);
            }
        }

        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, event.getY(), motion.z);
    }

    private void glide(EventMove event, LongJump parent) {
        double floor = MovementUtil.getDumberSpeed() * 0.95;
        if (this.airTicks == 1) {
            this.strafeSpeed = this.getNumberValueBySettingName("Boost") * 0.4 + MovementUtil.getSpeedBoost() * 0.05;
        } else if (this.airTicks > this.getNumberValueBySettingName("Duration") + MovementUtil.getSpeedBoost()) {
            this.strafeSpeed = floor;
        } else if (this.strafeSpeed > floor) {
            switch (this.getStringSettingValueByName("Speed Mode")) {
                case "Basic" -> this.strafeSpeed *= 0.987;
                case "Funcraft" -> this.strafeSpeed -= 0.0075;
                case "Hypixel" -> this.strafeSpeed -= 0.0079;
                default -> {
                }
            }

            this.strafeSpeed = Math.max(this.strafeSpeed, floor);
        }

        if (mc.player.horizontalCollision || !MovementUtil.isMoving()) {
            this.strafeSpeed = floor;
        }

        MovementUtil.setMotion(event, this.strafeSpeed);
        if (MovementUtil.getJumpBoost() == 0) {
            switch (this.getStringSettingValueByName("Glide Mode")) {
                case "Basic" -> event.setY(parent.getNCPBasicY(this.airTicks));
                case "High" -> event.setY(parent.getNCPHighY(this.airTicks));
                default -> {
                }
            }
        }
    }

    /** EventJump carries no entity (CR-M2-6); on the client only the local player jumps in practice. */
    @EventTarget
    public void onJump(EventJump event) {
        this.jumped = true;
        this.strafeSpeed = MovementUtil.getDumberSpeed();
        event.setStrafeSpeed(this.strafeSpeed);
        event.setY(0.425 + MovementUtil.getJumpBoost() * 0.1);
        if (!"High".equals(this.getStringSettingValueByName("Glide Mode")) || MovementUtil.getJumpBoost() != 0) {
            return;
        }

        float boost = this.getNumberValueBySettingName("Boost");
        event.setY(0.599);
        event.setStrafeSpeed(boost > 1.5F ? 0.28 + boost * 0.1 + MovementUtil.getSmartSpeed() * 0.05 : 0.0);
        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();
        boolean wall = mc.player.horizontalCollision;
        // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
        for (double offset : new double[]{0.425, 0.425 + 0.396, 0.425 + 0.396 - 0.122}) {
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y + offset, z, false, wall));
            mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
        }
    }
}

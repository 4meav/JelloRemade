package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * Port of upstream {@code movement/TargetStrafe}: circles KillAura's target at "Radius", reversing at walls and,
 * per "AntiVoid", at drops to the void. Target from M1's {@code KillAura.targetData/targetEntity}.
 * <ul>
 *   <li>Upstream probed walls with {@code getAllowedMovement} (26.x {@code Entity.collide}), which also fires
 *       EventStep. Here a plain block-collision test of the moved box, raised by the step height, decides.</li>
 *   <li>The void test reaches down to the world's minimum Y instead of 0.</li>
 * </ul>
 */
@InDevelopment
public class TargetStrafe extends Module {
    private int direction = 1;
    private boolean avoidingVoid;

    public TargetStrafe() {
        super(ModuleCategory.MOVEMENT, "TargetStrafe", "Allows you to strafe arround targets with speed");
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Ninja", "Random"));
        this.registerSetting(new NumberSetting<Float>("Radius", "Radius of the circle", 2.0F, 1.0F, 6.0F, 0.01F));
        this.registerSetting(new BooleanSetting("Only speed", "Use target strafe only when speed is enabled", true));
        this.registerSetting(new BooleanSetting("Hold Spacebar", "Use target strafe only when spacebar is held down", true));
        this.registerSetting(new BooleanSetting("Anti Scaffold", "Prevents strafing when scaffolding", true));
        this.registerSetting(new ModeSetting("AntiVoid", "The way you will avoid the void", 0, "Smart", "Halt", "Command", "None")
                .addObserver(setting -> this.avoidingVoid = false));
    }

    @EventTarget
    @LowerPriority
    public void onMove(EventMove event) {
        if (this.getBooleanValueFromSettingName("Hold Spacebar") && !mc.options.keyJump.isDown()) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Anti Scaffold") && Client.getInstance().isModuleEnabled(BlockFly.class)) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Only speed") && !Client.getInstance().getModule(Speed.class).isEnabled2()) {
            return;
        }

        Entity target = killAuraTarget();
        if (target == null) {
            return;
        }

        double speed = Math.sqrt(event.getX() * event.getX() + event.getZ() * event.getZ());
        float radius = this.getNumberValueBySettingName("Radius");
        switch (this.getStringSettingValueByName("Mode")) {
            case "Basic" -> this.circle(target, speed, radius, event);
            case "Ninja" -> this.moveTo(target, (float) Math.toRadians(target.getYHeadRot() - 180.0F), radius, event);
            case "Random" -> this.moveTo(target, (float) (Math.random() * 2.0 * Math.PI), radius, event);
            default -> {
            }
        }
    }

    /**
     * KillAura's current target. TODO(M1): {@code KillAura.targetData != null ? targetData.getEntity() : targetEntity}
     * once M1's KillAura (with those statics) is on main; until then TargetStrafe stays {@code @InDevelopment}.
     */
    private static Entity killAuraTarget() {
        return null;
    }

    /** Ninja/Random: one step straight to a point on the circle (behind the target, or anywhere). */
    private void moveTo(Entity target, float angle, float radius, EventMove event) {
        event.setX(target.getX() - Mth.sin(angle) * radius - mc.player.getX());
        event.setZ(target.getZ() + Mth.cos(angle) * radius - mc.player.getZ());
    }

    private void circle(Entity target, double speed, double radius, EventMove event) {
        double step = speed / (radius * Math.PI * 2.0) * 360.0 * this.direction;
        double angleToPlayer = Math.atan2(mc.player.getZ() - target.getZ(), mc.player.getX() - target.getX()) * 180.0 / Math.PI - 90.0;
        this.aimAlongCircle(target, angleToPlayer + step, speed, radius, event);
        if (this.isBlocked(event.getX(), event.getZ())) {
            this.direction *= -1;
            this.aimAlongCircle(target, angleToPlayer - step, speed, radius, event);
        }

        String antiVoid = this.getStringSettingValueByName("AntiVoid");
        if (!"None".equals(antiVoid)) {
            boolean overVoid = this.isOverVoid(this.nextPosition(event));
            if (!this.avoidingVoid && overVoid && !Client.getInstance().isModuleEnabled(Fly.class)) {
                this.direction *= -1;
                this.avoidingVoid = true;
            } else if (this.avoidingVoid && !overVoid) {
                this.avoidingVoid = false;
            }
        }

        if (this.avoidingVoid && mc.player.distanceTo(target) > radius) {
            if ("Halt".equals(antiVoid)) {
                MoveEvents.setMotion(event, 0.0);
            } else {
                MoveEvents.setMotion(event, speed);
                if ("Smart".equals(antiVoid) && this.isOverVoid(this.nextPosition(event))
                        && !Client.getInstance().isModuleEnabled(Fly.class)) {
                    MoveEvents.setMotion(event, 0.0);
                }
            }
        }
    }

    /** Points the move at the circle position at {@code angleDegrees} around the target, at {@code speed}. */
    private void aimAlongCircle(Entity target, double angleDegrees, double speed, double radius, EventMove event) {
        double angle = Math.toRadians(angleDegrees);
        double dx = target.getX() - Math.sin(angle) * radius - mc.player.getX();
        double dz = target.getZ() + Math.cos(angle) * radius - mc.player.getZ();
        double heading = Math.atan2(dz, dx) - Math.PI / 2.0;
        event.setX(-Math.sin(heading) * speed);
        event.setZ(Math.cos(heading) * speed);
    }

    private Vec3 nextPosition(EventMove event) {
        return mc.player.position().add(event.getX(), event.getY(), event.getZ());
    }

    private boolean isBlocked(double dx, double dz) {
        AABB box = mc.player.getBoundingBox().move(dx, 0.0, dz);
        box = box.setMinY(box.minY + mc.player.maxUpStep());
        return mc.level.getBlockCollisions(mc.player, box).iterator().hasNext();
    }

    /** No block under a 0.3-wide column at {@code pos}, down to the bottom of the world. */
    private boolean isOverVoid(Vec3 pos) {
        double minY = mc.level.getMinY();
        if (mc.player.getY() < minY + 1.0) {
            return true;
        }

        AABB column = new AABB(pos.x - 0.15, minY, pos.z - 0.15, pos.x + 0.15, pos.y + mc.player.getBbHeight(), pos.z + 0.15);
        return !mc.level.getBlockCollisions(mc.player, column).iterator().hasNext();
    }
}

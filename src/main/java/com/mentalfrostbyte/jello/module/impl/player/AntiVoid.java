package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.Fly;
import com.mentalfrostbyte.jello.module.impl.movement.HighJump;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code player/AntiVoid}: after falling "Fall Distance" blocks (over the void, with "Void"), it
 * catches the player.
 * <ul>
 *   <li>Motion: a small upward kick. TP: back to the last block stood on. Legit: freezes and stops sending
 *       positions until the server pulls the player back, then 4 ticks of slow motion.</li>
 *   <li>Hypixel and Cubecraft (P2) sent impossible positions (Y -999, Y 3.2E7), which modern servers answer with a
 *       kick; they act as Motion and keep their names so old configs load.</li>
 *   <li>The void test reaches down to the world's minimum Y instead of 0.</li>
 * </ul>
 */
public class AntiVoid extends Module {
    private double fallen;
    private int freezeTicks;
    private int slowTicks;
    private Vec3 lastSafePosition;

    public AntiVoid() {
        super(ModuleCategory.PLAYER, "AntiVoid", "Avoids you from falling into the void");
        this.registerSetting(new BooleanSetting("Void", "Catch only above void", true));
        this.registerSetting(new NumberSetting<>("Fall Distance", "Fall distance before catching you", 8.0F, 2.0F, 15.0F, 0.5F));
        this.registerSetting(new ModeSetting("Mode", "AntiVoid method", 0, "Hypixel", "Motion", "TP", "Cubecraft", "Legit"));
    }

    @Override
    public void onEnable() {
        this.fallen = 0.0;
        this.slowTicks = 0;
        this.freezeTicks = 0;
        this.lastSafePosition = null;
        this.rememberSafePosition();
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        this.rememberSafePosition();
        if (this.freezeTicks <= 0) {
            if (mc.player.getDeltaMovement().y < -0.08 && !this.isFlying()) {
                this.fallen -= mc.player.getDeltaMovement().y;
            } else if (mc.player.onGround()) {
                this.fallen = 0.0;
            }
        } else {
            MovementUtil.setMotion(event, 0.0);
            event.setY(0.0);
            this.freezeTicks--;
        }

        if (this.fallen > this.getNumberValueBySettingName("Fall Distance") && (!this.getBooleanValueFromSettingName("Void") || this.isOverVoid())) {
            this.fallen = 0.0;
            this.catchPlayer(event);
        }

        if (this.slowTicks > 0) {
            this.slowTicks--;
            MovementUtil.setMotion(event, 0.1);
        }
    }

    /** Legit: no position packets while frozen. */
    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && this.freezeTicks != 0) {
            event.cancelled = true;
        }
    }

    /** Netty thread: the state change runs on the client thread. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            mc.execute(() -> {
                if (this.freezeTicks != 0) {
                    this.freezeTicks = 0;
                    this.slowTicks = 4;
                }
            });
        }
    }

    /** Also runs from {@link #onEnable()}, which the ClickGUI can call with no world loaded (upstream threw there). */
    private void rememberSafePosition() {
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (mc.player.onGround() || BlockUtil.isAboveBounds(mc.player, 0.001F)) {
            this.lastSafePosition = mc.player.position();
        }
    }

    /** Fly (except Cubecraft falling fast) and Hypixel HighJump move the player on purpose. */
    private boolean isFlying() {
        Fly fly = Client.getInstance().getModule(Fly.class);
        HighJump highJump = Client.getInstance().getModule(HighJump.class);
        boolean flying = fly.isEnabled() && !("Cubecraft".equals(fly.getStringSettingValueByName("Type")) && mc.player.getDeltaMovement().y < -0.4);
        return flying || highJump.isEnabled() && "Hypixel".equals(highJump.getStringSettingValueByName("Type"));
    }

    private boolean isOverVoid() {
        double minY = mc.level.getMinY();
        if (mc.player.getY() < minY + 1.0) {
            return true;
        }

        if (mc.player.onGround()) {
            return false;
        }

        AABB box = mc.player.getBoundingBox().expandTowards(0.0, minY - mc.player.getY(), 0.0);
        return !mc.level.getBlockCollisions(mc.player, box).iterator().hasNext();
    }

    private void catchPlayer(EventMove event) {
        switch (this.getStringSettingValueByName("Mode")) {
            case "TP" -> {
                if (this.lastSafePosition != null) {
                    mc.player.setPos(this.lastSafePosition.x, this.lastSafePosition.y, this.lastSafePosition.z);
                    event.cancelled = true;
                }
            }
            case "Legit" -> this.freezeTicks = 200;
            default -> {
                event.setY(0.1);
                Vec3 motion = mc.player.getDeltaMovement();
                mc.player.setDeltaMovement(motion.x, 0.1, motion.z);
            }
        }
    }
}

package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Random;

/**
 * Every "Delay" seconds (with "Only Idle": after that long without your input) it jumps and/or turns a few degrees,
 * alternating left and right so the view does not drift. Either counts as activity for the server's idle kick.
 * New module (no upstream).
 */
public class AntiAFK extends Module {
    private final Random random = new Random();
    private int idleTicks;
    private int ticksSinceAction;
    private float lastYaw;
    private float lastPitch;
    private boolean turnLeft;

    public AntiAFK() {
        super(ModuleCategory.PLAYER, "AntiAFK", "Moves now and then so you are not kicked for being idle");
        this.registerSetting(new NumberSetting<Float>("Delay", "Seconds between moves", 30.0F, 1.0F, 120.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Only Idle", "Only while you have not moved for the delay", true));
        this.registerSetting(new BooleanSetting("Jump", "Jumps", true));
        this.registerSetting(new BooleanSetting("Rotate", "Turns a few degrees", true));
    }

    @Override
    public void onEnable() {
        this.idleTicks = 0;
        this.ticksSinceAction = 0;
        if (mc.player != null) {
            this.lastYaw = mc.player.getYRot();
            this.lastPitch = mc.player.getXRot();
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || !player.isAlive()) {
            return;
        }

        Input keys = player.input.keyPresses;
        boolean input = keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump() || keys.shift()
                || player.getYRot() != this.lastYaw || player.getXRot() != this.lastPitch;
        this.idleTicks = input ? 0 : this.idleTicks + 1;
        this.ticksSinceAction++;

        int delay = (int) (this.getNumberValueBySettingName("Delay") * 20.0F);
        boolean idleEnough = !this.getBooleanValueFromSettingName("Only Idle") || this.idleTicks >= delay;
        if (this.ticksSinceAction >= delay && idleEnough) {
            this.act(player);
            this.ticksSinceAction = 0;
        }

        this.lastYaw = player.getYRot();
        this.lastPitch = player.getXRot();
    }

    private void act(LocalPlayer player) {
        if (this.getBooleanValueFromSettingName("Jump") && player.onGround() && !player.isInWater()) {
            player.jumpFromGround();
        }
        if (this.getBooleanValueFromSettingName("Rotate")) {
            float step = 5.0F + this.random.nextFloat() * 10.0F;
            player.setYRot(player.getYRot() + (this.turnLeft ? -step : step));
            this.turnLeft = !this.turnLeft;
        }
    }
}

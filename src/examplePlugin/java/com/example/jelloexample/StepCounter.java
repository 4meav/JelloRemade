package com.example.jelloexample;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.plugin.api.PluginModule;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.player.LocalPlayer;
import team.sdhq.eventBus.annotations.EventTarget;

/** Counts the blocks the player walks (horizontal distance) while it is on. */
public final class StepCounter extends PluginModule {
    private static volatile double blocks;
    private static volatile boolean active;
    private static volatile long every = 100L;

    private double lastX;
    private double lastZ;
    private boolean hasLast;

    public StepCounter() {
        super(ModuleCategory.MISC, "Step Counter", "Counts the blocks you walk (example plugin)");
        this.registerSetting(new NumberSetting("Milestone", "Blocks between milestones", 100.0F, 10.0F, 1000.0F, 10.0F));
    }

    @Override
    public void onEnable() {
        this.hasLast = false;
        active = true;
    }

    @Override
    public void onDisable() {
        active = false;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (ExamplePlugin.FAIL.equals("event")) {
            throw new IllegalStateException("Test failure in an event (-Djello.examplePlugin.fail=event)");
        }

        LocalPlayer player = mc.player;
        if (player == null) {
            this.hasLast = false;
            return;
        }

        if (this.hasLast) {
            double dx = player.getX() - this.lastX;
            double dz = player.getZ() - this.lastZ;
            double moved = Math.sqrt(dx * dx + dz * dz);
            if (moved < ExamplePlugin.teleportLimit.getCurrentValue()) { // more is a teleport, not a step
                float milestone = Math.max(1.0F, this.getNumberValueBySettingName("Milestone"));
                every = (long) milestone;
                long before = (long) (blocks / milestone);
                blocks += moved;
                long after = (long) (blocks / milestone);
                if (after > before && ExamplePlugin.chatMilestones.getCurrentValue()) {
                    MinecraftUtil.addChatMessage("§7[Step Counter] §f" + (long) (after * milestone) + " blocks walked");
                }
            }
        }
        this.lastX = player.getX();
        this.lastZ = player.getZ();
        this.hasLast = true;
    }

    static long blocks() {
        return (long) blocks;
    }

    /** Blocks between milestones, as the module last used it. */
    static long milestone() {
        return every;
    }

    static void set(double value) {
        blocks = Math.max(0.0, value);
    }

    static void reset() {
        blocks = 0.0;
        ExamplePlugin.context.logger().info("Step count reset");
    }

    static boolean active() {
        return active;
    }
}

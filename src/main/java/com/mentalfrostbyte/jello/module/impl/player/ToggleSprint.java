package com.mentalfrostbyte.jello.module.impl.player;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Jello and Jello Legit): keeps the sprint key held, so you sprint whenever vanilla would let you sprint with the key held
 * (moving forward, enough food, not using an item). It is {@link AutoSprint} without Omni, Keep Sprint and NoJumpDelay,
 * which servers like Hypixel do not allow.
 * <p>Beta 5: it and AutoSprint each turn the other off when turned on; a profile that has both on loads with this one.
 * {@link #turnOff} does the same for Toggle Sneak and Sneak.
 */
public class ToggleSprint extends Module {
    /** True while a profile loads into this module: then {@link #onEnable} leaves AutoSprint to the load. */
    private boolean loading;

    public ToggleSprint() {
        super(ModuleCategory.PLAYER, "ToggleSprint", "Always sprints when you walk forward");
    }

    @Override
    public JsonObject initialize(JsonObject config) {
        this.loading = true;
        try {
            config = super.initialize(config);
        } finally {
            this.loading = false;
        }
        if (this.isEnabled()) {
            turnOff(AutoSprint.class);
        }
        return config;
    }

    @Override
    public void onEnable() {
        if (!this.loading) {
            turnOff(AutoSprint.class);
        }
    }

    /** Turns the module of {@code type} off when it is registered and on (the sprint and sneak pairs). */
    public static void turnOff(Class<? extends Module> type) {
        Client client = Client.getInstance();
        Module other = client == null ? null : client.getModule(type);
        if (other != null && other.isEnabled()) {
            other.setState(false);
        }
    }

    /** True when the module of {@code type} is registered and on. */
    public static boolean on(Class<? extends Module> type) {
        Client client = Client.getInstance();
        Module other = client == null ? null : client.getModule(type);
        return other != null && other.isEnabled();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player != null) {
            MovementKeys.setDown(mc.options.keySprint, true);
        }
    }

    @Override
    public void onDisable() {
        MovementKeys.release(mc.options.keySprint);
    }
}

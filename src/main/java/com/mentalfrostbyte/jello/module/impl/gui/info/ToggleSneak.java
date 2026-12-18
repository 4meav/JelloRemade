package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.impl.player.Sneak;
import com.mentalfrostbyte.jello.module.impl.player.ToggleSprint;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Tap sneak to start sneaking, tap it again to stop, with a "Sneaking (toggled)" line on the HUD. It works like
 * ToggleSprint: it only holds the sneak key down for you, so the server sees an ordinary player holding sneak (no
 * packets of its own; fits Jello Legit).
 * <p>It lets go while you ride (sneak would dismount), fly, or swim (sneak would sink you), and picks up again after;
 * taps then are not counted. Taps in a chat or other screen are not counted either (shift types capitals). A world
 * change or death turns it off. When Minecraft's own "Sneak: Toggle" option is on, that already does this, so the
 * module leaves the key alone and only shows the line.
 */
public class ToggleSneak extends Module {
    private boolean toggled;
    /** The sneak key's physical state last tick, to see taps. */
    private boolean wasDown;
    /** True while this module holds the key. */
    private boolean holding;
    private ClientLevel level;
    /** True while a profile loads into this module: then {@link #onEnable} leaves Sneak to the load. */
    private boolean loading;

    public ToggleSneak() {
        super(ModuleCategory.GUI, "Toggle Sneak", "Tap sneak to start or stop sneaking");
        HudRegistry.register(new InfoText(this, "sigma.togglesneak", SigmaHudElement.Anchor.BOTTOM_LEFT, () -> 10, () -> 10, 18, 18, false,
                this::line, () -> InfoText.Line.of(JelloText.t("modtext.togglesneak.sneaking", "Sneaking"), JelloText.t("modtext.togglesneak.toggled", "(toggled)"))));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }
        KeyMapping sneak = mc.options.keyShift;
        if (mc.level != this.level || !mc.player.isAlive()) {
            this.level = mc.level;
            this.toggled = false;
        }

        boolean down = MovementKeys.isPhysicallyDown(sneak);
        boolean tap = down && !this.wasDown;
        this.wasDown = down;
        if (this.vanillaToggle()) {
            this.toggled = false;
        } else if (tap && mc.gui.screen() == null && !this.paused()) {
            this.toggled = !this.toggled;
        }

        boolean hold = this.toggled && !this.paused();
        if (hold) {
            MovementKeys.setDown(sneak, true);
        } else if (this.holding) {
            MovementKeys.release(sneak);
        }
        this.holding = hold;
    }

    /** Sneak and Toggle Sneak each turn the other off (beta 5); a profile that has both on loads with this one. */
    @Override
    public JsonObject initialize(JsonObject config) {
        this.loading = true;
        try {
            config = super.initialize(config);
        } finally {
            this.loading = false;
        }
        if (this.isEnabled()) {
            ToggleSprint.turnOff(Sneak.class);
        }
        return config;
    }

    @Override
    public void onEnable() {
        if (!this.loading) {
            ToggleSprint.turnOff(Sneak.class);
        }
    }

    @Override
    public void onDisable() {
        if (this.holding) {
            MovementKeys.release(mc.options.keyShift);
        }
        this.holding = false;
        this.toggled = false;
    }

    private boolean vanillaToggle() {
        return mc.options.toggleCrouch().get();
    }

    /** Where holding sneak would do something else: dismount, fly down, sink. */
    private boolean paused() {
        return mc.player.isPassenger() || mc.player.getAbilities().flying || mc.player.isInLiquid();
    }

    private InfoText.Line line() {
        if (mc.player == null || HudState.isHudHidden()) {
            return null;
        }
        if (this.vanillaToggle()) {
            // Minecraft's own toggle: the key reads down while it is toggled on and not held
            boolean toggledByVanilla = mc.options.keyShift.isDown() && !MovementKeys.isPhysicallyDown(mc.options.keyShift);
            return toggledByVanilla ? InfoText.Line.of(JelloText.t("modtext.togglesneak.sneaking", "Sneaking"), JelloText.t("modtext.togglesneak.toggled", "(toggled)")) : null;
        }
        if (!this.toggled) {
            return null;
        }
        return InfoText.Line.of(JelloText.t("modtext.togglesneak.sneaking", "Sneaking"), this.paused() ? JelloText.t("modtext.togglesneak.paused", "(paused)") : JelloText.t("modtext.togglesneak.toggled", "(toggled)"));
    }
}

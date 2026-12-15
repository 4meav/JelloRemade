package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.KeyMapping;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * New (Jello Legit): clicks per second for the attack and use buttons, in a KeyStrokes-styled box under the left
 * HUD column. It only counts the player's own presses; it never clicks.
 */
public class CPSCounter extends Module {
    private static final int WIDTH = 150;
    private static final int HEIGHT = 30;
    private static final long WINDOW_MS = 1000L;

    private final Deque<Long> leftClicks = new ArrayDeque<>();
    private final Deque<Long> rightClicks = new ArrayDeque<>();
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.cpscounter");

    public CPSCounter() {
        super(ModuleCategory.GUI, "CPS", "Shows your clicks per second");
        this.registerSetting(new BooleanSetting("Right click", "Also count right clicks", true));
        HudRegistry.register(this.hudElement);
    }

    @Override
    public void onDisable() {
        this.leftClicks.clear();
        this.rightClicks.clear();
    }

    @EventTarget
    public void onKeyPress(EventKeyPress event) {
        if (!this.isEnabled() || mc.player == null || event.isPressed()) {
            return;
        }

        long now = System.currentTimeMillis();
        if (event.getKey() == keyCode(mc.options.keyAttack)) {
            this.leftClicks.addLast(now);
        } else if (event.getKey() == keyCode(mc.options.keyUse)) {
            this.rightClicks.addLast(now);
        }
    }

    @EventTarget
    public void onRender(EventRender2DOffset event) {
        if (!this.isEnabled() || mc.player == null || HudState.isDebugOpen() || HudState.isHudHidden() || !this.hudElement.isShown()) {
            return;
        }

        long now = System.currentTimeMillis();
        int left = count(this.leftClicks, now);
        int right = count(this.rightClicks, now);
        String text = this.getBooleanValueFromSettingName("Right click") ? left + " | " + right + " CPS" : left + " CPS";

        int stackY = event.getYOffset();
        boolean moved = this.hudElement.track(HudCanvas.sigma(10), stackY, HudCanvas.sigma(WIDTH), HudCanvas.sigma(HEIGHT));
        this.hudElement.pushPlacement();
        HudCanvas.draw(c -> draw(c, text, 10, Math.round(stackY / HudCanvas.k())));
        this.hudElement.popPlacement();
        if (!moved) {
            event.addOffset(HudCanvas.sigma(HEIGHT + 10));
        }
    }

    private static void draw(Ui6Canvas c, String text, int x, int y) {
        if (HudLook.six()) {
            HudLook.card(c, x, y, WIDTH, HEIGHT);
        } else {
            c.rect(x, y, WIDTH, HEIGHT, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            HudLook.softShadow(c, x, y, WIDTH, HEIGHT, 10.0F, 0.75F);
        }
        Ui6Font font = HudLook.text();
        c.text(font, text, x + (WIDTH - (int) font.width(text, 18)) / 2, y + (HEIGHT - (int) font.lineHeight(18)) / 2, 18,
                HudLook.color("cps.text", 0xFFFEFEFE, 0xFFFFFFFF));
    }

    private static int count(Deque<Long> clicks, long now) {
        while (!clicks.isEmpty() && now - clicks.peekFirst() > WINDOW_MS) {
            clicks.pollFirst();
        }
        return clicks.size();
    }

    /** The bound key as the GLFW code {@code EventKeyPress} carries (mouse buttons are small codes), as KeyStrokes does. */
    private static int keyCode(KeyMapping mapping) {
        return KeyManager.toGlfwKey(((KeyMappingAccessor) mapping).sigma$getKey().getName());
    }
}

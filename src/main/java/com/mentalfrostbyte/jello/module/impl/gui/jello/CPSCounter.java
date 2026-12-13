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
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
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

        int x = 10;
        int y = event.getYOffset();
        boolean moved = this.hudElement.track(x, y, WIDTH, HEIGHT);
        this.hudElement.pushPlacement();

        RenderUtil.drawRoundedRect((float) x, (float) y, (float) (x + WIDTH), (float) (y + HEIGHT),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
        RenderUtil.drawRoundedRect((float) x, (float) y, (float) WIDTH, (float) HEIGHT, 10.0F, 0.75F);
        RenderUtil.drawString(
                ResourceRegistry.JelloLightFont18,
                (float) (x + (WIDTH - ResourceRegistry.JelloLightFont18.getWidth(text)) / 2),
                (float) (y + (HEIGHT - ResourceRegistry.JelloLightFont18.getHeight()) / 2),
                text,
                ClientColors.LIGHT_GREYISH_BLUE.getColor()
        );

        this.hudElement.popPlacement();
        if (!moved) {
            event.addOffset(HEIGHT + 10);
        }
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

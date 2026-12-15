package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Iterator;

/**
 * Port of upstream {@code module/impl/gui/jello/KeyStrokes} (f07acc6b). Verbatim except:
 * <ul>
 *   <li>{@code KeyBinding.keyCode.getKeyCode()} → {@link KeyMappingAccessor} ({@code KeyMapping.key} is protected);
 *       its name goes through {@code KeyManager.toGlfwKey}, giving the GLFW code {@code EventKeyPress} carries.</li>
 *   <li>The enum read {@code mc.gameSettings} in its constructor arguments at class-init time; 26.3 options do not
 *       exist that early in every path, so the bind is resolved lazily in {@link Keystroke#getKeyBinding()} (the
 *       upstream method already did this).</li>
 *   <li>HUD-editor placement wrapper; the block is 150 x 150 (upstream reserved 160 of yOffset).</li>
 * </ul>
 * The blur path uses {@code GuiManager.getGuiBlur()} (not the HQ flag), as upstream did. Drawn on UI 6 in logical
 * units, following the style switch.
 */
public class KeyStrokes extends Module {
    public int xBase = 10;
    public int yBase = 260;
    public ArrayList<KeyAnimationData> animations = new ArrayList<>();
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.keystrokes");

    public KeyStrokes() {
        super(ModuleCategory.GUI, "KeyStrokes", "Shows what keybind you are pressing");
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    public Keystroke getKeyStrokeForKey(int key) {
        Keystroke[] keystrokes = Keystroke.values();
        for (Keystroke keystroke : keystrokes) {
            assert keystroke.getKeyBinding() != null;
            if (key == keyCode(keystroke.getKeyBinding())) {
                return keystroke;
            }
        }
        return null;
    }

    /**
     * The bound key as a 1.16 (GLFW) key code, the space of {@code EventKeyPress} and {@code RenderUtil.getKeyName}.
     * Translated by name, as lane A's input mixins do, so keyboard keys and mouse buttons both match.
     */
    private static int keyCode(KeyMapping mapping) {
        return KeyManager.toGlfwKey(((KeyMappingAccessor) mapping).sigma$getKey().getName());
    }

    @EventTarget
    public void onRender(EventRender2DOffset event) {
        if (this.isEnabled() && mc.player != null) {
            if (!HudState.isDebugOpen()) {
                if (!HudState.isHudHidden() && this.hudElement.isShown()) {
                    int stackY = event.getYOffset();
                    this.yBase = Math.round(stackY / HudCanvas.k());
                    boolean moved = this.hudElement.track(HudCanvas.sigma(this.xBase), stackY,
                            HudCanvas.sigma(2 * 51 + 48), HudCanvas.sigma(2 * 51 + 48));
                    this.hudElement.pushPlacement();
                    HudCanvas.draw(this::draw);
                    this.hudElement.popPlacement();
                    if (!moved) {
                        event.addOffset(HudCanvas.sigma(160));
                    }
                }
            }
        }
    }

    /**
     * The keys and their press ripples (logical units). Jello 5: the old square keys, blurred with "GUI blur" on; Jello 6:
     * glass keys that fill with the accent while held and flash on release.
     */
    private void draw(Ui6Canvas c) {
        boolean six = HudLook.six();
        boolean blur = GuiManager.get().getGuiBlur();
        for (Keystroke keystroke : Keystroke.values()) {
            KeyPosition topLeftKey = keystroke.getTopLeftPosition();
            KeyPosition bottomRightKey = keystroke.getBottomRightPosition();
            int x = this.xBase + topLeftKey.x;
            int y = this.yBase + topLeftKey.y;
            int width = bottomRightKey.x;
            int height = bottomRightKey.y;

            String keyName = RenderUtil.getKeyName(keyCode(keystroke.getKeyBinding()));
            if (keystroke.getKeyBinding() != mc.options.keyAttack) {
                if (keystroke.getKeyBinding() == mc.options.keyUse) {
                    keyName = "R";
                }
            } else {
                keyName = "L";
            }

            boolean down = keystroke.getKeyBinding().isDown();
            if (six) {
                HudLook.card(c, x, y, width, height);
                if (down) {
                    c.roundRect(x, y, width, height, HudLook.cardRadius(height), HudLook.alpha(Ui6Theme.accent(), 0.85F));
                }
            } else {
                float opacity = blur ? 0.5F : 1.0F;
                if (blur) {
                    c.glass(x, y, width, height, 0.0F, HudLook.HQ_PANEL);
                }
                c.rect(x, y, width, height, RenderUtil2.applyAlpha(
                        (down ? ClientColors.LIGHT_GREYISH_BLUE : ClientColors.DEEP_TEAL).getColor(), 0.5F * opacity));
                HudLook.softShadow(c, x, y, width, height, 10.0F, 0.75F * opacity);
            }

            Ui6Font font = HudLook.text();
            c.text(font, keyName, x + (width - (int) font.width(keyName, 18)) / 2, y + 12, 18,
                    HudLook.color("keystrokes.text", 0xFFFEFEFE, 0xFFFFFFFF));
        }

        Iterator<KeyAnimationData> iter = this.animations.iterator();

        while (iter.hasNext()) {
            KeyAnimationData animationData = iter.next();
            Keystroke keyStroke = animationData.keyStroke;
            KeyPosition topLeftPosition = keyStroke.getTopLeftPosition();
            KeyPosition bottomRightPosition = keyStroke.getBottomRightPosition();
            int x = this.xBase + topLeftPosition.x;
            int y = this.yBase + topLeftPosition.y;
            float maxAnimPercent = 0.7F;
            int duplicates = 0;

            for (KeyAnimationData animationData1 : this.animations) {
                if (animationData1.keyStroke.equals(keyStroke)) {
                    duplicates++;
                }
            }

            if (keyStroke.getKeyBinding().isDown() && animationData.animation.calcPercent() >= maxAnimPercent && duplicates < 2) {
                animationData.animation.updateStartTime(maxAnimPercent);
            }

            float animPercent = animationData.animation.calcPercent();
            float alpha = (1.0F - animPercent * (0.5F + animPercent * 0.5F)) * 0.8F;
            if (six) {
                c.roundRect(x, y, bottomRightPosition.x, bottomRightPosition.y, HudLook.cardRadius(bottomRightPosition.y),
                        HudLook.alpha(0xFFFFFF, alpha * 0.4F));
            } else {
                c.push();
                c.clip(x, y, bottomRightPosition.x, bottomRightPosition.y);
                c.circle(x + bottomRightPosition.x / 2, y + bottomRightPosition.y / 2,
                        (float) (bottomRightPosition.x - 4) * animPercent + 3.0F,
                        RenderUtil2.applyAlpha(blur ? -1 : -5658199, alpha));
                c.pop();
            }
            if (animationData.animation.calcPercent() == 1.0F) {
                iter.remove();
            }
        }
    }

    @EventTarget
    public void onKeyPress(EventKeyPress event) {
        if (this.isEnabled() && mc.player != null) {
            if (this.getKeyStrokeForKey(event.getKey()) != null && !event.isPressed()) {
                this.animations.add(new KeyAnimationData(this.getKeyStrokeForKey(event.getKey())));
            }
        }
    }

    public enum Keystroke {
        Left(0.0F, 1.0F),
        Right(2.0F, 1.0F),
        Forward(1.0F, 0.0F),
        Back(1.0F, 1.0F),
        Attack(0.0F, 2.0F, 74),
        UseItem(1.02F, 2.0F, 73);

        public final float positionX;
        public final float positionY;
        public int width = 48;
        public int height = 48;
        public int padding = 3;

        Keystroke(float positionX, float positionY) {
            this.positionX = positionX;
            this.positionY = positionY;
        }

        Keystroke(float positionX, float positionY, int width) {
            this.positionX = positionX;
            this.positionY = positionY;
            this.width = width;
        }

        public KeyPosition getTopLeftPosition() {
            return new KeyPosition(
                    this, (int) (this.positionX * (float) (this.width + this.padding)), (int) (this.positionY * (float) (this.height + this.padding))
            );
        }

        public KeyPosition getBottomRightPosition() {
            return new KeyPosition(this, this.width, this.height);
        }

        public KeyMapping getKeyBinding() {
            Minecraft mc = Minecraft.getInstance();
            return switch (this) {
                case Left -> mc.options.keyLeft;
                case Right -> mc.options.keyRight;
                case Forward -> mc.options.keyUp;
                case Back -> mc.options.keyDown;
                case Attack -> mc.options.keyAttack;
                case UseItem -> mc.options.keyUse;
            };
        }
    }

    public static class KeyAnimationData {
        public Keystroke keyStroke;
        public Animation animation;

        public KeyAnimationData(Keystroke keyStroke) {
            this.animation = new Animation(300, 0);
            this.keyStroke = keyStroke;
        }
    }

    public static class KeyPosition {
        public int x;
        public int y;
        public final Keystroke keystroke;

        public KeyPosition(Keystroke keystroke, int x, int y) {
            this.keystroke = keystroke;
            this.x = x;
            this.y = y;
        }
    }
}

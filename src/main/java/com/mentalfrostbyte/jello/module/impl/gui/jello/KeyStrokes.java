package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.hud.HudBlur;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.BlurEngine;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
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
 * The blur path uses {@code GuiManager.getGuiBlur()} (not the HQ flag), as upstream did.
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
                    this.yBase = event.getYOffset();
                    boolean moved = this.hudElement.track(this.xBase, this.yBase, 2 * 51 + 48, 2 * 51 + 48);
                    this.hudElement.pushPlacement();
                    if (GuiManager.get().getGuiBlur()) {
                        for (Keystroke keystroke : Keystroke.values()) {
                            KeyPosition topLeftKey = keystroke.getTopLeftPosition();
                            KeyPosition bottomRightKey = keystroke.getBottomRightPosition();
                            // This scissor and drawBlur take screen coordinates (outside the matrix): add the editor shift.
                            int dx = this.hudElement.shiftX();
                            int dy = this.hudElement.shiftY();
                            RenderUtil.drawBlurredBackground(
                                    this.xBase + topLeftKey.x + dx,
                                    this.yBase + topLeftKey.y + dy,
                                    this.xBase + topLeftKey.x + bottomRightKey.x + dx,
                                    this.yBase + topLeftKey.y + bottomRightKey.y + dy
                            );
                            BlurEngine.drawBlur(this.xBase + topLeftKey.x + dx, this.yBase + topLeftKey.y + dy, bottomRightKey.x, bottomRightKey.y);
                            HudBlur.endBlur();
                            RenderUtil.restoreScissor();
                        }
                    }

                    for (Keystroke keystroke : Keystroke.values()) {
                        KeyPosition topLeftKey = keystroke.getTopLeftPosition();
                        KeyPosition bottomRightKey = keystroke.getBottomRightPosition();
                        float topLeftOpacityMul = 1.0F;
                        float bottomRightOpacityMul = 1.0F;
                        if (GuiManager.get().getGuiBlur()) {
                            bottomRightOpacityMul = 0.5F;
                            topLeftOpacityMul = 0.5F;
                        }

                        String keyName = RenderUtil.getKeyName(keyCode(keystroke.getKeyBinding()));
                        if (keystroke.getKeyBinding() != mc.options.keyAttack) {
                            if (keystroke.getKeyBinding() == mc.options.keyUse) {
                                keyName = "R";
                            }
                        } else {
                            keyName = "L";
                        }

                        if (keystroke.getKeyBinding().isDown()) {
                            RenderUtil.drawRoundedRect(
                                    (float) (this.xBase + topLeftKey.x),
                                    (float) (this.yBase + topLeftKey.y),
                                    (float) (this.xBase + topLeftKey.x + bottomRightKey.x),
                                    (float) (this.yBase + topLeftKey.y + bottomRightKey.y),
                                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F * topLeftOpacityMul)
                            );
                        } else {
                            RenderUtil.drawRoundedRect(
                                    (float) (this.xBase + topLeftKey.x),
                                    (float) (this.yBase + topLeftKey.y),
                                    (float) (this.xBase + topLeftKey.x + bottomRightKey.x),
                                    (float) (this.yBase + topLeftKey.y + bottomRightKey.y),
                                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * topLeftOpacityMul)
                            );
                        }

                        RenderUtil.drawRoundedRect(
                                (float) (this.xBase + topLeftKey.x),
                                (float) (this.yBase + topLeftKey.y),
                                (float) bottomRightKey.x,
                                (float) bottomRightKey.y,
                                10.0F,
                                0.75F * bottomRightOpacityMul
                        );
                        RenderUtil.drawString(
                                ResourceRegistry.JelloLightFont18,
                                (float) (this.xBase + topLeftKey.x + (bottomRightKey.x - ResourceRegistry.JelloLightFont18.getWidth(keyName)) / 2),
                                (float) (this.yBase + topLeftKey.y + 12),
                                keyName,
                                ClientColors.LIGHT_GREYISH_BLUE.getColor()
                        );
                    }

                    Iterator<KeyAnimationData> iter = this.animations.iterator();

                    while (iter.hasNext()) {
                        KeyAnimationData animationData = iter.next();
                        Keystroke keyStroke = animationData.keyStroke;
                        KeyPosition topLeftPosition = keyStroke.getTopLeftPosition();
                        KeyPosition bottomRightPosition = keyStroke.getBottomRightPosition();
                        RenderUtil.drawBlurredBackground(
                                this.xBase + topLeftPosition.x,
                                this.yBase + topLeftPosition.y,
                                this.xBase + topLeftPosition.x + bottomRightPosition.x,
                                this.yBase + topLeftPosition.y + bottomRightPosition.y
                        );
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
                        int color = RenderUtil2.applyAlpha(-5658199, alpha);
                        if (GuiManager.get().getGuiBlur()) {
                            color = RenderUtil2.applyAlpha(-1, alpha);
                        }

                        RenderUtil.drawFilledArc(
                                (float) (this.xBase + topLeftPosition.x + bottomRightPosition.x / 2),
                                (float) (this.yBase + topLeftPosition.y + bottomRightPosition.y / 2),
                                (float) (bottomRightPosition.x - 4) * animPercent + 4.0F,
                                color
                        );
                        RenderUtil.restoreScissor();
                        if (animationData.animation.calcPercent() == 1.0F) {
                            iter.remove();
                        }
                    }

                    this.hudElement.popPlacement();
                    if (!moved) {
                        event.addOffset(160);
                    }
                }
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

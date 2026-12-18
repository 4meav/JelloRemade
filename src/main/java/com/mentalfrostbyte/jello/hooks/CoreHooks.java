package com.mentalfrostbyte.jello.hooks;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.AbstractLevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * Event sites that go through Fabric API callbacks rather than mixins (lane A; the mixins are in
 * {@code com.mentalfrostbyte.mixin.core}). Registered once from {@code SigmaMod}.
 */
public final class CoreHooks {
    private static final Identifier RENDER_2D_CUSTOM = Identifier.fromNamespaceAndPath("sigma", "render_2d_custom");

    private static @Nullable AbstractLevelRenderContext levelContext;

    private CoreHooks() {
    }

    public static void register() {
        // Lane B's world pass: runs inside the GL 1.x world-mode frame after the level render, before the hand.
        SigmaFrame.addWorldPassListener(() -> render3D(null));
        HudCompat.attachElementBefore(VanillaHudElements.CROSSHAIR, RENDER_2D_CUSTOM, (graphics, deltaTracker) -> render2DCustom(graphics));
    }

    /**
     * The level pass's context while {@link EventRender3D} runs (pose stack, camera, level state), else null. For
     * lane B's world-mode frame and for {@code worldToScreen}.
     */
    public static @Nullable AbstractLevelRenderContext levelContext() {
        return levelContext;
    }

    /**
     * E06 {@link EventRender3D}: at the end of the main level pass, before the hand. Skipped like the old hook when
     * {@link Client#dontRenderHand} is set or there is no player.
     * <p>
     * Called from lane B's {@link SigmaFrame#addWorldPassListener world pass}, so module draws run inside the GL 1.x
     * world-mode frame (camera-rotation modelview, level projection; see docs/COMPAT_PORTING.md "World mode").
     */
    private static void render3D(@Nullable AbstractLevelRenderContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        if (Client.dontRenderHand || minecraft.player == null || minecraft.level == null) {
            return;
        }

        levelContext = context;
        try {
            EventBus.call(new EventRender3D());
        } finally {
            levelContext = null;
        }
    }

    /**
     * E22 {@link EventRender2DCustom}: an under-HUD 2D layer inside a Sigma HUD frame, before the crosshair and hotbar.
     * Vanilla's camera overlays (vignette, pumpkin, portal) are one element now, so the layer draws above the pumpkin
     * overlay too. Hidden with the HUD (F1), as before.
     */
    private static void render2DCustom(GuiGraphicsExtractor graphics) {
        if (!EventBus.hasListeners(EventRender2DCustom.class)) {
            return;
        }

        SigmaFrame.begin(graphics, true);
        try {
            EventBus.call(new EventRender2DCustom());
        } finally {
            SigmaFrame.end();
        }
    }
}

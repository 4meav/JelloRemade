package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.hud.dev.HudCapture;
import com.mentalfrostbyte.jello.hud.dev.UiPerf;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.hud.elements.HudElements;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import team.sdhq.eventBus.EventBus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * The Sigma HUD pass (plan 3.2, research 04 6.8), registered as the last Fabric HUD element so it draws over the
 * vanilla HUD and under any screen, as in 1.16:
 * <ol>
 *   <li>watermark ({@link Watermark}, from 1.16 {@code GuiManager.renderWatermark})</li>
 *   <li>{@code EventRender2DOffset}: the ported Sigma HUD modules, with {@code yOffset} stacking</li>
 *   <li>{@link HudRegistry} elements from other lanes (C8), at their saved or default place, by layer</li>
 *   <li>notifications (C7), last, so toasts stay on top</li>
 * </ol>
 * 1.16 drew notifications as one more {@code EventRender2DOffset} listener (HashMap order); drawing them explicitly
 * last keeps them on top regardless of the new bus's registration order.
 */
public final class SigmaHudPass {
    private static final Comparator<SigmaHudElement> BY_LAYER = Comparator.comparingInt(element -> HudLayoutStore.get(element).layer());
    public static final Identifier ID = Identifier.fromNamespaceAndPath("sigma", "hud");

    private SigmaHudPass() {
    }

    private static boolean initialized;
    /** The module stack's event while it is being called, for {@link ModuleHudElement} (resized stack members). */
    private static EventRender2DOffset currentOffset;

    static EventRender2DOffset currentOffset() {
        return currentOffset;
    }

    /**
     * Loads {@code hud.json} and registers the pass. Idempotent: {@code NotificationManager.init()} calls it, and
     * Client.start may call it too.
     */
    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        HudLayoutStore.load();
        HudCompat.addLast(ID, SigmaHudPass::extract);
        HudElements.register();
        HudEditorScreen.registerScreen();
        HudCapture.init();
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
        UiPerf.begin(UiPerf.HUD);
        SigmaFrame.begin(graphics, true);
        try {
            UiPerf.begin(UiPerf.HUD_WATERMARK);
            Watermark.draw();
            UiPerf.end(UiPerf.HUD_WATERMARK);
            UiPerf.begin(UiPerf.HUD_MODULES);
            EventRender2DOffset offset = new EventRender2DOffset();
            currentOffset = offset;
            try {
                EventBus.call(offset);
            } finally {
                currentOffset = null;
            }
            HudColumn.layout(offset.getYOffset());
            UiPerf.end(UiPerf.HUD_MODULES);
            UiPerf.begin(UiPerf.HUD_ELEMENTS);
            drawElements(partialTicks);
            UiPerf.end(UiPerf.HUD_ELEMENTS);
            UiPerf.begin(UiPerf.HUD_NOTIFS);
            NotificationManager notifications = Client.getInstance().notificationManager;
            if (notifications != null) {
                notifications.render();
            }
            UiPerf.end(UiPerf.HUD_NOTIFS);
        } finally {
            SigmaFrame.end();
            UiPerf.end(UiPerf.HUD);
        }
    }

    private static void drawElements(float partialTicks) {
        if (HudState.isHudHidden()) {
            return;
        }

        List<SigmaHudElement> elements = new ArrayList<>();
        for (SigmaHudElement element : HudRegistry.all()) {
            if (element instanceof ModuleHudElement || !element.isVisible()) {
                continue;
            }
            if (element.hideInDebug() && HudState.isDebugOpen()) {
                continue;
            }
            if (HudLayoutStore.get(element).shown()) {
                elements.add(element);
            }
        }
        // Stable sort: equal layers keep registration order.
        elements.sort(BY_LAYER);

        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        for (SigmaHudElement element : elements) {
            HudLayout layout = HudLayoutStore.get(element);
            SigmaHudElement.Size size = element.size();
            int width = size.width();
            int height = size.height();
            int x = layout.resolveX(screenWidth, width);
            int y = layout.resolveY(screenHeight, height);
            GL11.glPushMatrix();
            GL11.glTranslatef((float) x, (float) y, 0.0F);
            if (layout.scale() != 1.0F) {
                // the editor's size, about the element's top-left; resolveX/Y already placed the scaled box inside the window
                GL11.glScalef(layout.scale(), layout.scale(), 1.0F);
            }
            try {
                element.render(partialTicks);
            } catch (RuntimeException e) {
                Client.logger.error("HUD element {} failed to render", element.id(), e);
            } finally {
                GL11.glPopMatrix();
            }
        }
    }
}

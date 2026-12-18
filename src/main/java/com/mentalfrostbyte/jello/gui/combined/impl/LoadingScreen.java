package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mojang.blaze3d.platform.Window;
import org.newdawn.slick.opengl.Texture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Util;
import com.mentalfrostbyte.compat.gl.GL11;

import java.util.Optional;
import java.util.function.Consumer;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Sigma's resource-reload overlay. {@code GuiManager.replaceVanillaOverlay} (called from
 * {@code mixin.gui.GuiMixin} on {@code Gui.setOverlay}) installs it in place of vanilla's
 * {@code LoadingOverlay}.
 *
 * <p>PORT: extends {@link LoadingOverlay} (was {@code LoadingGui}) so that the
 * {@code instanceof LoadingOverlay} checks in {@code Minecraft} that queue a second reload still
 * hold. Vanilla's drawing and {@code tick()} are fully overridden.
 */
public class LoadingScreen extends LoadingOverlay {

    private final Minecraft client;
    private final ReloadInstance reloadMonitor;
    private final Consumer<Optional<Throwable>> exceptionHandler;
    private final boolean reloading;

    public static Texture sigmaLogo;
    public static Texture back;
    public static Texture background;

    private float progress;
    private long applyCompleteTime = -1L;
    private long prepareCompleteTime = -1L;

    public LoadingScreen(Minecraft client, ReloadInstance monitor, Consumer<Optional<Throwable>> exceptionHandler, boolean reloading) {
        super(client, monitor, exceptionHandler, reloading);
        this.client = client;
        this.reloadMonitor = monitor;
        this.exceptionHandler = exceptionHandler;
        this.reloading = reloading;

        loadTextures();
    }

    /**
     * Loads {@link #sigmaLogo}, {@link #back} and {@link #background} straight from the jar, once.
     * <p>
     * PORT: the old constructor loaded them (again on every reload, leaking the previous ones). They are
     * also what {@code SwitchScreen} draws, and the startup reload may keep vanilla's overlay
     * ({@code GuiManager.replaceVanillaOverlay}), so GuiManager also calls this at startup.
     */
    public static void loadTextures() {
        if (sigmaLogo == null) {
            sigmaLogo = Resources.loadTexture("com/mentalfrostbyte/gui/resources/sigma/logo.png");
            back = Resources.loadTexture("com/mentalfrostbyte/gui/resources/loading/back.png");
            background = Resources.createScaledAndProcessedTexture2("com/mentalfrostbyte/gui/resources/loading/back.png", 0.25F, 25);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float delta = graphics.partialTicks();
        long var9 = Util.getMillis();
        // PORT: 1.16 waited for IAsyncReloader.asyncPartDone(); 26.3's ReloadInstance has no such stage,
        // so (like 26.3's own LoadingOverlay) the prepare timer starts on the first frame.
        if (this.reloading && this.prepareCompleteTime == -1L) {
            this.prepareCompleteTime = var9;
        }

        float var11 = this.applyCompleteTime > -1L ? (float)(var9 - this.applyCompleteTime) / 200.0F : -1.0F;
        float var13 = 1.0F;
        float var16 = this.reloadMonitor.getActualProgress();
        this.progress = this.progress * 0.95F + var16 * 0.050000012F;
        SigmaFrame.begin(graphics, false);
        try {
            GL11.glPushMatrix();
            // PORT: the old overlay ran in vanilla's GUI-scaled matrix and scaled by
            // 1 / (guiScale * framebuffer/window) to get back to Sigma pixels. SigmaFrame already
            // provides Sigma pixel units, so that scale is gone.
            xd(var13, this.progress);
            GL11.glPopMatrix();
        } finally {
            SigmaFrame.end();
        }

        if (var11 >= 2.0F) {
            this.client.gui.setOverlay(null);
        }
    }

    /**
     * PORT: 26.3 finishes a reload from {@code Overlay.tick()}, not from the render pass, so the old
     * finish block moved here; its condition is unchanged. Also replaces {@code LoadingOverlay.tick()},
     * which would otherwise call {@code onFinish} a second time.
     */
    @Override
    public void tick() {
        float var12 = this.prepareCompleteTime > -1L ? (float)(Util.getMillis() - this.prepareCompleteTime) / 100.0F : -1.0F;
        if (this.applyCompleteTime == -1L && this.reloadMonitor.isDone() && (!this.reloading || var12 >= 2.0F)) {
            try {
                this.reloadMonitor.checkExceptions();
                this.exceptionHandler.accept(Optional.empty());
            } catch (Throwable var20) {
                this.exceptionHandler.accept(Optional.of(var20));
            }

            this.applyCompleteTime = Util.getMillis();
            if (this.client.gui.screen() != null) {
                Window window = this.client.getWindow();
                this.client.gui.screen().init(window.getGuiScaledWidth(), window.getGuiScaledHeight());
            }
        }
    }

    public static void xd(float bgOpacity, float var1) {
        int screenWidth = Minecraft.getInstance().getWindow().getScreenWidth();
        int screenHeight = Minecraft.getInstance().getWindow().getScreenHeight();
        GuiUx.image(0.0F, 0.0F, screenWidth, screenHeight, background, bgOpacity);
        GuiUx.box(0.0F, 0.0F, screenWidth, screenHeight, RenderUtil2.applyAlpha(0, 0.75F));
        int var4 = 455;
        int var5 = 78;
        int var6 = (screenWidth - var4) / 2;
        int var7 = Math.round((float)((screenHeight - var5) / 2) - 14.0F * bgOpacity);
        float var8 = 0.75F + bgOpacity * bgOpacity * bgOpacity * bgOpacity * 0.25F;
        GL11.glPushMatrix();
        GL11.glTranslatef((float)(screenWidth / 2), (float)(screenHeight / 2), 0.0F);
        GL11.glScalef(var8, var8, 0.0F);
        GL11.glTranslatef((float)(-screenWidth / 2), (float)(-screenHeight / 2), 0.0F);
        GuiUx.image(var6, var7, var4, var5, sigmaLogo, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), bgOpacity));
        float var9 = Math.min(1.0F, var1 * 1.02F);
        int barY = var7 + var5 + 80;
        // The splash is the original in both styles (user, 2026-12-16): only the wordmark changed.
        if (bgOpacity == 1.0F) {
            GuiUx.round(var6, barY, var4, 20.0F, 10.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.3F * bgOpacity));
            GuiUx.round(var6 + 1, barY + 1, var4 - 2, 18.0F, 9.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), bgOpacity));
        }

        GuiUx.round(var6 + 2, barY + 2, (int)((float)(var4 - 4) * var9), 16.0F, 8.0F,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.9F * bgOpacity));
        // b5-splash: "Starting Jello Legit" (a remembered mode, or the mode just picked) takes the line slot; the plugin
        // safe-mode line goes under it.
        ModeStart.sampleCtrl();
        float starting = ModeStart.drawStartingLines(screenWidth / 2.0F, barY + 52, bgOpacity);
        safeModeLine(screenWidth / 2.0F, barY + 55 + (starting > 0.0F ? starting + 14.0F : 0.0F), bgOpacity);
        GL11.glPopMatrix();
    }

    /**
     * Under the bar while plugins are installed (lane j6-plugins): "Hold Shift to start with plugins off" until the mode
     * is picked, or, once Shift was held (or the launcher asked), that this start is in safe mode.
     */
    private static void safeModeLine(float centerX, float y, float opacity) {
        if (!PluginManager.hasPlugins() || opacity <= 0.0F) {
            return;
        }
        int white = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        if (PluginManager.safeModeAsked()) {
            TrueTypeFont title = ResourceRegistry.JelloLightFont20;
            TrueTypeFont line = ResourceRegistry.JelloLightFont18;
            String head = JelloText.t("loading.safe.head", "Safe mode: plugins stay off this time");
            String sub = PluginManager.safeModeByFlag() ? JelloText.t("loading.safe.byFlag", "Started in safe mode. A normal start runs them again.")
                    : JelloText.t("loading.safe.byShift", "Shift was held. The next start is normal again.");
            int icon = 22;
            float headW = icon + 10 + GuiUx.width(title, head);
            float x = centerX - headW / 2.0F;
            UxIcons.SHIELD.draw(x + icon / 2.0F, y + title.getHeight() / 2.0F, icon, RenderUtil2.applyAlpha(0xFF8CC4FF, opacity));
            GuiUx.text(title, x + icon + 10, y, head, RenderUtil2.applyAlpha(white, opacity));
            GuiUx.text(line, centerX - GuiUx.width(line, sub) / 2.0F, y + title.getHeight() + 8, sub, RenderUtil2.applyAlpha(white, 0.62F * opacity));
        } else if (PluginManager.safeModeOpen()) {
            TrueTypeFont font = ResourceRegistry.JelloLightFont18;
            String[] hold = JelloText.t("loading.safe.hold", "Hold {0} to start with plugins off", "\u0001").split("\u0001", 2);
            String before = hold[0];
            String key = JelloText.t("loading.safe.shiftKey", "Shift");
            String after = hold.length > 1 ? hold[1] : "";
            float capPad = 8.0F;
            float capW = GuiUx.width(font, key) + 2 * capPad;
            float total = GuiUx.width(font, before) + capW + GuiUx.width(font, after);
            float x = centerX - total / 2.0F;
            int dim = RenderUtil2.applyAlpha(white, 0.62F * opacity);
            GuiUx.text(font, x, y, before, dim);
            x += GuiUx.width(font, before);
            UxRender.roundStroke(x, y - 2, capW, font.getHeight() + 4, 5.0F, 1.0F, RenderUtil2.applyAlpha(white, 0.35F * opacity));
            GuiUx.text(font, x + capPad, y, key, RenderUtil2.applyAlpha(white, 0.85F * opacity));
            x += capW;
            GuiUx.text(font, x, y, after, dim);
        }
    }
}

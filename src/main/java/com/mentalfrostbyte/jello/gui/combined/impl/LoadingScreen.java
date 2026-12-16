package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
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
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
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
        if (GuiUx.six()) {
            bar6(var6, barY, var4, var9, bgOpacity);
        } else {
            if (bgOpacity == 1.0F) {
                GuiUx.round(var6, barY, var4, 20.0F, 10.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.3F * bgOpacity));
                GuiUx.round(var6 + 1, barY + 1, var4 - 2, 18.0F, 9.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), bgOpacity));
            }

            GuiUx.round(var6 + 2, barY + 2, (int)((float)(var4 - 4) * var9), 16.0F, 8.0F,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.9F * bgOpacity));
        }
        GL11.glPopMatrix();
    }

    /** Jello 6's progress bar: a thinner track with the accent filling it over its own glow, centred on the old bar. */
    private static void bar6(float x, float y, float width, float progress, float opacity) {
        float top = y + 6.0F;
        float height = 8.0F;
        float filled = Math.max(height, width * progress);
        int accent = GuiUx.accent();
        GuiUx.round(x, top, width, height, height / 2.0F, GuiUx.alpha(0xFFFFFF, 0.18F * opacity));
        if (progress > 0.0F) {
            GuiUx.draw(c -> c.glow(x, top, filled, height, height / 2.0F, 14.0F, GuiUx.alpha(accent, 0.6F * opacity)));
            GuiUx.round(x, top, filled, height, height / 2.0F, GuiUx.alpha(accent, opacity));
        }
    }
}

package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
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
            sigmaLogo = Resources.loadTexture("com/mentalfrostbyte/gui/resources/jello/logo_wide.png");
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
        GL11.glEnable(3008);
        GL11.glEnable(3042);
        RenderUtil.drawImage(0.0F, 0.0F, (float) Minecraft.getInstance().getWindow().getScreenWidth(), (float) Minecraft.getInstance().getWindow().getScreenHeight(), background, bgOpacity);
        RenderUtil.drawRoundedRect2(0.0F, 0.0F, (float) Minecraft.getInstance().getWindow().getScreenWidth(), (float) Minecraft.getInstance().getWindow().getScreenHeight(), RenderUtil2.applyAlpha(0, 0.75F));
        int var4 = 455;
        int var5 = 78;
        int var6 = (Minecraft.getInstance().getWindow().getScreenWidth() - var4) / 2;
        int var7 = Math.round((float)((Minecraft.getInstance().getWindow().getScreenHeight() - var5) / 2) - 14.0F * bgOpacity);
        float var8 = 0.75F + bgOpacity * bgOpacity * bgOpacity * bgOpacity * 0.25F;
        GL11.glPushMatrix();
        GL11.glTranslatef((float)(Minecraft.getInstance().getWindow().getScreenWidth() / 2), (float)(Minecraft.getInstance().getWindow().getScreenHeight() / 2), 0.0F);
        GL11.glScalef(var8, var8, 0.0F);
        GL11.glTranslatef((float)(-Minecraft.getInstance().getWindow().getScreenWidth() / 2), (float)(-Minecraft.getInstance().getWindow().getScreenHeight() / 2), 0.0F);
        RenderUtil.drawImage((float)var6, (float)var7, (float)var4, (float)var5, sigmaLogo, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), bgOpacity));
        float var9 = Math.min(1.0F, var1 * 1.02F);
        float var11 = 80;
        if (bgOpacity == 1.0F) {
            RenderUtil.drawRoundedRect(
                    (float)var6, var7 + var5 + var11, (float)var4, 20.0F, 10.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.3F * bgOpacity)
            );
            RenderUtil.drawRoundedRect(
                    (float)(var6 + 1),
					var7 + var5 + var11 + 1,
                    (float)(var4 - 2),
                    18.0F,
                    9.0F,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), bgOpacity)
            );
        }

        RenderUtil.drawRoundedRect(
                (float)(var6 + 2),
				var7 + var5 + var11 + 2,
                (float)((int)((float)(var4 - 4) * var9)),
                16.0F,
                8.0F,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.9F * bgOpacity)
        );
        GL11.glPopMatrix();
    }
}

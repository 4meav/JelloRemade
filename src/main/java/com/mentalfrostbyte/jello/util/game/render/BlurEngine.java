package com.mentalfrostbyte.jello.util.game.render;

import com.mentalfrostbyte.compat.gl.Blur116;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * The "HQ in-game blur" of 1.16: GUI elements report the screen area they cover with {@link #drawBlur}; at the end of
 * the next world pass (1.16: the lowest-priority {@code EventRender3D} listener, so the world drawing of the other
 * listeners is included) the level is blurred with the two-pass {@code blur} chain at radius 35, and
 * {@link #endBlur()} draws that blurred level under the current element, clipped by its scissor.
 * <p>
 * The blur covers the whole framebuffer instead of the reported area extended by 35 units: inside the elements the
 * result is the same, since both passes only read the unextended level around them.
 */
public class BlurEngine {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Smallest x and y of the reported areas this frame (1.16 started from the framebuffer size). */
    public static int frameBuffWidth = Integer.MAX_VALUE;
    public static int frameBuffHeight = Integer.MAX_VALUE;
    /** Largest right and bottom edges of the reported areas this frame. */
    public static int screenWidth = 0;
    public static int screenHeight = 0;

    public void init() {
        EventBus.register(this);
        SigmaFrame.addWorldPassListener(this::on3DRender);
    }

    public static void drawBlur(int var0, int var1, int var2, int var3) {
        frameBuffWidth = Math.min(var0, frameBuffWidth);
        frameBuffHeight = Math.min(var1, frameBuffHeight);
        screenWidth = Math.max(var0 + var2, screenWidth);
        screenHeight = Math.max(var1 + var3, screenHeight);
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.packet instanceof ClientboundContainerClosePacket) {
            RenderUtil2.resetShaders();
        }
    }

    /** 1.16 {@code on3DRender(EventRender3D)}, run in the world pass. */
    public void on3DRender() {
        if (GuiManager.get().getHqIngameBlur() && frameBuffWidth < screenWidth && frameBuffHeight < screenHeight) {
            SigmaFrame.afterWorldPass(() -> Blur116.captureHq(mc.gameRenderer.mainRenderTarget(), 35));
        }

        frameBuffWidth = Integer.MAX_VALUE;
        frameBuffHeight = Integer.MAX_VALUE;
        screenWidth = 0;
        screenHeight = 0;
    }

    public static void endBlur() {
        GpuTextureView frameBuff = Blur116.hqView();
        if (frameBuff != null) {
            GL11.glPushMatrix();
            GuiBridge.drawRenderTarget(frameBuff);
            GL11.glPopMatrix();
            RenderSystem116.clear(256, false);
            RenderSystem116.matrixMode(GL11.GL_PROJECTION);
            RenderSystem116.loadIdentity();
            RenderSystem116.ortho(
                    0.0,
                    (double) mc.getWindow().getWidth() / mc.getWindow().getGuiScale(),
                    (double) mc.getWindow().getHeight() / mc.getWindow().getGuiScale(),
                    0.0,
                    1000.0,
                    3000.0
            );
            RenderSystem116.matrixMode(GL11.GL_MODELVIEW);
            RenderSystem116.loadIdentity();
            RenderSystem116.translatef(0.0F, 0.0F, -2000.0F);
            GL11.glScaled(
                    1.0 / mc.getWindow().getGuiScale() * (double) SigmaFrame.scaleFactor, 1.0 / mc.getWindow().getGuiScale() * (double) SigmaFrame.scaleFactor, 1.0
            );
        }
    }
}

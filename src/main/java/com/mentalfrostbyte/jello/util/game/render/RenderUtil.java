package com.mentalfrostbyte.jello.util.game.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import org.newdawn.slick.opengl.TextureImpl;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.compat.gl.Tessellator116;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.keybind.Keys;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.lwjgl.BufferUtils;
import org.newdawn.slick.Color;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;

import java.awt.*;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Stack;

import static com.mentalfrostbyte.compat.gl.GL11.GL_SCISSOR_TEST;

/**
 * Sigma's 2D drawing helpers, ported verbatim on top of the compat GL layer ({@code compat.gl}).
 * <p>
 * {@link #method11477(int)} and {@link #useEntityOutlineMask(Class2329)} are new (lane B).
 * The dead {@code drawCircle(boolean, ...)} (KillAuraOG has its own copy) is not ported.
 */
public class RenderUtil {
    public static boolean stencilOpInProgress = false;

    private static final Stack<IntBuffer> buffer = new Stack<>();
    public static boolean field18461 = false;
    /** Scratch vectors for {@link #projectToScreen} (were PlayerUtil.field24951/field24952 in 1.16). */
    private static final float[] PROJECT_IN = new float[4];
    private static final float[] PROJECT_OUT = new float[4];

    public static void restoreScissor() {
        if (buffer.isEmpty()) {
            GL11.glDisable(GL_SCISSOR_TEST);
        } else {
            IntBuffer var2 = buffer.pop();
            GL11.glScissor(var2.get(0), var2.get(1), var2.get(2), var2.get(3));
        }
    }

    public static void drawBlurredBackground(int var0, int var1, int var2, int var3) {
        startScissor(var0, var1, var2, var3, false);
    }

    public static void method11436(float var0, float var1, float var2, int var3) {
        method11445(var0, var1, 0.0F, 360.0F, var2 - 1.0F, var3);
    }

    public static void method11445(float var0, float var1, float var2, float var3, float var4, int var5) {
        method11446(var0, var1, var2, var3, var4, var4, var5);
    }

    public static float getGuiScaleFactor() {
        return (float) Minecraft.getInstance().getWindow().getGuiScale();
    }

    public static void drawRect(double var0, double var2, double var4, double var6, int var8) {
        drawRect((float) var0, (float) var2, (float) var4, (float) var6, var8);
    }

    public static void drawRect2(float var0, float var1, float var2, float var3, int var4) {
        drawRect(var0, var1, var0 + var2, var1 + var3, var4);
    }

    public static void drawImage2(float var0, float var1, float var2, float var3, Texture var4, int var5,
                                  boolean var6) {
        drawImage(var0, var1, var2, var3, var4, var5, 0.0F, 0.0F, (float) var4.getImageWidth(),
                (float) var4.getImageHeight(), var6);
    }

    public static void method11476() {
        GL11.glPushMatrix();
        resetDepthBuffer();
        GL11.glEnable(2960);
        GL11.glColorMask(false, false, false, false);
        GL11.glDepthMask(false);
        GL11.glStencilFunc(512, 1, 1);
        GL11.glStencilOp(7681, 7680, 7680);
        GL11.glStencilMask(1);
        GL11.glClear(1024);
        field18461 = true;
    }

    public static void method11477(Class2329 var0) {
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        GL11.glStencilMask(0);
        GL11.glStencilFunc(var0 != Class2329.field15940 ? 517 : 514, 1, 1);
    }

    /**
     * {@link #method11477(Class2329)} with the stencil function passed directly: {@code 514} (GL_EQUAL, draw inside
     * the mask) or {@code 517} (GL_NOTEQUAL, draw outside it).
     */
    public static void method11477(int stencilFunc) {
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        GL11.glStencilMask(0);
        GL11.glStencilFunc(stencilFunc, 1, 1);
    }

    /**
     * New (R4, Jello Shadow ESP): replaces {@code method11476()} + re-rendering the entities into the stencil +
     * {@code method11477(mode)}. In world mode the mask becomes the silhouettes vanilla drew into its entity outline
     * target this frame (entities that glow, e.g. through {@code EntityGlow}); then draws are tested against it as
     * after {@code method11477(mode)}. Close with {@link #method11478()}.
     */
    public static void useEntityOutlineMask(Class2329 mode) {
        GL11.glPushMatrix();
        GL11.glEnable(2960);
        SigmaFrame.useEntityOutlineMask();
        method11477(mode);
    }

    /**
     * New (CR-M6-4), the 1.16 InfoHUD {@code drawEntityOnScreen}: the entity as it is in the world (own body and head
     * rotation, no camera rotation), feet at ({@code x}, {@code y}), {@code scale} units per block, drawn through
     * vanilla's GUI entity renderer in the current Sigma frame.
     */
    public static void drawEntityOnScreen(int x, int y, int scale, LivingEntity entity) {
        GuiBridge.drawEntity((float) x, (float) y, (float) scale, entity);
    }

    public static void method11478() {
        GL11.glStencilMask(-1);
        GL11.glDisable(2960);
        GL11.glPopMatrix();
        field18461 = false;
    }

    public static void method11446(float var0, float var1, float var2, float var3, float var4, float var5, int var6) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        float var9 = 0.0F;
        if (var2 > var3) {
            var9 = var3;
            var3 = var2;
            var2 = var9;
        }
    }

    /**
     * The item's GUI model scaled into {@code width x height} at ({@code posX}, {@code posY}), without count or bar.
     * 1.16's GUI-lighting and lightmap calls are part of the item bridge ({@link GuiBridge#renderItemIntoGui}).
     */
    public static void drawItem(ItemStack itemStack, int posX, int posY, int width, int height) {
        if (itemStack != null) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) posX, (float) posY, 0.0F);
            GL11.glScalef((float) width / 16.0F, (float) height / 16.0F, 0.0F);
            if (itemStack.getCount() == 0) {
                itemStack = new ItemStack(itemStack.getItem());
            }

            RenderSystem116.enableColorMaterial();
            RenderSystem116.disableLighting();
            RenderSystem116.enableBlend();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glDepthFunc(519);
            GuiBridge.renderItemIntoGui(itemStack, 0, 0);
            GL11.glDepthFunc(515);
            GL11.glPopMatrix();
            GL11.glAlphaFunc(519, 0.0F);
            RenderSystem116.disableDepthTest();
            TextureImpl.unbind();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }
    }

    /**
     * Transforms 2D coordinates using the current OpenGL model view matrix and applies scaling.
     * This method is typically used for converting screen coordinates to scaled OpenGL coordinates.
     *
     * @param x The x-coordinate to transform.
     * @param y The y-coordinate to transform.
     * @return A float array containing two elements:
     * [0] The transformed and scaled x-coordinate.
     * [1] The transformed and scaled y-coordinate.
     */
    /** The modelview matrix read by {@link #screenCoordinatesToOpenGLCoordinates} and {@link #startScissor}, reused (render thread). */
    private static final float[] MODELVIEW = new float[16];

    public static float[] screenCoordinatesToOpenGLCoordinates(int x, int y) {
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, MODELVIEW);
        return new float[]{toWindow(MODELVIEW, x, y, 0, getGuiScaleFactor()), toWindow(MODELVIEW, x, y, 1, getGuiScaleFactor())};
    }

    /**
     * One window coordinate of the GUI point (x, y) through modelview {@code m}: {@code row} 0 is x, 1 is y. The same
     * arithmetic, in the same order, as the old FloatBuffer version.
     */
    static float toWindow(float[] m, int x, int y, int row, float scale) {
        float var5 = m[row] * (float) x + m[4 + row] * (float) y + m[8 + row] * 0.0F + m[12 + row];
        float var7 = m[3] * (float) x + m[7] * (float) y + m[11] * 0.0F + m[15];
        var5 /= var7;
        return (float) Math.round(var5 * scale);
    }

    public static void method11430(double var0, double var2, double var4, double var6, double var8, int var10, int var11) {
        drawRect(var0 + var8, var2 + var8, var4 - var8, var6 - var8, var10);
        drawRect(var0 + var8, var2, var4 - var8, var2 + var8, var11);
        drawRect(var0, var2, var0 + var8, var6, var11);
        drawRect(var4 - var8, var2, var4, var6, var11);
        drawRect(var0 + var8, var6 - var8, var4 - var8, var6, var11);
    }

    public static void startScissor(int x, int y, int width, int height, boolean scale) {
        if (!scale) {
            x = (int) ((float) x * SigmaFrame.scaleFactor);
            y = (int) ((float) y * SigmaFrame.scaleFactor);
            width = (int) ((float) width * SigmaFrame.scaleFactor);
            height = (int) ((float) height * SigmaFrame.scaleFactor);
        } else {
            // One matrix read for both corners: nothing changes the modelview in between.
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, MODELVIEW);
            int x0 = (int) toWindow(MODELVIEW, x, y, 0, getGuiScaleFactor());
            int y0 = (int) toWindow(MODELVIEW, x, y, 1, getGuiScaleFactor());
            int x1 = (int) toWindow(MODELVIEW, width, height, 0, getGuiScaleFactor());
            int y1 = (int) toWindow(MODELVIEW, width, height, 1, getGuiScaleFactor());
            x = x0;
            y = y0;
            width = x1;
            height = y1;
        }

        if (GL11.glIsEnabled(GL_SCISSOR_TEST)) {
            IntBuffer var17 = BufferUtils.createIntBuffer(16);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, var17);
            buffer.push(var17);
            int var18 = var17.get(0);
            int var9 = Minecraft.getInstance().getWindow().getHeight() - var17.get(1) - var17.get(3);
            int var10 = var18 + var17.get(2);
            int var11 = var9 + var17.get(3);
            if (x < var18) {
                x = var18;
            }

            if (y < var9) {
                y = var9;
            }

            if (width > var10) {
                width = var10;
            }

            if (height > var11) {
                height = var11;
            }

            if (y > height) {
                height = y;
            }

            if (x > width) {
                width = x;
            }
        }

        int adjustedY = Minecraft.getInstance().getWindow().getHeight() - height;
        int width2 = width - x;
        int height2 = height - y;
        GL11.glEnable(GL_SCISSOR_TEST);
        if (width2 >= 0 && height2 >= 0) {
            GL11.glScissor(x, adjustedY, width2, height2);
        }
    }

    public static void drawRect(float var0, float var1, float var2, float var3, int var4) {
        if (var0 < var2) {
            int var7 = (int) var0;
            var0 = var2;
            var2 = (float) var7;
        }

        if (var1 < var3) {
            int var13 = (int) var1;
            var1 = var3;
            var3 = (float) var13;
        }

        float var14 = (float) (var4 >> 24 & 0xFF) / 255.0F;
        float var8 = (float) (var4 >> 16 & 0xFF) / 255.0F;
        float var9 = (float) (var4 >> 8 & 0xFF) / 255.0F;
        float var10 = (float) (var4 & 0xFF) / 255.0F;
        Tessellator116 var11 = Tessellator116.getInstance();
        Tessellator116.Builder var12 = var11.getBuffer();

        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();

        // Corrected blend function with proper factors
        RenderSystem116.blendFuncSeparate(
                RenderSystem116.SourceFactor.SRC_ALPHA,
                RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA,
                RenderSystem116.SourceFactor.ONE,
                RenderSystem116.DestFactor.ZERO
        );

        RenderSystem116.color4f(var8, var9, var10, var14);

        var12.begin(7, Tessellator116.POSITION);
        var12.pos(var0, var3, 0.0).endVertex();
        var12.pos(var2, var3, 0.0).endVertex();
        var12.pos(var2, var1, 0.0).endVertex();
        var12.pos(var0, var1, 0.0).endVertex();

        var11.draw();

        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }


    public static void drawImage(float x, float y, float width, float height, Texture tex, float alphaValue) {
        drawImage(x, y, width, height, tex, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alphaValue));
    }

    public static void drawImage(float x, float y, float width, float height, Texture texture) {
        drawImage(x, y, width, height, texture, -1);
    }

    public static void drawImage(float x, float y, float width, float height, Texture texture, int color) {
        drawImage(x, y, width, height, texture, color, 0.0F, 0.0F, (float) texture.getImageWidth(), (float) texture.getImageHeight(), true);
    }

    public static void drawImage(float x, float y, float width, float height, Texture texture, int color, boolean linearFiltering) {
        drawImage(x, y, width, height, texture, color, 0.0F, 0.0F, (float) texture.getImageWidth(), (float) texture.getImageHeight(), linearFiltering);
    }

    public static void drawImage(float x, float y, float width, float height, Texture texture, int color, float tlX, float tlY, float siW, float siH) {
        drawImage(x, y, width, height, texture, color, tlX, tlY, siW, siH, true);
    }

    /**
     * Draws a sub-image of a texture to the screen.
     *
     * @param x               The x-coordinate of the top-left corner of the image.
     * @param y               The y-coordinate of the top-left corner of the image.
     * @param width           The width of the image.
     * @param height          The height of the image.
     * @param texture         The texture to draw from.
     * @param color           The color to draw the image in, represented as an integer.
     * @param tlX             The x-coordinate of the top-left corner of the sub-image within the texture.
     * @param tlY             The y-coordinate of the top-left corner of the sub-image within the texture.
     * @param siW             The width of the sub-image.
     * @param siH             The height of the sub-image.
     * @param linearFiltering Whether to use linear filtering for the texture.
     */
    public static void drawImage(float x, float y, float width, float height, Texture texture, int color, float tlX, float tlY, float siW, float siH, boolean linearFiltering) {
        if (texture != null) {
            RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
            GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
            x = (float) Math.round(x);
            width = (float) Math.round(width);
            y = (float) Math.round(y);
            height = (float) Math.round(height);
            float a = (float) (color >> 24 & 0xFF) / 255.0F;
            float r = (float) (color >> 16 & 0xFF) / 255.0F;
            float g = (float) (color >> 8 & 0xFF) / 255.0F;
            float b = (float) (color & 0xFF) / 255.0F;
            RenderSystem116.enableBlend();
            RenderSystem116.disableTexture();
            RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
            RenderSystem116.color4f(r, g, b, a);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            texture.bind();
            float var17 = width / (float) texture.getTextureWidth() / (width / (float) texture.getImageWidth());
            float var18 = height / (float) texture.getTextureHeight() / (height / (float) texture.getImageHeight());
            float var19 = siW / (float) texture.getImageWidth() * var17;
            float var20 = siH / (float) texture.getImageHeight() * var18;
            float var21 = tlX / (float) texture.getImageWidth() * var17;
            float var22 = tlY / (float) texture.getImageHeight() * var18;
            if (!linearFiltering) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            } else {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            }

            GL11.glBegin(7);
            GL11.glTexCoord2f(var21, var22);
            GL11.glVertex2f(x, y);
            GL11.glTexCoord2f(var21, var22 + var20);
            GL11.glVertex2f(x, y + height);
            GL11.glTexCoord2f(var21 + var19, var22 + var20);
            GL11.glVertex2f(x + width, y + height);
            GL11.glTexCoord2f(var21 + var19, var22);
            GL11.glVertex2f(x + width, y);
            GL11.glEnd();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_BLEND);
            RenderSystem116.enableTexture();
            RenderSystem116.disableBlend();
        }
    }

    public static void drawRoundedRect2(float x, float y, float width, float height, int color) {
        drawRoundedRect(x, y, x + width, y + height, color);
    }

    public static void drawRoundedRect(float x, float y, float width, float height, float size, int color) {
        drawRoundedRect(x, y + size, x + width, y + height - size, color);
        drawRoundedRect(x + size, y, x + width - size, y + size, color);
        drawRoundedRect(x + size, y + height - size, x + width - size, y + height, color);
        drawBlurredBackground(x, y, x + size, y + size);
        drawCircle(x + size, y + size, size * 2.0F, color);
        restoreScissor();
        drawBlurredBackground(x + width - size, y, x + width, y + size);
        drawCircle(x - size + width, y + size, size * 2.0F, color);
        restoreScissor();
        drawBlurredBackground(x, y + height - size, x + size, y + height);
        drawCircle(x + size, y - size + height, size * 2.0F, color);
        restoreScissor();
        drawBlurredBackground(x + width - size, y + height - size, x + width, y + height);
        drawCircle(x - size + width, y - size + height, size * 2.0F, color);
        restoreScissor();
    }

    public static void drawBlurredBackground(float x, float y, float width, float height) {
        startScissor((int) x, (int) y, (int) width, (int) height, true);
    }

    public static void drawCircle(float centerX, float centerY, float size, int color) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 0.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        float a = (float) (color >> 24 & 0xFF) / 255.0F;
        float r = (float) (color >> 16 & 0xFF) / 255.0F;
        float g = (float) (color >> 8 & 0xFF) / 255.0F;
        float b = (float) (color & 0xFF) / 255.0F;
        Tessellator116 var10 = Tessellator116.getInstance();
        Tessellator116.Builder var11 = var10.getBuffer();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        RenderSystem116.color4f(r, g, b, a);
        GL11.glEnable(GL11.GL_POINT_SMOOTH);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glPointSize(size * SigmaFrame.scaleFactor);
        GL11.glBegin(0);
        GL11.glVertex2f(centerX, centerY);
        GL11.glEnd();
        GL11.glDisable(GL11.GL_POINT_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    public static void drawRoundedRect(float x, float y, float sizedX, float sizedY, int color) {
        if (x < sizedX) {
            int var7 = (int) x;
            x = sizedX;
            sizedX = (float) var7;
        }

        if (y < sizedY) {
            int var13 = (int) y;
            y = sizedY;
            sizedY = (float) var13;
        }

        float a = (float) (color >> 24 & 0xFF) / 255.0F;
        float r = (float) (color >> 16 & 0xFF) / 255.0F;
        float g = (float) (color >> 8 & 0xFF) / 255.0F;
        float b = (float) (color & 0xFF) / 255.0F;
        Tessellator116 var11 = Tessellator116.getInstance();
        Tessellator116.Builder var12 = var11.getBuffer();
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(RenderSystem116.SourceFactor.SRC_ALPHA, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA, RenderSystem116.SourceFactor.ONE, RenderSystem116.DestFactor.ZERO);
        RenderSystem116.color4f(r, g, b, a);
        var12.begin(7, Tessellator116.POSITION);
        var12.pos(x, sizedY, 0.0).endVertex();
        var12.pos(sizedX, sizedY, 0.0).endVertex();
        var12.pos(sizedX, y, 0.0).endVertex();
        var12.pos(x, y, 0.0).endVertex();
        var11.draw();
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    public static void drawString(TrueTypeFont res, float var1, float var2, String string, int var4, FontSizeAdjust var5, FontSizeAdjust var6) {
        drawString(res, var1, var2, string, var4, var5, var6, false);
    }

    public static void drawString(TrueTypeFont font, float x, float y, String text, int color, FontSizeAdjust widthAdjust, FontSizeAdjust heightAdjust, boolean var7) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        int adjustedWidth = 0;
        int adjustedHeight = 0;
        adjustedWidth = switch (widthAdjust) {
            case NEGATE_AND_DIVIDE_BY_2 -> -font.getWidth(text) / 2;
            case WIDTH_NEGATE -> -font.getWidth(text);
            default -> adjustedWidth;
        };

        adjustedHeight = switch (heightAdjust) {
            case NEGATE_AND_DIVIDE_BY_2 -> -font.getHeight(text) / 2;
            case HEIGHT_NEGATE -> -font.getHeight(text);
            default -> adjustedHeight;
        };

        float var12 = (float) (color >> 24 & 0xFF) / 255.0F;
        float var13 = (float) (color >> 16 & 0xFF) / 255.0F;
        float var14 = (float) (color >> 8 & 0xFF) / 255.0F;
        float var15 = (float) (color & 0xFF) / 255.0F;
        GL11.glPushMatrix();
        boolean var16 = false;
        if ((double) SigmaFrame.scaleFactor == 2.0) {
            if (font == ResourceRegistry.JelloLightFont20) {
                font = ResourceRegistry.JelloLightFont40;
            } else if (font == ResourceRegistry.JelloLightFont25) {
                font = ResourceRegistry.JelloLightFont50;
            } else if (font == ResourceRegistry.JelloLightFont12) {
                font = ResourceRegistry.JelloLightFont24;
            } else if (font == ResourceRegistry.JelloLightFont14) {
                font = ResourceRegistry.JelloLightFont28;
            } else if (font == ResourceRegistry.JelloLightFont18) {
                font = ResourceRegistry.JelloLightFont36;
            } else if (font == ResourceRegistry.RegularFont20) {
                font = ResourceRegistry.RegularFont40;
            } else if (font == ResourceRegistry.JelloMediumFont20) {
                font = ResourceRegistry.JelloMediumFont40;
            } else if (font == ResourceRegistry.JelloMediumFont25) {
                font = ResourceRegistry.JelloMediumFont50;
            } else {
                var16 = true;
            }

            if (!var16) {
                GL11.glTranslatef(x, y, 0.0F);
                GL11.glScalef(1.0F / SigmaFrame.scaleFactor, 1.0F / SigmaFrame.scaleFactor, 1.0F / SigmaFrame.scaleFactor);
                GL11.glTranslatef(-x, -y, 0.0F);
                adjustedWidth = (int) ((float) adjustedWidth * SigmaFrame.scaleFactor);
                adjustedHeight = (int) ((float) adjustedHeight * SigmaFrame.scaleFactor);
            }
        }

        RenderSystem116.enableBlend();
        GL11.glBlendFunc(770, 771);
        if (var7) {
            font.drawString((float) Math.round(x + (float) adjustedWidth), (float) (Math.round(y + (float) adjustedHeight) + 2), text, new Color(0.0F, 0.0F, 0.0F, 0.35F));
        }

        if (text != null) {
            font.drawString((float) Math.round(x + (float) adjustedWidth), (float) Math.round(y + (float) adjustedHeight), text, new Color(var13, var14, var15, var12));
        }

        RenderSystem116.disableBlend();
        GL11.glPopMatrix();
    }


    public static void renderWireframeBox(BoundingBox boxIn, int color) {
        renderWireframeBox(boxIn, 2.8F, color);
    }

    public static void renderWireframeBox(BoundingBox boxIn, float width, int color) {
        if (boxIn != null) {
            float var5 = (float) (color >> 24 & 0xFF) / 255.0F;
            float var6 = (float) (color >> 16 & 0xFF) / 255.0F;
            float var7 = (float) (color >> 8 & 0xFF) / 255.0F;
            float var8 = (float) (color & 0xFF) / 255.0F;
            GL11.glColor4f(var6, var7, var8, var5);
            GL11.glDisable(3553);
            GL11.glDisable(2896);
            GL11.glLineWidth(width);
            GL11.glEnable(2848);
            GL11.glEnable(3042);
            GL11.glBegin(3);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(3);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(1);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glEnable(3553);
            GL11.glEnable(2896);
            GL11.glDisable(2848);
            GL11.glDisable(3042);
        }
    }

    public static void render3DColoredBox(BoundingBox boxIn, int color) {
        if (boxIn != null) {
            float var4 = (float) (color >> 24 & 0xFF) / 255.0F;
            float var5 = (float) (color >> 16 & 0xFF) / 255.0F;
            float var6 = (float) (color >> 8 & 0xFF) / 255.0F;
            float var7 = (float) (color & 0xFF) / 255.0F;
            GL11.glColor4f(var5, var6, var7, var4);
            GL11.glEnable(3042);
            GL11.glDisable(3553);
            GL11.glDisable(2896);
            GL11.glLineWidth(1.8F * SigmaFrame.scaleFactor);
            GL11.glBlendFunc(770, 771);
            GL11.glEnable(2848);
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.maxY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.maxY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glBegin(7);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.minZ);
            GL11.glVertex3d(boxIn.minX, boxIn.minY, boxIn.maxZ);
            GL11.glVertex3d(boxIn.maxX, boxIn.minY, boxIn.maxZ);
            GL11.glEnd();
            GL11.glEnable(3553);
            GL11.glEnable(2896);
            GL11.glDisable(2848);
            GL11.glDisable(3042);
        }
    }

    /** {@link #renderWireframeBox(BoundingBox, int)} for a camera-relative {@link AABB}. */
    public static void renderWireframeBox(AABB cameraRelative, int color) {
        renderWireframeBox(new BoundingBox(cameraRelative), color);
    }

    /** {@link #renderWireframeBox(BoundingBox, float, int)} for a camera-relative {@link AABB}. */
    public static void renderWireframeBox(AABB cameraRelative, float width, int color) {
        renderWireframeBox(new BoundingBox(cameraRelative), width, color);
    }

    /** {@link #render3DColoredBox(BoundingBox, int)} for a camera-relative {@link AABB}. */
    public static void render3DColoredBox(AABB cameraRelative, int color) {
        render3DColoredBox(new BoundingBox(cameraRelative), color);
    }

    public static void method11415(CustomGuiScreen var0) {
        startScissor(var0.getXA(), var0.getYA(), var0.getWidthA() + var0.getXA(), var0.getHeightA() + var0.getYA(), true);
    }

    public static void drawRoundedButton(float var0, float var1, float var2, float var3, float var4, int color) {
        drawRoundedRect(var0, var1 + var4, var0 + var2, var1 + var3 - var4, color);
        drawRoundedRect(var0 + var4, var1, var0 + var2 - var4, var1 + var3, color);
        float var9 = 1.0F;
        drawCircle(var0 + var4, var1 + var4, var4 * 2.0F * var9, color);
        drawCircle(var0 - var4 + var2, var1 + var4, var4 * 2.0F * var9, color);
        drawCircle(var0 + var4, var1 - var4 + var3, var4 * 2.0F * var9, color);
        drawCircle(var0 - var4 + var2, var1 - var4 + var3, var4 * 2.0F * var9, color);
    }

    public static void drawString(TrueTypeFont font, float x, float y, String text, int color) {
        drawString(font, x, y, text, color, FontSizeAdjust.field14488, FontSizeAdjust.field14489, false);
    }

    public static void drawRoundedRect(float var0, float var1, float var2, float var3, float var4, float var5) {
        GL11.glAlphaFunc(519, 0.0F);
        int var8 = RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var5);
        drawImage(var0 - var4, var1 - var4, var4, var4, Resources.shadowCorner1PNG, var8);
        drawImage(var0 + var2, var1 - var4, var4, var4, Resources.shadowCorner2PNG, var8);
        drawImage(var0 - var4, var1 + var3, var4, var4, Resources.shadowCorner3PNG, var8);
        drawImage(var0 + var2, var1 + var3, var4, var4, Resources.shadowCorner4PNG, var8);
        drawImage(var0 - var4, var1, var4, var3, Resources.shadowLeftPNG, var8, false);
        drawImage(var0 + var2, var1, var4, var3, Resources.shadowRightPNG, var8, false);
        drawImage(var0, var1 - var4, var2, var4, Resources.shadowTopPNG, var8, false);
        drawImage(var0, var1 + var3, var2, var4, Resources.shadowBottomPNG, var8, false);
    }

    public static void startScissor(float var0, float var1, float var2, float var3) {
        startScissor((int) var0, (int) var1, (int) var0 + (int) var2, (int) var1 + (int) var3, true);
    }

    public static void method11465(int var0, int var1, int var2, int var3, int var4) {
        method11466(var0, var1, var2, var3, var4, var0, var1);
    }

    public static void method11466(int var0, int var1, int var2, int var3, int var4, int var5, int var6) {
        if (drawFloatingPanel(var0, var1, var2, var3, var4)) {
            return;
        }

        int var9 = 36;
        int var10 = 10;
        int var11 = var9 - var10;
        drawRoundedRect((float) (var0 + var10), (float) (var1 + var10), (float) (var0 + var2 - var10), (float) (var1 + var3 - var10), var4);
        drawImage((float) (var0 - var11), (float) (var1 - var11), (float) var9, (float) var9, Resources.floatingCornerPNG, var4);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 + var2 - var9 / 2), (float) (var1 + var9 / 2), 0.0F);
        GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var2 - var9 / 2), (float) (-var1 - var9 / 2), 0.0F);
        drawImage((float) (var0 + var2 - var11), (float) (var1 - var11), (float) var9, (float) var9, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 + var2 - var9 / 2), (float) (var1 + var3 + var9 / 2), 0.0F);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var2 - var9 / 2), (float) (-var1 - var3 - var9 / 2), 0.0F);
        drawImage((float) (var0 + var2 - var11), (float) (var1 + var10 + var3), (float) var9, (float) var9, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 - var9 / 2), (float) (var1 + var3 + var9 / 2), 0.0F);
        GL11.glRotatef(270.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var9 / 2), (float) (-var1 - var3 - var9 / 2), 0.0F);
        drawImage((float) (var0 + var10), (float) (var1 + var10 + var3), (float) var9, (float) var9, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        drawBlurredBackground(var5 - var9, var6 + var10, var5 - var11 + var9, var6 - var10 + var3);

        for (int var12 = 0; var12 < var3; var12 += var9) {
            drawImage((float) (var0 - var11), (float) (var1 + var10 + var12), (float) var9, (float) var9, Resources.floatingBorderPNG, var4);
        }

        restoreScissor();
        drawBlurredBackground(var5, var6 - var11, var5 + var2 - var10, var6 + var10);

        for (int var13 = 0; var13 < var2; var13 += var9) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var9 / 2), (float) (var1 + var9 / 2), 0.0F);
            GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var9 / 2), (float) (-var1 - var9 / 2), 0.0F);
            drawImage((float) (var0 - var11), (float) (var1 - var10 - var13), (float) var9, (float) var9, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
        drawBlurredBackground(var5 + var2 - var10, var6 - var11, var0 + var2 + var11, var6 + var3 - var10);

        for (int var14 = 0; var14 < var3; var14 += var9) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var9 / 2), (float) (var1 + var9 / 2), 0.0F);
            GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var9 / 2), (float) (-var1 - var9 / 2), 0.0F);
            drawImage((float) (var0 - var2 + var10), (float) (var1 - var10 - var14), (float) var9, (float) var9, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
        drawBlurredBackground(var5 - var10, var6 - var11 + var3 - var9, var5 + var2 - var10, var6 + var3 + var10 * 2);

        for (int var15 = 0; var15 < var2; var15 += var9) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var9 / 2), (float) (var1 + var9 / 2), 0.0F);
            GL11.glRotatef(270.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var9 / 2), (float) (-var1 - var9 / 2), 0.0F);
            drawImage((float) (var0 - var3 + var10), (float) (var1 + var10 + var15), (float) var9, (float) var9, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
    }

    /**
     * The floating panel of method11466 / method11467 (radius 10, the textures' drop shadow) drawn per framebuffer pixel
     * by the compat layer, then the GL state the textured version leaves (its last call is a drawImage). False in world
     * mode, where the textures are drawn.
     */
    private static boolean drawFloatingPanel(int x, int y, int width, int height, int color) {
        if (!GuiBridge.drawFloatingPanel(x, y, width, height, 10.0F, color)) {
            return false;
        }

        RenderSystem116.color4f((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F,
                (color >> 24 & 0xFF) / 255.0F);
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
        return true;
    }

    public static void drawTexture(float x, float y, float width, float height, Texture texture, int color) {
        if (texture == null) {
            return;
        }
        drawImage(x, y, width, height, texture, color, 0.0F, 0.0F, (float) texture.getImageWidth(), (float) texture.getImageHeight(), true);
        drawImage(x, y, width, height, texture, color, 0.0F, 0.0F, (float) texture.getImageWidth(), (float) texture.getImageHeight(), false);
    }

    public static Rectangle method11413(Rectangle var0, float var1, float var2) {
        float var5 = (float) var0.x;
        float var6 = (float) var0.y;
        float var7 = (float) var0.width;
        float var8 = (float) var0.height;
        int var9 = Math.round(var7 * var1);
        int var10 = Math.round(var8 * var2);
        float var11 = var7 - (float) var9;
        float var12 = var8 - (float) var10;
        int var13 = Math.round(var5 + var11 / 4.0F);
        int var14 = Math.round(var6 + var12 / 6.0F);
        return new Rectangle(var13, var14, var9, var10);
    }

    public static Rectangle method11414(CustomGuiScreen var0) {
        return new Rectangle(var0.getXA(), var0.getYA(), var0.getWidthA(), var0.getHeightA());
    }

    public static void method11457(float var0, float var1, float var2, float var3, int var4, float var5, float var6, float var7, float var8) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        var0 = (float) Math.round(var0);
        var2 = (float) Math.round(var2);
        var1 = (float) Math.round(var1);
        var3 = (float) Math.round(var3);
        float var11 = (float) (var4 >> 24 & 0xFF) / 255.0F;
        float var12 = (float) (var4 >> 16 & 0xFF) / 255.0F;
        float var13 = (float) (var4 >> 8 & 0xFF) / 255.0F;
        float var14 = (float) (var4 & 0xFF) / 255.0F;
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        RenderSystem116.color4f(var12, var13, var14, var11);
        GL11.glEnable(3042);
        GL11.glEnable(3553);
        GL11.glPixelStorei(3312, 0);
        GL11.glPixelStorei(3313, 0);
        GL11.glPixelStorei(3314, 0);
        GL11.glPixelStorei(3315, 0);
        GL11.glPixelStorei(3316, 0);
        GL11.glPixelStorei(3317, 4);

        float var16 = 1.0f;
        float var17 = 1.0f;
        float var18 = var5 / var7;
        float var19 = var6 / var8;

        GL11.glBegin(7);
        GL11.glTexCoord2f(var18, var19);
        GL11.glVertex2f(var0, var1);
        GL11.glTexCoord2f(var18, var19 + var17);
        GL11.glVertex2f(var0, var1 + var3);
        GL11.glTexCoord2f(var18 + var16, var19 + var17);
        GL11.glVertex2f(var0 + var2, var1 + var3);
        GL11.glTexCoord2f(var18 + var16, var19);
        GL11.glVertex2f(var0 + var2, var1);
        GL11.glEnd();
        GL11.glDisable(3553);
        GL11.glDisable(3042);
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    public static void method11464(float var0, float var1, float var2, float var3, float var4, float var5) {
        int var8 = RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var5);
        drawImage(var0, var1, var4, var3, Resources.shadowRightPNG, var8, false);
        drawImage(var0 + var2 - var4, var1, var4, var3, Resources.shadowLeftPNG, var8, false);
        drawImage(var0, var1, var2, var4, Resources.shadowBottomPNG, var8, false);
        drawImage(var0, var1 + var3 - var4, var2, var4, Resources.shadowTopPNG, var8, false);
    }

    public static void method11467(int var0, int var1, int var2, int var3, int var4) {
        if (drawFloatingPanel(var0, var1, var2, var3, var4)) {
            return;
        }

        int var7 = 36;
        int var8 = 10;
        int var9 = var7 - var8;
        drawRoundedRect((float) (var0 + var8), (float) (var1 + var8), (float) (var0 + var2 - var8), (float) (var1 + var3 - var8), var4);
        drawImage((float) (var0 - var9), (float) (var1 - var9), (float) var7, (float) var7, Resources.floatingCornerPNG, var4);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 + var2 - var7 / 2), (float) (var1 + var7 / 2), 0.0F);
        GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var2 - var7 / 2), (float) (-var1 - var7 / 2), 0.0F);
        drawImage((float) (var0 + var2 - var9), (float) (var1 - var9), (float) var7, (float) var7, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 + var2 - var7 / 2), (float) (var1 + var3 + var7 / 2), 0.0F);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var2 - var7 / 2), (float) (-var1 - var3 - var7 / 2), 0.0F);
        drawImage((float) (var0 + var2 - var9), (float) (var1 + var8 + var3), (float) var7, (float) var7, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (var0 - var7 / 2), (float) (var1 + var3 + var7 / 2), 0.0F);
        GL11.glRotatef(270.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-var0 - var7 / 2), (float) (-var1 - var3 - var7 / 2), 0.0F);
        drawImage((float) (var0 + var8), (float) (var1 + var8 + var3), (float) var7, (float) var7, Resources.floatingCornerPNG, var4);
        GL11.glPopMatrix();
        startScissor(var0 - var7, var1 + var8, var0 - var9 + var7, var1 - var8 + var3, true);

        for (int var10 = 0; var10 < var3; var10 += var7) {
            drawImage((float) (var0 - var9), (float) (var1 + var8 + var10) - 0.4F, (float) var7, (float) var7 + 0.4F, Resources.floatingBorderPNG, var4);
        }

        restoreScissor();
        startScissor(var0, var1 - var9, var0 + var2 - var8, var1 + var8, true);

        for (int var11 = 0; var11 < var2; var11 += var7) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var7 / 2), (float) (var1 + var7 / 2), 0.0F);
            GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var7 / 2), (float) (-var1 - var7 / 2), 0.0F);
            drawImage((float) (var0 - var9), (float) (var1 - var8 - var11) - 0.4F, (float) var7, (float) var7 + 0.4F, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
        startScissor(var0 + var2 - var8, var1 - var9, var0 + var2 + var9, var1 + var3 - var8, true);

        for (int var12 = 0; var12 < var3; var12 += var7) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var7 / 2), (float) (var1 + var7 / 2), 0.0F);
            GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var7 / 2), (float) (-var1 - var7 / 2), 0.0F);
            drawImage((float) (var0 - var2 + var8), (float) (var1 - var8 - var12) - 0.4F, (float) var7, (float) var7 + 0.4F, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
        startScissor(var0 - var8, var1 - var9 + var3 - var7, var0 + var2 - var8, var1 + var3 + var8 * 2, true);

        for (int var13 = 0; var13 < var2; var13 += var7) {
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (var0 + var7 / 2), (float) (var1 + var7 / 2), 0.0F);
            GL11.glRotatef(270.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslatef((float) (-var0 - var7 / 2), (float) (-var1 - var7 / 2), 0.0F);
            drawImage((float) (var0 - var3 + var8), (float) (var1 + var8 + var13) - 0.4F, (float) var7, (float) var7 + 0.4F, Resources.floatingBorderPNG, var4);
            GL11.glPopMatrix();
        }

        restoreScissor();
    }

    public static void drawFilledArc(float var0, float var1, float var2, int var3) {
        drawFilledArc(var0, var1, 0.0F, 360.0F, var2 - 1.0F, var3);
    }

    public static void drawFilledArc(float var0, float var1, float var2, float var3, float var4, int var5) {
        drawFilledArc(var0, var1, var2, var3, var4, var4, var5);
    }

    /**
     * Draws a filled arc with the specified center, radii, start and end angles, and color.
     *
     * @param x          The x-coordinate of the center of the arc.
     * @param y          The y-coordinate of the center of the arc.
     * @param startAngle The start angle of the arc in degrees.
     * @param endAngle   The end angle of the arc in degrees.
     * @param hRadius    The horizontal radius of the arc.
     * @param vRadius    The vertical radius of the arc.
     * @param color      The color of the arc in ARGB format.
     */
    public static void drawFilledArc(float x, float y, float startAngle, float endAngle, float hRadius, float vRadius, int color) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        float var9 = 0.0F;
        if (startAngle > endAngle) {
            var9 = endAngle;
            endAngle = startAngle;
            startAngle = var9;
        }

        float var10 = (float) (color >> 24 & 0xFF) / 255.0F;
        float var11 = (float) (color >> 16 & 0xFF) / 255.0F;
        float var12 = (float) (color >> 8 & 0xFF) / 255.0F;
        float var13 = (float) (color & 0xFF) / 255.0F;
        Tessellator116 var14 = Tessellator116.getInstance();
        Tessellator116.Builder var15 = var14.getBuffer();
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        RenderSystem116.color4f(var11, var12, var13, var10);
        if (var10 > 0.5F) {
            GL11.glEnable(2848);
            GL11.glLineWidth(2.0F);
            GL11.glBegin(3);

            for (float var16 = endAngle; var16 >= startAngle; var16 -= 4.0F) {
                float var17 = (float) Math.cos((double) var16 * Math.PI / 180.0) * hRadius * 1.001F;
                float var18 = (float) Math.sin((double) var16 * Math.PI / 180.0) * vRadius * 1.001F;
                GL11.glVertex2f(x + var17, y + var18);
            }

            GL11.glEnd();
            GL11.glDisable(2848);
        }

        GL11.glBegin(6);

        for (float var20 = endAngle; var20 >= startAngle; var20 -= 4.0F) {
            float var21 = (float) Math.cos((double) var20 * Math.PI / 180.0) * hRadius;
            float var22 = (float) Math.sin((double) var20 * Math.PI / 180.0) * vRadius;
            GL11.glVertex2f(x + var21, y + var22);
        }

        GL11.glEnd();
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    /** {@link #getKeyName} per code from -1 to 1022 (index code + 1), filled on first use. */
    private static final String[] KEY_NAMES = new String[1024];

    /**
     * A key code's label. It depends only on the code (the {@link Keys} table and KeyManager's GLFW table are fixed),
     * so it is worked out once per code: KeyStrokes asks for its keys every frame.
     */
    public static String getKeyName(int var0) {
        int index = var0 + 1;
        if (index < 0 || index >= KEY_NAMES.length) {
            return computeKeyName(var0);
        }
        String name = KEY_NAMES[index];
        if (name == null) {
            KEY_NAMES[index] = name = computeKeyName(var0);
        }
        return name;
    }

    /** {@link #getKeyName} without the cache. */
    static String computeKeyName(int var0) {
        for (Keys var6 : Keys.values()) {
            if (var6.row == var0) {
                return var6.name;
            }
        }

        // 1.16: InputMappings.getInputByCode(var0, 0).getTranslationKey(). 26.3 input is SDL, so the old GLFW code is
        // named through KeyManager's table; codes without a name keep 1.16's "key.keyboard.<code>" form.
        String translationKey = var0 == -1 ? "scancode.0" : var0 > 7 ? KeyManager.migrateGlfwKey(var0) : null;
        if (translationKey == null) {
            translationKey = "key.keyboard." + var0;
        }

        String[] var8 = translationKey.split("\\.");
        if (var8.length != 0) {
            String var9 = var8[var8.length - 1];
            if (!var9.isEmpty()) {
                String var10 = "";
                if (var0 <= 4) {
                    var10 = "Mouse ";
                }

                return var10 + var9.substring(0, 1).toUpperCase() + var9.substring(1);
            } else {
                return "Unknown";
            }
        } else {
            return "Unknown";
        }
    }

    public static void method11429(float var0, float var1, float var2, float var3, int var4, int var5) {
        drawRoundedRect(var0, var3 - (float) var4, var2 - (float) var4, var3, var5);
        drawRoundedRect(var0, var1, var2 - (float) var4, var1 + (float) var4, var5);
        drawRoundedRect(var0, var1 + (float) var4, var0 + (float) var4, var3 - (float) var4, var5);
        drawRoundedRect(var2 - (float) var4, var1, var2, var3, var5);
    }

    public static void method11434(float var0, float var1, float var2, float var3, float var4, float var5, int var6) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        float var9 = (float) (var6 >> 24 & 0xFF) / 255.0F;
        float var10 = (float) (var6 >> 16 & 0xFF) / 255.0F;
        float var11 = (float) (var6 >> 8 & 0xFF) / 255.0F;
        float var12 = (float) (var6 & 0xFF) / 255.0F;
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        RenderSystem116.color4f(var10, var11, var12, var9);
        GL11.glBegin(6);
        GL11.glVertex2f(var0, var1);
        GL11.glVertex2f(var4, var5);
        GL11.glVertex2f(var2, var3);
        GL11.glVertex2f(var0, var1);
        GL11.glEnd();
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    public static void method11428(float var0, float var1, float var2, float var3, int var4) {
        method11429(var0, var1, var2, var3, 1, var4);
    }

    public static void method11431(int var0, int var1, int var2, int var3, int var4, int var5) {
        float var8 = (float) (var4 >> 24 & 0xFF) / 255.0F;
        float var9 = (float) (var4 >> 16 & 0xFF) / 255.0F;
        float var10 = (float) (var4 >> 8 & 0xFF) / 255.0F;
        float var11 = (float) (var4 & 0xFF) / 255.0F;
        float var12 = (float) (var5 >> 24 & 0xFF) / 255.0F;
        float var13 = (float) (var5 >> 16 & 0xFF) / 255.0F;
        float var14 = (float) (var5 >> 8 & 0xFF) / 255.0F;
        float var15 = (float) (var5 & 0xFF) / 255.0F;
        RenderSystem116.disableTexture();
        RenderSystem116.enableBlend();
        RenderSystem116.disableAlphaTest();
        RenderSystem116.blendFuncSeparate(RenderSystem116.SourceFactor.SRC_ALPHA, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA, RenderSystem116.SourceFactor.ONE, RenderSystem116.DestFactor.ZERO);
        RenderSystem116.shadeModel(GL11.GL_SMOOTH);
        Tessellator116 var16 = Tessellator116.getInstance();
        Tessellator116.Builder var17 = var16.getBuffer();
        var17.begin(7, Tessellator116.POSITION_COLOR);
        var17.pos(var2, var1, 0.0).color(var9, var10, var11, var8).endVertex();
        var17.pos(var0, var1, 0.0).color(var9, var10, var11, var8).endVertex();
        var17.pos(var0, var3, 0.0).color(var13, var14, var15, var12).endVertex();
        var17.pos(var2, var3, 0.0).color(var13, var14, var15, var12).endVertex();
        var16.draw();
        RenderSystem116.shadeModel(GL11.GL_FLAT);
        RenderSystem116.disableBlend();
        RenderSystem116.enableAlphaTest();
        RenderSystem116.enableTexture();
    }

    /**
     * Renders a quad with the specified parameters.
     *
     * @param x1     The x-coordinate of the first vertex.
     * @param y1     The y-coordinate of the first vertex.
     * @param x2     The x-coordinate of the second vertex.
     * @param y2     The y-coordinate of the second vertex.
     * @param color3 The x-coordinate of the fourth vertex.
     * @param color  The color of the quad in integer format.
     */
    public static void drawQuad(int x1, int y1, int x2, int y2, int color, int color2, int color3, int color4) {
        float a1 = (float) (color >> 24 & 0xFF) / 255.0F;
        float r1 = (float) (color >> 16 & 0xFF) / 255.0F;
        float g1 = (float) (color >> 8 & 0xFF) / 255.0F;
        float b1 = (float) (color & 0xFF) / 255.0F;
        float a2 = (float) (color2 >> 24 & 0xFF) / 255.0F;
        float r2 = (float) (color2 >> 16 & 0xFF) / 255.0F;
        float g2 = (float) (color2 >> 8 & 0xFF) / 255.0F;
        float b2 = (float) (color2 & 0xFF) / 255.0F;
        float a3 = (float) (color3 >> 24 & 0xFF) / 255.0F;
        float r3 = (float) (color3 >> 16 & 0xFF) / 255.0F;
        float g3 = (float) (color3 >> 8 & 0xFF) / 255.0F;
        float b3 = (float) (color3 & 0xFF) / 255.0F;
        float a4 = (float) (color4 >> 24 & 0xFF) / 255.0F;
        float r4 = (float) (color4 >> 16 & 0xFF) / 255.0F;
        float g4 = (float) (color4 >> 8 & 0xFF) / 255.0F;
        float b4 = (float) (color4 & 0xFF) / 255.0F;
        RenderSystem116.disableTexture();
        RenderSystem116.enableBlend();
        RenderSystem116.disableAlphaTest();
        RenderSystem116.blendFuncSeparate(RenderSystem116.SourceFactor.SRC_ALPHA, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA, RenderSystem116.SourceFactor.ONE, RenderSystem116.DestFactor.ZERO);
        RenderSystem116.shadeModel(GL11.GL_SMOOTH);
        Tessellator116 tessellator = Tessellator116.getInstance();
        Tessellator116.Builder var27 = tessellator.getBuffer();
        var27.begin(7, Tessellator116.POSITION_COLOR);
        var27.pos(x2, y1, 0.0).color(r2, g2, b2, a2).endVertex();
        var27.pos(x1, y1, 0.0).color(r1, g1, b1, a1).endVertex();
        var27.pos(x1, y2, 0.0).color(r4, g4, b4, a4).endVertex();
        var27.pos(x2, y2, 0.0).color(r3, g3, b3, a3).endVertex();
        tessellator.draw();
        RenderSystem116.shadeModel(GL11.GL_FLAT);
        RenderSystem116.disableBlend();
        RenderSystem116.enableAlphaTest();
        RenderSystem116.enableTexture();
    }

    /**
     * Renders a category box with the specified parameters.
     *
     * @param x            The x-coordinate of the top-left corner of the box.
     * @param y            The y-coordinate of the top-left corner of the box.
     * @param size         The size of the box.
     * @param color        The color of the box in integer format.
     * @param outlineColor The color of the box outline in integer format.
     */
    public static void renderCategoryBox(float x, float y, float size, int color, int outlineColor) {
        RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        GL11.glColor4fv(RenderUtil2.intColorToFloatArrayColor(color));
        GL11.glEnable(2881);
        GL11.glBegin(4);
        GL11.glVertex2f(x + size / 2.0F, y + size / 2.0F);
        GL11.glVertex2f(x + size / 2.0F, y - size / 2.0F);
        GL11.glVertex2f(x - size / 2.0F, y);
        GL11.glEnd();
        GL11.glLineWidth(2.0F);
        GL11.glColor4fv(RenderUtil2.intColorToFloatArrayColor(outlineColor));
        GL11.glBegin(3);
        GL11.glVertex2f(x + size / 2.0F, y + size / 2.0F);
        GL11.glVertex2f(x + size / 2.0F, y - size / 2.0F);
        GL11.glEnd();
        GL11.glBegin(3);
        GL11.glVertex2f(x - size / 2.0F, y);
        GL11.glVertex2f(x + size / 2.0F, y - size / 2.0F);
        GL11.glEnd();
        GL11.glBegin(3);
        GL11.glVertex2f(x + size / 2.0F, y + size / 2.0F);
        GL11.glVertex2f(x - size / 2.0F, y);
        GL11.glEnd();
        GL11.glDisable(2881);
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }

    /**
     * 1.16 attached a combined depth-stencil renderbuffer to the main framebuffer for stencil masks.
     * There is no raw GL on 26.x: masks are emulated by the compat layer (Phase 1 lane B), so this is a no-op.
     */
    public static void recreateDepthBuffer(RenderTarget frameBuffer) {
    }

    /** No-op on 26.x; see {@link #recreateDepthBuffer}. */
    public static void resetDepthBuffer() {
    }

    /**
     * Initializes the stencil buffer for rendering operations.
     * This method sets up the OpenGL state for stencil testing, disables color and depth writing,
     * configures the stencil function and operation, and clears the stencil buffer.
     * It's typically used before performing stencil-based rendering techniques.
     * <p>
     * The method performs the following operations:
     * 1. Pushes the current matrix onto the stack.
     * 2. Resets the depth buffer.
     * 3. Enables stencil testing.
     * 4. Disables color and depth writing.
     * 5. Sets up the stencil function and operation.
     * 6. Clears the stencil buffer.
     * 7. Sets a flag indicating that stencil operations are in progress.
     * <p>
     * Note: This method doesn't take any parameters and doesn't return any value.
     * It modifies the OpenGL state and should be used in conjunction with method11478()
     * to restore the previous state after stencil operations are complete.
     */
    public static void initStencilBuffer() {
        GL11.glPushMatrix();
        resetDepthBuffer();
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glColorMask(false, false, false, false);
        GL11.glDepthMask(false);
        GL11.glStencilFunc(GL11.GL_ACCUM_BUFFER_BIT, 1, 1);
        GL11.glStencilOp(GL11.GL_REPLACE, GL11.GL_KEEP, GL11.GL_KEEP);
        GL11.glStencilMask(1);
        GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
        stencilOpInProgress = true;
    }

    /**
     * Restores the previous stencil buffer state after stencil operations.
     * This method resets the OpenGL state modified by initStencilBuffer().
     * It disables stencil testing, restores the previous matrix state,
     * and marks stencil operations as no longer in progress.
     * <p>
     * The method performs the following operations:
     * 1. Resets the stencil mask to allow writing to all bits.
     * 2. Disables stencil testing.
     * 3. Pops the matrix stack, restoring the previous transformation state.
     * 4. Sets the stencil operation flag to false.
     * <p>
     * This method should be called after completing stencil-based rendering
     * to restore the OpenGL state to its previous condition.
     */
    public static void restorePreviousStencilBuffer() {
        GL11.glStencilMask(-1);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glPopMatrix();
        stencilOpInProgress = false;
    }

    public static void configureStencilTest() {
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        GL11.glStencilMask(0);
        GL11.glStencilFunc(GL11.GL_EQUAL, 1, 1);
    }

    public static void method11453(float var0, float var1, float var2, float var3, ByteBuffer var4, int color, float var6, float var7, float var8, float var9, boolean var10, boolean var11) {
        if (var4 != null) {
            RenderSystem116.color4f(0.0F, 0.0F, 0.0F, 1.0F);
            GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
            var0 = (float) Math.round(var0);
            var2 = (float) Math.round(var2);
            var1 = (float) Math.round(var1);
            var3 = (float) Math.round(var3);
            float b = (float) (color >> 24 & 0xFF) / 255.0F;
            float a = (float) (color >> 16 & 0xFF) / 255.0F;
            float r = (float) (color >> 8 & 0xFF) / 255.0F;
            float g = (float) (color & 0xFF) / 255.0F;
            RenderSystem116.enableBlend();
            RenderSystem116.disableTexture();
            RenderSystem116.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            RenderSystem116.color4f(a, r, g, b);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB, (int) var8, (int) var9, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, var4);
            float var19 = 1.0f;
            float var20 = 1.0f;
            float var21 = var6 / var8;
            float var22 = var7 / var9;
            GL11.glBegin(7);
            GL11.glTexCoord2f(var21 + (!var10 ? 0.0F : var19), var22 + (!var11 ? 0.0F : var20));
            GL11.glVertex2f(var0, var1);
            GL11.glTexCoord2f(var21 + (!var10 ? 0.0F : var19), var22 + (!var11 ? var20 : 0.0F));
            GL11.glVertex2f(var0, var1 + var3);
            GL11.glTexCoord2f(var21 + (!var10 ? var19 : 0.0F), var22 + (!var11 ? var20 : 0.0F));
            GL11.glVertex2f(var0 + var2, var1 + var3);
            GL11.glTexCoord2f(var21 + (!var10 ? var19 : 0.0F), var22 + (!var11 ? 0.0F : var20));
            GL11.glVertex2f(var0 + var2, var1);
            GL11.glEnd();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_BLEND);
            RenderSystem116.enableTexture();
            RenderSystem116.disableBlend();
        }
    }

    /** Same as {@link #drawItem}; see there. */
    public static void renderItem(ItemStack var0, int var1, int var2, int var3, int var4) {
        drawItem(var0, var1, var2, var3, var4);
    }

    /** {@link #worldToScreen}'s buffers, reused like {@code PROJECT_IN}/{@code PROJECT_OUT} (render thread). */
    private static final FloatBuffer WTS_SCREEN = BufferUtils.createFloatBuffer(3);
    private static final IntBuffer WTS_VIEWPORT = BufferUtils.createIntBuffer(16);
    private static final FloatBuffer WTS_MODELVIEW = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer WTS_PROJECTION = BufferUtils.createFloatBuffer(16);

    public static double[] worldToScreen(double x, double y, double z) {
        FloatBuffer screenCoords = WTS_SCREEN;
        IntBuffer viewport = WTS_VIEWPORT;
        FloatBuffer modelViewMatrix = WTS_MODELVIEW;
        FloatBuffer projectionMatrix = WTS_PROJECTION;

        // Get the current OpenGL matrices and viewport
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, modelViewMatrix);
        GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, projectionMatrix);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);

        // Project the world coordinates to screen coordinates
        boolean isSuccessful = projectToScreen((float) x, (float) y, (float) z, modelViewMatrix, projectionMatrix, viewport, screenCoords);

        // Return the screen coordinates if successful, otherwise return null
        return !isSuccessful
                ? null
                : new double[]{
                (double) (screenCoords.get(0) / SigmaFrame.scaleFactor),
                (double) (((float) Minecraft.getInstance().getWindow().getHeight() - screenCoords.get(1)) / SigmaFrame.scaleFactor),
                (double) screenCoords.get(2)
        };
    }

    public static java.awt.Color getColorFromScreen(int mouseX, int mouseY, java.awt.Color var2) {
        mouseX = (int) ((float) mouseX * SigmaFrame.scaleFactor);
        mouseY = (int) ((float) mouseY * SigmaFrame.scaleFactor);
        ByteBuffer var5 = ByteBuffer.allocateDirect(3);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glReadPixels(mouseX, Minecraft.getInstance().getWindow().getHeight() - mouseY, 1, 1, GL11.GL_RGB, GL11.GL_BYTE, var5);
        return new java.awt.Color(var5.get(0) * 2, var5.get(1) * 2, var5.get(2) * 2, 1);
    }

    public static int applyAlpha(int color, float alpha) {
        return (int) (alpha * 255.0F) << 24 | color & 16777215;
    }

    public static boolean projectToScreen(float x, float y, float z, FloatBuffer modelMatrix, FloatBuffer projectionMatrix, IntBuffer viewport, FloatBuffer screenCoords) {
        float[] inVector = PROJECT_IN;
        float[] outVector = PROJECT_OUT;

        // Load input coordinates into the vector
        inVector[0] = x;
        inVector[1] = y;
        inVector[2] = z;
        inVector[3] = 1.0F;

        // Apply the model and projection transformations
        transformVector(modelMatrix, inVector, outVector);
        transformVector(projectionMatrix, outVector, inVector);

        // Perform perspective division if the w-component is non-zero
        if ((double) inVector[3] != 0.0) {
            inVector[3] = 1.0F / inVector[3] * 0.5F;
            inVector[0] = inVector[0] * inVector[3] + 0.5F;
            inVector[1] = inVector[1] * inVector[3] + 0.5F;
            inVector[2] = inVector[2] * inVector[3] + 0.5F;

            // Map to screen coordinates using the viewport
            screenCoords.put(0, inVector[0] * (float) viewport.get(viewport.position() + 2) + (float) viewport.get(viewport.position()));
            screenCoords.put(1, inVector[1] * (float) viewport.get(viewport.position() + 3) + (float) viewport.get(viewport.position() + 1));
            screenCoords.put(2, inVector[2]);

            return true;
        } else {
            return false;
        }
    }

    public static float[] method17709(int var0) {
        float var3 = (float) (var0 >> 24 & 0xFF) / 255.0F;
        float var4 = (float) (var0 >> 16 & 0xFF) / 255.0F;
        float var5 = (float) (var0 >> 8 & 0xFF) / 255.0F;
        float var6 = (float) (var0 & 0xFF) / 255.0F;
        return new float[]{var4, var5, var6, var3};
    }

    public static int method17691(int var0, float var1) {
        int var4 = var0 >> 24 & 0xFF;
        int var5 = var0 >> 16 & 0xFF;
        int var6 = var0 >> 8 & 0xFF;
        int var7 = var0 & 0xFF;
        int var8 = (int) ((float) var5 * (1.0F - var1));
        int var9 = (int) ((float) var6 * (1.0F - var1));
        int var10 = (int) ((float) var7 * (1.0F - var1));
        return var4 << 24 | (var8 & 0xFF) << 16 | (var9 & 0xFF) << 8 | var10 & 0xFF;
    }

    public static int method17690(int var0, int var1, float var2) {
        int var5 = var0 >> 24 & 0xFF;
        int var6 = var0 >> 16 & 0xFF;
        int var7 = var0 >> 8 & 0xFF;
        int var8 = var0 & 0xFF;
        int var9 = var1 >> 24 & 0xFF;
        int var10 = var1 >> 16 & 0xFF;
        int var11 = var1 >> 8 & 0xFF;
        int var12 = var1 & 0xFF;
        float var13 = 1.0F - var2;
        float var14 = (float) var5 * var2 + (float) var9 * var13;
        float var15 = (float) var6 * var2 + (float) var10 * var13;
        float var16 = (float) var7 * var2 + (float) var11 * var13;
        float var17 = (float) var8 * var2 + (float) var12 * var13;
        return (int) var14 << 24 | ((int) var15 & 0xFF) << 16 | ((int) var16 & 0xFF) << 8 | (int) var17 & 0xFF;
    }

    public static java.awt.Color method17682(java.awt.Color... var0) {
        if (var0 != null) {
            if (var0.length > 0) {
                float var3 = 1.0F / (float) var0.length;
                float var4 = 0.0F;
                float var5 = 0.0F;
                float var6 = 0.0F;
                float var7 = 0.0F;

                for (java.awt.Color var11 : var0) {
                    if (var11 == null) {
                        var11 = java.awt.Color.BLACK;
                    }

                    var4 += (float) var11.getRed() * var3;
                    var5 += (float) var11.getGreen() * var3;
                    var6 += (float) var11.getBlue() * var3;
                    var7 += (float) var11.getAlpha() * var3;
                }

                return new java.awt.Color(var4 / 255.0F, var5 / 255.0F, var6 / 255.0F, var7 / 255.0F);
            } else {
                return java.awt.Color.WHITE;
            }
        } else {
            return java.awt.Color.WHITE;
        }
    }

    public static java.awt.Color method17681(java.awt.Color var0, java.awt.Color var1, float var2) {
        float var5 = 1.0F - var2;
        float var6 = (float) var0.getRed() * var2 + (float) var1.getRed() * var5;
        float var7 = (float) var0.getGreen() * var2 + (float) var1.getGreen() * var5;
        float var8 = (float) var0.getBlue() * var2 + (float) var1.getBlue() * var5;
        return new java.awt.Color(var6 / 255.0F, var7 / 255.0F, var8 / 255.0F);
    }

    public static void transformVector(FloatBuffer matrixBuffer, float[] inputVector, float[] outputVector) {
        for (int i = 0; i < 4; i++) {
            outputVector[i] = inputVector[0] * matrixBuffer.get(matrixBuffer.position() + i)
                    + inputVector[1] * matrixBuffer.get(matrixBuffer.position() + 4 + i)
                    + inputVector[2] * matrixBuffer.get(matrixBuffer.position() + 8 + i)
                    + inputVector[3] * matrixBuffer.get(matrixBuffer.position() + 12 + i);
        }
    }
}




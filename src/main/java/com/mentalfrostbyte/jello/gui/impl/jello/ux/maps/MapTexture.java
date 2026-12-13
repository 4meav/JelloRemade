package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;

import java.nio.ByteBuffer;

/**
 * A map image kept on the GPU. {@code RenderUtil.method11453} (the 1.16 way both maps drew) uploads its RGB buffer
 * with {@code glTexImage2D} on every draw, into whatever texture happens to be bound: here the image is uploaded only
 * when it changes ({@link #upload}), or patched where it changed ({@link #uploadRegion}), and each frame just binds
 * it. {@link #draw} keeps method11453's look: the same blend, the colour as a tint, nearest filtering and the same
 * texture-coordinate flips.
 */
public final class MapTexture {
    private int id;
    private int width;
    private int height;

    /** Replaces the image: {@code rgb} holds {@code width * height} RGB pixels from its position. */
    public void upload(ByteBuffer rgb, int width, int height) {
        if (this.id == 0) {
            this.id = GL11.glGenTextures();
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB, width, height, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, rgb);
        this.width = width;
        this.height = height;
    }

    /**
     * Replaces a {@code width x height} block of the image at ({@code x}, {@code y}) (texture pixels) with the RGB
     * pixels in {@code rgb}, after {@link #upload}.
     */
    public void uploadRegion(int x, int y, int width, int height, ByteBuffer rgb) {
        if (!this.ready()) {
            return;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, rgb);
    }

    public boolean ready() {
        return this.id != 0 && this.width > 0;
    }

    /** method11453's quad over the cached image, without the upload. */
    public void draw(float x, float y, float w, float h, int color, boolean flipU, boolean flipV) {
        if (!this.ready()) {
            return;
        }
        x = Math.round(x);
        y = Math.round(y);
        w = Math.round(w);
        h = Math.round(h);
        float a = (color >> 24 & 0xFF) / 255.0F, r = (color >> 16 & 0xFF) / 255.0F, g = (color >> 8 & 0xFF) / 255.0F, b = (color & 0xFF) / 255.0F;
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        RenderSystem116.color4f(r, g, b, a);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
        float u0 = flipU ? 1 : 0, u1 = flipU ? 0 : 1, v0 = flipV ? 1 : 0, v1 = flipV ? 0 : 1;
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(u0, v0);
        GL11.glVertex2f(x, y);
        GL11.glTexCoord2f(u0, v1);
        GL11.glVertex2f(x, y + h);
        GL11.glTexCoord2f(u1, v1);
        GL11.glVertex2f(x + w, y + h);
        GL11.glTexCoord2f(u1, v0);
        GL11.glVertex2f(x + w, y);
        GL11.glEnd();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();
    }
}

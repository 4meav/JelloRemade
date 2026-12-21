package org.newdawn.slick.util;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;

import org.newdawn.slick.opengl.ImageIOImageData;
import org.newdawn.slick.opengl.InternalTextureLoader;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.opengl.TextureImpl;
import org.newdawn.slick.opengl.renderer.Renderer;
import org.newdawn.slick.opengl.renderer.SGL;

/**
 * This is a utility class that allows you to convert a BufferedImage into a
 * texture.
 *
 * @author James Chambers (Jimmy)
 * @author Jeremy Adams (elias_naur)
 * @author Kevin Glass (kevglass)
 */

public class BufferedImageUtil {

    /**
     * Load a texture
     *
     * @param resourceName  The location of the resource to load
     * @param resourceImage The BufferedImage we are converting
     * @return The loaded texture
     * @throws IOException Indicates a failure to access the resource
     */
    public static Texture getTexture(String resourceName,
                                     BufferedImage resourceImage) throws IOException {
        Texture tex = getTexture(resourceName, resourceImage,
                SGL.GL_TEXTURE_2D, // target
                SGL.GL_RGBA8, // dest pixel format
                SGL.GL_LINEAR, // min filter (unused)
                SGL.GL_LINEAR);

        return tex;
    }

    /**
     * Load a texture
     *
     * @param resourceName  The location of the resource to load
     * @param resourceImage The BufferedImage we are converting
     * @return The loaded texture
     * @throws IOException Indicates a failure to access the resource
     */
    public static Texture getTexture(String resourceName,
                                     BufferedImage resourceImage, int filter) throws IOException {
        Texture tex = getTexture(resourceName, resourceImage,
                SGL.GL_TEXTURE_2D, // target
                SGL.GL_RGBA8, // dest pixel format
                filter, // min filter (unused)
                filter);

        return tex;
    }

    /**
     * An image converted for upload ({@link #prepare}): CPU work only, so it can be done ahead or on another thread,
     * and then given to {@link #getTexture(String, Prepared)} on the render thread.
     */
    public static final class Prepared {
        final int width;
        final int height;
        final int texWidth;
        final int texHeight;
        final boolean alpha;
        final int srcPixelFormat;
        final ByteBuffer pixels;

        private Prepared(int width, int height, ImageIOImageData data, int srcPixelFormat, ByteBuffer pixels) {
            this.width = width;
            this.height = height;
            this.texWidth = data.getTexWidth();
            this.texHeight = data.getTexHeight();
            this.alpha = data.getDepth() == 32;
            this.srcPixelFormat = srcPixelFormat;
            this.pixels = pixels;
        }

        /** The bytes GL is given (tests compare them). */
        public ByteBuffer pixels() {
            return this.pixels.duplicate();
        }
    }

    /** Converts {@code image} into the byte buffer of texture data {@link #getTexture} uploads. No GL; any thread. */
    public static Prepared prepare(BufferedImage bufferedImage) {
        ImageIOImageData data = new ImageIOImageData();
        int srcPixelFormat = bufferedImage.getColorModel().hasAlpha() ? SGL.GL_RGBA : SGL.GL_RGB;
        // convert that image into a byte buffer of texture data
        ByteBuffer textureBuffer = data.imageToByteBuffer(bufferedImage, false, false, null);
        return new Prepared(bufferedImage.getWidth(), bufferedImage.getHeight(), data, srcPixelFormat, textureBuffer);
    }

    /**
     * Load a texture into OpenGL from a BufferedImage
     *
     * @param resourceName   The location of the resource to load
     * @param resourceimage  The BufferedImage we are converting
     * @param target         The GL target to load the texture against
     * @param dstPixelFormat The pixel format of the screen
     * @param minFilter      The minimising filter
     * @param magFilter      The magnification filter
     * @return The loaded texture
     * @throws IOException Indicates a failure to access the resource
     */
    public static Texture getTexture(String resourceName,
                                     BufferedImage resourceimage, int target, int dstPixelFormat,
                                     int minFilter, int magFilter) throws IOException {
        return getTexture(resourceName, prepare(resourceimage), target, dstPixelFormat, minFilter, magFilter);
    }

    /** {@link #getTexture(String, BufferedImage)} for an image {@link #prepare}d ahead. Render thread. */
    public static Texture getTexture(String resourceName, Prepared prepared) throws IOException {
        return getTexture(resourceName, prepared,
                SGL.GL_TEXTURE_2D, // target
                SGL.GL_RGBA8, // dest pixel format
                SGL.GL_LINEAR, // min filter (unused)
                SGL.GL_LINEAR);
    }

    private static Texture getTexture(String resourceName, Prepared prepared, int target, int dstPixelFormat,
                                      int minFilter, int magFilter) throws IOException {
        // create the texture ID for this texture
        int textureID = InternalTextureLoader.createTextureID();
        TextureImpl texture = new TextureImpl(resourceName, target, textureID);

        // Enable texturing
        Renderer.get().glEnable(SGL.GL_TEXTURE_2D);

        // bind this texture
        Renderer.get().glBindTexture(target, textureID);

        texture.setWidth(prepared.width);
        texture.setHeight(prepared.height);
        texture.setTextureHeight(prepared.texHeight);
        texture.setTextureWidth(prepared.texWidth);
        texture.setAlpha(prepared.alpha);

        if (target == SGL.GL_TEXTURE_2D) {
            Renderer.get().glTexParameteri(target, SGL.GL_TEXTURE_MIN_FILTER, minFilter);
            Renderer.get().glTexParameteri(target, SGL.GL_TEXTURE_MAG_FILTER, magFilter);

            if (Renderer.get().canTextureMirrorClamp()) {
                Renderer.get().glTexParameteri(SGL.GL_TEXTURE_2D, SGL.GL_TEXTURE_WRAP_S, SGL.GL_MIRROR_CLAMP_TO_EDGE_EXT);
                Renderer.get().glTexParameteri(SGL.GL_TEXTURE_2D, SGL.GL_TEXTURE_WRAP_T, SGL.GL_MIRROR_CLAMP_TO_EDGE_EXT);
            } else {
                Renderer.get().glTexParameteri(SGL.GL_TEXTURE_2D, SGL.GL_TEXTURE_WRAP_S, SGL.GL_CLAMP);
                Renderer.get().glTexParameteri(SGL.GL_TEXTURE_2D, SGL.GL_TEXTURE_WRAP_T, SGL.GL_CLAMP);
            }
        }

        Renderer.get().glTexImage2D(target,
                0,
                dstPixelFormat,
                texture.getTextureWidth(),
                texture.getTextureHeight(),
                0,
                prepared.srcPixelFormat,
                SGL.GL_UNSIGNED_BYTE,
                prepared.pixels);

        return texture;
    }

    private static void copyArea(BufferedImage image, int x, int y, int width, int height, int dx, int dy) {
        Graphics2D g = (Graphics2D) image.getGraphics();

        g.drawImage(image.getSubimage(x, y, width, height), x + dx, y + dy, null);
    }
}
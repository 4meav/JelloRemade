package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.debug.capture.gallery.GalleryGL;
import com.mentalfrostbyte.jello.debug.capture.gallery.PrimitiveGallery;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import org.newdawn.slick.opengl.TextureImpl;

/**
 * Hosts the shared {@link PrimitiveGallery} in a Sigma screen, as the old client's capture fork does
 * ({@code com.mentalfrostbyte.capture.GalleryScreen}). Only the {@link GalleryGL} implementation differs.
 */
public class GalleryScreen extends Screen {
    /** New-client GalleryGL on the compat GL layer: the same calls the ported GUI code makes. */
    public static final GalleryGL NEW_GL = new GalleryGL() {
        @Override
        public void pushMatrix() {
            GL11.glPushMatrix();
        }

        @Override
        public void popMatrix() {
            GL11.glPopMatrix();
        }

        @Override
        public void translate(float x, float y) {
            GL11.glTranslatef(x, y, 0.0F);
        }

        @Override
        public void scale(float sx, float sy) {
            GL11.glScalef(sx, sy, 1.0F);
        }

        @Override
        public void rotate(float degrees) {
            GL11.glRotatef(degrees, 0.0F, 0.0F, 1.0F);
        }

        @Override
        public void alphaFunc(int func, float ref) {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(func, ref);
        }

        @Override
        public void textState() {
            RenderSystem116.enableBlend();
            RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
            TextureImpl.unbind();
            RenderSystem116.bindTexture(0);
        }
    };

    private final PrimitiveGallery gallery = new PrimitiveGallery(NEW_GL);
    private int page = 0;
    /** Blur page radius, or -1 for a primitive page. */
    private int blurRadius = -1;

    public GalleryScreen() {
        super("Primitive Gallery");
    }

    void showPage(String name) {
        int p = PrimitiveGallery.pageIndex(name);
        if (p < 0) {
            throw new IllegalArgumentException("unknown gallery page " + name);
        }
        if (this.blurRadius >= 0) {
            this.gallery.endBlur();
            this.blurRadius = -1;
        }
        this.page = p;
    }

    /** The blur page: the runner draws the backdrop photo under the screen; this screen only drives the Sigma blur. */
    void showBlur(int radius) {
        if (this.blurRadius < 0) {
            this.gallery.beginBlur(radius);
        }
        this.blurRadius = radius;
        this.gallery.setBlurRadius(radius);
    }

    @Override
    public void draw(float partialTicks) {
        if (this.blurRadius >= 0) {
            this.gallery.setBlurRadius(this.blurRadius);
        } else {
            this.gallery.draw(this.page);
        }
        super.draw(partialTicks);
    }
}

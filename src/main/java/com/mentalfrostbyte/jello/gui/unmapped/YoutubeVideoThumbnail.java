package com.mentalfrostbyte.jello.gui.unmapped;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.network.ImageUtil;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * One song of the music player's grids: its artwork (loaded when scrolled into view), a hover blur with a play icon,
 * and the title. Ported verbatim; the artwork loads on a daemon thread with HTTP timeouts, and crops only when the
 * image is large enough.
 */
public class YoutubeVideoThumbnail extends Element {
    public static ColorHelper field20771 = new ColorHelper(
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            FontSizeAdjust.field14488,
            FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
    );
    public URL videoUrl = null;
    public volatile BufferedImage field20773;
    public boolean field20774 = false;
    private Texture field20775;
    private Texture field20776;
    private final Animation animation;

    @Override
    @SuppressWarnings({"deprecation", "removal"})
    protected void finalize() throws Throwable {
        try {
            if (this.field20775 != null) {
                Client.getInstance().addTexture(this.field20775);
            }

            if (this.field20776 != null) {
                Client.getInstance().addTexture(this.field20776);
            }
        } finally {
            super.finalize();
        }
    }

    public YoutubeVideoThumbnail(CustomGuiScreen var1, int x, int y, int width, int height, YoutubeVideoData video) {
        super(var1, video.videoId, x, y, width, height, field20771, video.title, false);
        URL videoUrl = null;

        try {
            videoUrl = URI.create(video.fullUrl).toURL();
        } catch (IllegalArgumentException | MalformedURLException excep) {
            Client.logger.warn("Invalid thumbnail URL {}", video.fullUrl);
        }

        this.videoUrl = videoUrl;
        this.animation = new Animation(125, 125);
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        boolean var5 = this.method13298() && this.getParent().getParent().method13114(newHeight, newWidth);
        this.animation.changeDirection(!var5 ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);

        super.updatePanelDimensions(newHeight, newWidth);
    }

    public boolean method13157() {
        if (this.getParent() != null && this.getParent().getParent() != null) {
            CustomGuiScreen var3 = this.getParent().getParent();
            if (var3 instanceof ScrollableContentPanel var4) {
                int var5 = var4.method13513() + var4.getHeightA() + this.getHeightA();
                int var6 = var4.method13513() - this.getHeightA();
                return this.getYA() <= var5 && this.getYA() >= var6;
            }
        }

        return true;
    }

    /** Off the render thread: the artwork, cropped to a square as upstream did. */
    private void loadArtwork() {
        if (this.videoUrl == null) {
            return;
        }

        try {
            URLConnection connection = this.videoUrl.openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            BufferedImage var3;
            try (InputStream in = connection.getInputStream()) {
                var3 = ImageIO.read(in);
            }

            if (var3 == null) {
                return;
            }

            if (var3.getHeight() != var3.getWidth()) {
                if (this.getText() != null && this.getText().contains("[NCS Release]") && var3.getWidth() >= 171 && var3.getHeight() >= 173) {
                    this.field20773 = var3.getSubimage(1, 3, 170, 170);
                } else if (var3.getWidth() >= 250 && var3.getHeight() >= 180) {
                    this.field20773 = var3.getSubimage(70, 0, 180, 180);
                } else {
                    int side = Math.min(var3.getWidth(), var3.getHeight());
                    this.field20773 = var3.getSubimage((var3.getWidth() - side) / 2, (var3.getHeight() - side) / 2, side, side);
                }
            } else {
                this.field20773 = var3;
            }
        } catch (IOException | RuntimeException var5x) {
            Client.logger.warn("Could not load the artwork {}: {}", this.videoUrl, var5x.toString());
        }
    }

    @Override
    public void draw(float partialTicks) {
        if (!this.method13157()) {
            if (this.field20775 != null) {
                this.field20775.release();
                this.field20775 = null;
            }

            if (this.field20776 != null) {
                this.field20776.release();
                this.field20776 = null;
            }
        } else {
            if (this.method13157() && !this.field20774) {
                this.field20774 = true;
                Thread thread = new Thread(this::loadArtwork, "Sigma Music artwork");
                thread.setDaemon(true);
                thread.start();
            }

            float var4 = this.animation.calcPercent();
            float var5 = (float) Math.round((float) (this.getXA() + 15) - 5.0F * var4);
            float var6 = (float) Math.round((float) (this.getYA() + 15) - 5.0F * var4);
            float var7 = (float) Math.round((float) (this.getWidthA() - 30) + 10.0F * var4);
            float var8 = (float) Math.round((float) (this.getWidthA() - 30) + 10.0F * var4);
            float tileX = (float) (this.getXA() + 15) - 5.0F * var4;
            float tileY = (float) (this.getYA() + 15) - 5.0F * var4;
            float side = (float) (this.getWidthA() - 30) + 10.0F * var4;
            if (GuiUx.six()) {
                GuiUx.shadow(tileX, tileY, side, side, GuiUx.radius("card"), "popover", partialTicks);
            } else {
                GuiUx.shadow(tileX, tileY, side, side, 20.0F, partialTicks);
            }
            BufferedImage artwork = this.field20773;
            if (this.field20775 == null && artwork == null) {
                cover(var5, var6, var7, var8, Resources.artworkPNG, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks * (1.0F - var4)));
                if (this.field20776 != null) {
                    cover(var5, var6, var7, var8, Resources.artworkPNG, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var4 * partialTicks));
                }
            } else {
                if (this.field20775 == null) {
                    try {
                        this.field20775 = BufferedImageUtil.getTexture("picture", artwork);
                    } catch (IOException var14) {
                        Client.logger.warn("Could not upload artwork", var14);
                    }
                }

                if (this.field20776 == null && var4 > 0.0F) {
                    try {
                        this.field20776 = BufferedImageUtil.getTexture("picture", ImageUtil.applyBlur(artwork, 14));
                    } catch (IOException var13) {
                        Client.logger.warn("Could not upload artwork blur", var13);
                    }
                } else if (var4 == 0.0F && this.field20776 != null) {
                    // PORT: upstream dropped the texture without releasing it.
                    this.field20776.release();
                    this.field20776 = null;
                }

                if (this.field20775 != null) {
                    cover(var5, var6, var7, var8, this.field20775, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks * (1.0F - var4)));
                }

                if (this.field20776 != null) {
                    cover(var5, var6, var7, var8, this.field20776, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var4 * partialTicks));
                }
            }

            float var9 = 50;
            if (this.method13212()) {
                var9 = 40;
            }

            float var10 = 0.5F + var4 / 2.0F;
            GuiUx.image(
                    (float) (this.getXA() + this.getWidthA() / 2) - (var9 / 2) * var10,
                    (float) (this.getYA() + this.getWidthA() / 2) - (var9 / 2) * var10,
                    var9 * var10,
                    var9 * var10,
                    Resources.playIconPNG,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var4 * partialTicks)
            );
            TrueTypeFont var11 = ResourceRegistry.JelloLightFont12;
            if (this.text != null) {
                RenderUtil.method11415(this);
                String[] var12 = this.getText().replaceAll("\\(.*\\)", "").replaceAll("\\[.*\\]", "").split(" - ");
                if (var12.length > 1) {
                    GuiUx.text(
                            var11,
                            (float) (this.getXA() + (this.getWidthA() - (int) GuiUx.width(var11, var12[1])) / 2),
                            (float) (this.getYA() + this.getWidthA() - 2),
                            var12[1],
                            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
                    );
                    GuiUx.text(
                            var11,
                            (float) (this.getXA() + (this.getWidthA() - (int) GuiUx.width(var11, var12[0])) / 2),
                            (float) (this.getYA() + this.getWidthA() - 2 + 13),
                            var12[0],
                            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
                    );
                } else if (var12.length == 1) {
                    GuiUx.text(
                            var11,
                            (float) (this.getXA() + (this.getWidthA() - (int) GuiUx.width(var11, var12[0])) / 2),
                            (float) (this.getYA() + this.getWidthA() - 2 + 6),
                            var12[0],
                            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
                    );
                }

                RenderUtil.restoreScissor();
            }
        }
    }

    private static void cover(float x, float y, float width, float height, Texture texture, int color) {
        if (GuiUx.six()) {
            GuiUx.rounded(x, y, width, height, GuiUx.radius("card"), texture, color);
        } else {
            GuiUx.image(x, y, width, height, texture, color);
        }
    }
}

package com.mentalfrostbyte.compat.dev;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.newdawn.slick.Color;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;
import com.mentalfrostbyte.jello.util.system.network.ImageUtil;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Development-only check of the compat render backend: fills, a gradient, an image, the shadow 9-slice, Jello fonts,
 * the 1.16 bitmap font, scissor and rounded corners, all drawn through the ported {@code RenderUtil}.
 * <p>
 * Opened with F7 in a development environment. With the environment variable {@code SIGMA_COMPAT_TEST} set, it opens
 * itself over the first screen after loading; with {@code SIGMA_COMPAT_TEST_OUT} set to a PNG path it also saves a screenshot there
 * after 30 frames and, in that automatic mode, stops the game. {@code SIGMA_COMPAT_TEST_PAGE=fonts} shows the font page
 * instead. Remove before release (temporary, lane F2).
 */
public final class CompatTestScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean AUTO_OPEN = System.getenv("SIGMA_COMPAT_TEST") != null && !WorldTest.AUTO;
    private static final @Nullable String SCREENSHOT_PATH = System.getenv("SIGMA_COMPAT_TEST_OUT");
    private static final boolean FONT_PAGE = "fonts".equals(System.getenv("SIGMA_COMPAT_TEST_PAGE"));
    private static boolean autoOpened;

    private final @Nullable Screen parent;
    private int frames;
    private boolean captured;
    /** The Alert backdrop (glReadPixels + ImageUtil blur) of the picture area, taken once from the last frame. */
    private @Nullable Texture frosted;

    private CompatTestScreen(@Nullable Screen parent) {
        super(Component.literal("Sigma compat test"));
        this.parent = parent;
    }

    /** From the keyboard hook: F7 opens the screen. */
    public static void onKey(int action, int key) {
        if (action != InputConstants.PRESS || key != InputConstants.KEY_F7 || !isDev()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.gui.screen();
        if (!(current instanceof CompatTestScreen)) {
            mc.gui.setScreen(new CompatTestScreen(current));
        }
    }

    /** From the client tick: automatic opening and the screenshot, both between frames. */
    public static void tick(Minecraft mc) {
        if (!isDev()) {
            return;
        }

        Screen current = mc.gui.screen();
        if (AUTO_OPEN && !autoOpened && current != null && mc.gui.overlay() == null) {
            autoOpened = true;
            mc.gui.setScreen(new CompatTestScreen(current));
        } else if (current instanceof CompatTestScreen screen && SCREENSHOT_PATH != null && !screen.captured && screen.frames >= 30) {
            screen.captured = true;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(mc, image));
        }
    }

    private static void save(Minecraft mc, NativeImage image) {
        try (image) {
            File file = new File(SCREENSHOT_PATH);
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
            LOGGER.info("Compat test screenshot saved to {}", file.getAbsolutePath());
        } catch (IOException e) {
            LOGGER.error("Could not save the compat test screenshot", e);
        }

        if (AUTO_OPEN) {
            mc.stop();
        }
    }

    private static boolean isDev() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        // Sigma screens paint their own background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        this.frames++;
        SigmaFrame.begin(graphics, false);
        try {
            if (FONT_PAGE) {
                this.drawFonts();
            } else {
                this.draw();
            }
        } finally {
            SigmaFrame.end();
        }
    }

    private void draw() {
        int width = SigmaFrame.getWindowWidth();
        int height = SigmaFrame.getWindowHeight();
        RenderUtil.drawRect(0.0F, 0.0F, (float) width, (float) height, 0xFF202028);

        // Fills: opaque, translucent overlap, and a four-corner gradient.
        RenderUtil.drawRect(40.0F, 40.0F, 240.0F, 140.0F, 0xFF3D8BFF);
        RenderUtil.drawRect(180.0F, 100.0F, 330.0F, 200.0F, 0x80FF5050);
        RenderUtil.drawQuad(40, 160, 160, 220, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF);

        // Image (Slick texture from the migrated assets) with its 1:1 size.
        Texture logo = Resources.logoLargePNG;
        RenderUtil.drawImage(380.0F, 40.0F, (float) logo.getImageWidth(), (float) logo.getImageHeight(), logo);

        // Colored images: channel order and LINEAR scaling.
        Texture background = Resources.backgroundPNG;
        RenderUtil.drawImage(640.0F, 180.0F, 200.0F, 112.0F, background);
        RenderUtil.drawImage(640.0F, 310.0F, 64.0F, 64.0F, Resources.cxPNG);
        RenderUtil.drawImage(720.0F, 310.0F, 64.0F, 64.0F, Resources.codyPNG);

        // Shadow 9-slice around a white panel, like Jello frames, on a light area so the shadow shows.
        RenderUtil.drawRect(350.0F, 180.0F, 630.0F, 330.0F, 0xFFE4E4EA);
        RenderUtil.drawRoundedRect(380.0F, 200.0F, 220.0F, 110.0F, 14.0F, 0.8F);
        RenderUtil.drawRect(380.0F, 200.0F, 600.0F, 310.0F, 0xFFFFFFFF);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20, 395.0F, 215.0F, "Panel with shadow", 0xFF303030);

        // Rounded corners (drawCircle points) and a rounded button.
        RenderUtil.drawRoundedButton(640.0F, 40.0F, 160.0F, 50.0F, 10.0F, 0xFF2A9D8F);
        RenderUtil.drawRoundedRect(640.0F, 110.0F, 160.0F, 50.0F, 12.0F, 0xFFE9C46A);

        // Jello floating panel (Alert): radius 10 corners and the floating_corner shadow, drawn per framebuffer pixel.
        RenderUtil.method11465(270, 405, 110, 55, 0xFFFFFFFF);

        // Frosted glass as a Jello Alert builds it: a readback of the picture and lines (scale 5, blur 10), drawn below.
        if (this.frosted == null && this.frames >= 20) {
            try {
                this.frosted = BufferedImageUtil.getTexture("blur",
                        ImageUtil.method35036(640, 180, 200, 112, 5, 10, ClientColors.LIGHT_GREYISH_BLUE.getColor(), true));
            } catch (IOException e) {
                LOGGER.error("Frosted backdrop failed", e);
            }
        }

        if (this.frosted != null) {
            RenderUtil.drawImage(400.0F, 360.0F, 200.0F, 112.0F, this.frosted);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 406.0F, 364.0F, "glReadPixels + ImageUtil blur", 0xFFFFFFFF);
        }

        // Smooth points (drawCircle) and smooth lines (GL_LINE_SMOOTH with blending), widths 1, 2 and 3.5.
        RenderUtil.drawCircle(660.0F, 200.0F, 8.0F, 0xFFFFFFFF);
        RenderUtil.drawCircle(690.0F, 200.0F, 20.0F, 0xFFE76F51);
        RenderUtil.drawCircle(735.0F, 205.0F, 36.0F, 0x80FFFFFF);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(770, 771);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        float[] widths = {1.0F, 2.0F, 3.5F};
        for (int i = 0; i < widths.length; i++) {
            GL11.glLineWidth(widths[i]);
            GL11.glBegin(GL11.GL_LINES);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glVertex2f(650.0F, 240.0F + i * 18.0F);
            GL11.glColor4f(0.4F, 0.8F, 1.0F, 1.0F);
            GL11.glVertex2f(840.0F, 228.0F + i * 18.0F);
            GL11.glEnd();
        }

        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        // Jello fonts.
        RenderUtil.drawString(ResourceRegistry.JelloLightFont40, 40.0F, 240.0F, "Jello compat test", 0xFFFFFFFF);
        RenderUtil.drawString(ResourceRegistry.JelloMediumFont25, 40.0F, 290.0F, "Medium 25 with text shadow", 0xFFFFFFFF,
                FontSizeAdjust.field14488, FontSizeAdjust.field14489, true);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont18, 40.0F, 325.0F, "Light 18: The quick brown fox jumps over the lazy dog 0123456789", 0xFFB0B0B0);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont18_1, 40.0F, 350.0F, "Glow font 18", 0xFFFFFFFF);

        // The 1.16 bitmap font (DefaultClientFont, x2).
        ResourceRegistry.DefaultClientFont.drawString(40.0F, 385.0F, "DefaultClientFont §cred §agreen §rwhite", Color.white);

        // Scissor: the text is clipped to a 200 x 30 box.
        RenderUtil.drawRect(40.0F, 430.0F, 240.0F, 460.0F, 0xFF404050);
        RenderUtil.startScissor(40.0F, 430.0F, 200.0F, 30.0F);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont25, 30.0F, 432.0F, "Clipped by the scissor box on both sides", 0xFFFFD166);
        RenderUtil.restoreScissor();
    }

    /** Distance-field glyphs: chars outside the 1.16 atlas, scaled text, and tabular digits. */
    private void drawFonts() {
        RenderUtil.drawRect(0.0F, 0.0F, (float) SigmaFrame.getWindowWidth(), (float) SigmaFrame.getWindowHeight(), 0xFF202028);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont25, 20.0F, 14.0F, "Loading… ← ↑ → ↓ ✓ ★ — “quotes” €5 ™", 0xFFFFFFFF);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20, 20.0F, 50.0F, "Привет · Ελληνικά · 日本語のテキスト · 한국어 · İstanbul Łódź", 0xFFB0D0FF);
        RenderUtil.drawString(ResourceRegistry.JelloMediumFont20, 20.0F, 82.0F, "Medium 20 with shadow → 100% … ✓", 0xFFFFFFFF,
                FontSizeAdjust.field14488, FontSizeAdjust.field14489, true);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont12, 20.0F, 114.0F, "Light 12: Café naïve … → ✓ 日本 Ж", 0xFFFFFFFF);

        // Scaled text (glScalef): distance-field glyphs for all chars.
        float[] scales = {2.5F, 1.5F, 0.75F};
        float y = 140.0F;
        for (float scale : scales) {
            GL11.glPushMatrix();
            GL11.glTranslatef(20.0F, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20, 0.0F, 0.0F, "Scaled x" + scale + " Jello → …", 0xFFFFFFFF);
            GL11.glPopMatrix();
            y += 28.0F * scale + 6.0F;
        }

        // Tabular digits: proportional (left) vs tabular() (right), the same numbers stacked.
        String[] numbers = {"X 1111.1  Y 64.0", "X 8088.8  Y 71.5", "X -123.4  Y 100.9", "Ping 17ms  ETA 1:01"};
        for (int i = 0; i < numbers.length; i++) {
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20, 20.0F, 290.0F + i * 24.0F, numbers[i], 0xFFE9C46A);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20.tabular(), 300.0F, 290.0F + i * 24.0F, numbers[i], 0xFF2A9D8F);
        }

        RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 20.0F, 392.0F, "proportional", 0xFF808080);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 300.0F, 392.0F, "tabular()", 0xFF808080);
        int width = ResourceRegistry.JelloLightFont20.tabular().getWidth("0123456789");
        RenderUtil.drawRect(300.0F, 420.0F, 300.0F + width, 422.0F, 0xFF2A9D8F);

        // Glyphs first drawn on later frames: their fields are written into an atlas page already on the GPU.
        GL11.glPushMatrix();
        GL11.glTranslatef(560.0F, 425.0F, 0.0F);
        GL11.glScalef(1.5F, 1.5F, 1.0F);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20.tabular(), 0.0F, 0.0F, "frame " + this.frames + " → " + (char) ('А' + this.frames % 32), 0xFFE9C46A);
        GL11.glPopMatrix();

        // Bitmap (1.00) next to distance field (1.03): the switch a zoom animation crosses.
        float[] near = {1.0F, 1.03F};
        for (int i = 0; i < near.length; i++) {
            GL11.glPushMatrix();
            GL11.glTranslatef(560.0F, 290.0F + i * 30.0F, 0.0F);
            GL11.glScalef(near[i], near[i], 1.0F);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont20, 0.0F, 0.0F, "Jello Light x" + near[i], 0xFFFFFFFF);
            GL11.glPopMatrix();
            GL11.glPushMatrix();
            GL11.glTranslatef(560.0F, 350.0F + i * 30.0F, 0.0F);
            GL11.glScalef(near[i], near[i], 1.0F);
            RenderUtil.drawString(ResourceRegistry.JelloMediumFont20, 0.0F, 0.0F, "Medium x" + near[i], 0xFFFFFFFF);
            GL11.glPopMatrix();
        }
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20.tabular(), 300.0F, 424.0F, "0123456789", 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

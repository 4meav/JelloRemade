package com.mentalfrostbyte.jello.ui6.dev;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Node;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Dev-only sample of everything UI 6 can do so far: a glass card over the world, text at four sizes, a rounded cover-fit
 * image, shapes, buttons with spring hover and press, keyboard focus and a runtime accent taken from an image.
 *
 * <p>{@code F10} in a dev environment opens and closes it (see {@link Ui6Dev}). Open it in a world to see the glass blur the
 * game behind it; on the title screen there is no world to capture, so the card is a frosted tint over a backdrop image.
 */
public final class Ui6SampleScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String IMAGE = "assets/sigma/gui/background/background.png";
    private static final float[] SIZES = {12.0F, 14.0F, 18.0F, 28.0F};

    private final Ui6Input input = new Ui6Input();
    private final Ui6Anim anim = new Ui6Anim();
    private final Spring open = new Spring(Spring.BOUNCY, 0.0F);
    private @Nullable BufferedImage accentSource;
    private boolean accentSourceTried;

    public Ui6SampleScreen() {
        super(Component.literal("Jello UI 6 sample"));
        this.open.setTarget(1.0F);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** No vanilla dim or blur: the glass card does its own. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        this.input.beginFrame(Ui6Scale.mouseX(), Ui6Scale.mouseY());
        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (!c.isEnabled()) {
                return;
            }

            this.draw(c);
        }
    }

    private void draw(Ui6Canvas c) {
        Minecraft mc = Minecraft.getInstance();
        float rootW = c.rootWidth();
        float rootH = c.rootHeight();

        // Without a world there is nothing to blur: show a picture behind the card.
        Ui6Texture picture = Ui6Texture.resource(IMAGE);
        if (mc.level == null && picture != null) {
            c.image(picture, 0.0F, 0.0F, rootW, rootH, 0.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
        }

        Ui6Font title = Ui6Font.get("title");
        Ui6Font body = Ui6Font.get("body");
        Ui6Font ui = Ui6Font.get("ui");
        Ui6Tokens.TypeStyle headline = Ui6Tokens.type("headline");
        Ui6Tokens.TypeStyle bodyStyle = Ui6Tokens.type("body");
        Ui6Tokens.TypeStyle caption = Ui6Tokens.type("caption");

        // Layout: a column of rows, built every frame (it is a handful of nodes).
        float pad = Ui6Tokens.spacing("xl") + 4.0F;
        float gap = Ui6Tokens.spacing("lg");
        Ui6Node root = Ui6Node.column().gap(gap).padding(pad).align(Ui6Node.Align.STRETCH).width(Ui6Node.Size.fixed(720.0F)).height(Ui6Node.Size.fit());

        Ui6Node titleNode = Ui6Node.leaf(title.width("Jello UI 6", headline.size()), title.lineHeight(headline.size()));
        Ui6Node subtitleNode = Ui6Node.leaf(body.width("Vector shapes, text and glass at the framebuffer's own resolution",
                bodyStyle.size()), body.lineHeight(bodyStyle.size()));
        Ui6Node sizesRow = Ui6Node.row().gap(22.0F).align(Ui6Node.Align.END);
        Ui6Node[] sizeNodes = new Ui6Node[SIZES.length];
        for (int i = 0; i < SIZES.length; i++) {
            sizeNodes[i] = Ui6Node.leaf(body.width("Aa " + (int) SIZES[i], SIZES[i]), body.lineHeight(SIZES[i]));
            sizesRow.add(sizeNodes[i]);
        }

        Ui6Node midRow = Ui6Node.row().gap(20.0F).align(Ui6Node.Align.CENTER);
        Ui6Node imageNode = Ui6Node.leaf(230.0F, 132.0F);
        Ui6Node infoColumn = Ui6Node.column().gap(6.0F).width(Ui6Node.Size.fill());
        Ui6Node[] infoNodes = new Ui6Node[4];
        for (int i = 0; i < infoNodes.length; i++) {
            infoNodes[i] = Ui6Node.leaf(0.0F, body.lineHeight(bodyStyle.size()));
            infoColumn.add(infoNodes[i]);
        }

        midRow.add(imageNode).add(infoColumn);
        Ui6Node shapesRow = Ui6Node.row().gap(18.0F).align(Ui6Node.Align.CENTER);
        Ui6Node[] shapeNodes = {Ui6Node.leaf(40.0F, 40.0F), Ui6Node.leaf(40.0F, 40.0F), Ui6Node.leaf(80.0F, 40.0F),
                Ui6Node.leaf(120.0F, 28.0F), Ui6Node.leaf(40.0F, 40.0F)};
        for (Ui6Node node : shapeNodes) {
            shapesRow.add(node);
        }

        Ui6Node buttonsRow = Ui6Node.row().gap(12.0F);
        float[] buttonWidths = {100.0F, 100.0F, 100.0F, 170.0F, 100.0F};
        Ui6Node[] buttonNodes = new Ui6Node[buttonWidths.length];
        for (int i = 0; i < buttonWidths.length; i++) {
            buttonNodes[i] = Ui6Node.leaf(buttonWidths[i], 40.0F);
            buttonsRow.add(buttonNodes[i]);
        }

        root.add(titleNode).add(subtitleNode).add(sizesRow).add(midRow).add(shapesRow).add(buttonsRow);
        root.layout(0.0F, 0.0F, rootW, rootH);
        float originX = Math.round((rootW - root.w()) * 0.5F);
        float originY = Math.round((rootH - root.h()) * 0.5F);
        root.layout(originX, originY, rootW, rootH);

        // The card opens with a bouncy spring: fades in and settles from slightly small.
        float o = this.open.get();
        float cx = root.x() + root.w() * 0.5F;
        float cy = root.y() + root.h() * 0.5F;
        c.push();
        c.opacity(Math.min(1.0F, o * 1.6F));
        c.scaleAbout(0.94F + 0.06F * o, cx, cy);
        c.glass(root.x(), root.y(), root.w(), root.h(), Ui6Tokens.glassRadius("tinted"), com.mentalfrostbyte.jello.ui6.JelloUi.glass());

        int white = 0xFFFFFFFF;
        int soft = Ui6Color.withAlpha(white, 0.78F);
        c.text(title, "Jello UI 6", titleNode.x(), titleNode.y(), headline.size(), white);
        c.text(body, "Vector shapes, text and glass at the framebuffer's own resolution", subtitleNode.x(), subtitleNode.y(),
                bodyStyle.size(), soft);

        for (int i = 0; i < SIZES.length; i++) {
            c.text(body, "Aa " + (int) SIZES[i], sizeNodes[i].x(), sizeNodes[i].y(), SIZES[i], white);
        }

        if (picture != null) {
            c.image(picture, imageNode.x(), imageNode.y(), imageNode.w(), imageNode.h(), Ui6Tokens.radius("card"), Ui6Canvas.Fit.COVER, white);
        }

        String[] info = {
                String.format(Locale.ROOT, "UI scale %.2f  (GUI scale %s%d)", Ui6Scale.get(), Ui6Scale.guiScaleIsAuto() ? "Auto " : "", Ui6Scale.guiScale()),
                String.format(Locale.ROOT, "Framebuffer %d x %d px", Ui6Scale.framebufferWidth(), Ui6Scale.framebufferHeight()),
                String.format(Locale.ROOT, "Logical %.0f x %.0f units", rootW, rootH),
                String.format(Locale.ROOT, "Accent #%06X  (%s style)", Ui6Theme.accent() & 0xFFFFFF, JelloUi.style().label())};
        for (int i = 0; i < infoNodes.length; i++) {
            c.text(body, info[i], infoNodes[i].x(), infoNodes[i].y(), bodyStyle.size(), soft);
        }

        // Shapes: circle, ring, pill, line, rounded square.
        int accent = Ui6Theme.accent();
        c.circle(shapeNodes[0].x() + 20.0F, shapeNodes[0].y() + 20.0F, 20.0F, accent);
        c.ring(shapeNodes[1].x() + 20.0F, shapeNodes[1].y() + 20.0F, 20.0F, 3.0F, white);
        c.roundRect(shapeNodes[2].x(), shapeNodes[2].y(), 80.0F, 40.0F, 9999.0F, Ui6Color.withAlpha(white, 0.2F), 1.0F, Ui6Color.withAlpha(white, 0.6F));
        c.line(shapeNodes[3].x() + 4.0F, shapeNodes[3].y() + 24.0F, shapeNodes[3].x() + 116.0F, shapeNodes[3].y() + 4.0F, 3.0F, white);
        c.roundRect(shapeNodes[4].x(), shapeNodes[4].y(), 40.0F, 40.0F, 10.0F, Ui6Theme.card());
        float noteX = shapeNodes[4].x() + 56.0F;
        float noteW = root.x() + root.w() - pad - noteX;
        c.text(ui, ui.fit("Shapes are distance fields: sharp at any scale", caption.size(), noteW), noteX,
                shapeNodes[4].y() + 12.0F, caption.size(), Ui6Color.withAlpha(white, 0.7F));

        // Buttons.
        if (Ui6Widgets.button(c, this.input, this.anim, "primary", "Primary", buttonNodes[0].x(), buttonNodes[0].y(),
                buttonNodes[0].w(), buttonNodes[0].h(), Ui6Widgets.ButtonKind.PRIMARY)) {
            LOGGER.info("UI 6 sample: primary clicked");
        }

        Ui6Widgets.button(c, this.input, this.anim, "glass", "Glass", buttonNodes[1].x(), buttonNodes[1].y(),
                buttonNodes[1].w(), buttonNodes[1].h(), Ui6Widgets.ButtonKind.GLASS);
        Ui6Widgets.button(c, this.input, this.anim, "ghost", "Ghost", buttonNodes[2].x(), buttonNodes[2].y(),
                buttonNodes[2].w(), buttonNodes[2].h(), Ui6Widgets.ButtonKind.GHOST);
        if (Ui6Widgets.button(c, this.input, this.anim, "accent", "Accent from image", buttonNodes[3].x(), buttonNodes[3].y(),
                buttonNodes[3].w(), buttonNodes[3].h(), Ui6Widgets.ButtonKind.PRIMARY)) {
            BufferedImage source = this.accentSource();
            if (source != null) {
                Ui6Theme.setAccent(Ui6Theme.accentFromImage(source));
            }
        }

        if (Ui6Widgets.button(c, this.input, this.anim, "reset", "Reset", buttonNodes[4].x(), buttonNodes[4].y(),
                buttonNodes[4].w(), buttonNodes[4].h(), Ui6Widgets.ButtonKind.GHOST)) {
            Ui6Theme.resetAccent();
        }

        c.pop();
        String hint = "UI 6 sample   F10 closes";
        float hintX = Math.round(cx - ui.width(hint, caption.size()) * 0.5F);
        float hintY = root.y() + root.h() + 22.0F;
        float hintW = ui.width(hint, caption.size());
        c.roundRect(hintX - 14.0F, hintY - 7.0F, hintW + 28.0F, 28.0F, 14.0F, Ui6Color.withAlpha(0xFF000000, 0.4F));
        c.text(ui, hint, hintX, hintY, caption.size(), white);
    }

    private @Nullable BufferedImage accentSource() {
        if (!this.accentSourceTried) {
            this.accentSourceTried = true;
            try (InputStream in = Ui6SampleScreen.class.getClassLoader().getResourceAsStream(IMAGE)) {
                this.accentSource = in == null ? null : ImageIO.read(in);
            } catch (IOException e) {
                LOGGER.warn("UI 6 sample: couldn't read {}", IMAGE, e);
            }
        }

        return this.accentSource;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.input.mouseDown()) {
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.input.mouseUp()) {
            return true;
        }

        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.input.keyPressed(event)) {
            return true;
        }

        return super.keyPressed(event);
    }
}

package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;


/**
 * The "MiniMap 2" options card of the Hud board: shape, rotate, zoom and the five switches in one glass card on the
 * left, beside the live minimap. Open it with {@link #open}, the "MiniMap options" key, or by clicking the
 * minimap while chat is open. The controls are the UI 6 widget kit's; coordinates are the board's pixels.
 */
public final class AtlasHudPanelScreen extends Ui6Screen {
    /** Right of the left module column, so the minimap stays in view beside the card. */
    private static final float X = 128.0F;
    private static final float Y = 92.0F;
    private static final float W = 304.0F;
    private static final float H = 402.0F;
    private static final float LEFT = X + 18.0F;
    private static final float RIGHT = X + W - 18.0F;
    private static final float TRACK_X = LEFT + 64.0F;
    private static final float TRACK_W = 160.0F;
    private static final float ZOOM_STEP = 0.25F;

    private final @Nullable Screen parent;
    private final HudStyle.Smooth appear = new HudStyle.Smooth(14.0F);

    private AtlasHudPanelScreen(@Nullable Screen parent) {
        super(Component.literal("MiniMap 2"));
        this.parent = parent;
        this.appear.to(0.0F);
    }

    /** True when there is a MiniMap module to set up, so a button for the card is worth showing. */
    public static boolean available() {
        return settings() != null;
    }

    /** Opens the card over the game; closing it returns to {@code parent} (null: the game). */
    public static void open(@Nullable Screen parent) {
        Minecraft.getInstance().gui.setScreen(new AtlasHudPanelScreen(parent));
    }

    private static @Nullable HudSettings settings() {
        MiniMap module = AtlasHudEntry.module(MiniMap.class);
        return module == null ? null : module.atlas();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    /** The card is drawn at the boards' size and shrinks to fit short windows. */
    @Override
    protected float density() {
        // a screen, unlike the HUD: the 1280x720 board fits the window, as on the other Atlas screens
        float fit = Math.min(Ui6Scale.framebufferWidth() / Ui6Scale.get() / 1280.0F,
                Ui6Scale.framebufferHeight() / Ui6Scale.get() / 720.0F);
        return Math.min(Math.max(0.2F, fit), (Ui6Scale.logicalHeight() - 8.0F) / (Y + H));
    }

    @Override
    protected void draw(Ui6Context ui) {
        HudSettings settings = settings();
        if (settings == null) {
            return;
        }
        // later widgets lie on top: everywhere outside closes, the card itself swallows the pointer
        if (ui.input.widget("outside", 0.0F, 0.0F, ui.width(), ui.height(), false).clicked()) {
            this.onClose();
            return;
        }
        ui.input.block("card", X, Y, W, H);

        // the board's off track is stronger than the light palette's, to read on glass
        Ui6Palette p = Ui6Palette.light();
        ui.setPalette(new Ui6Palette(p.surface(), p.panel(), p.field(), p.ink(), p.muted(), p.faint(), p.divider(),
                p.hover(), p.selected(), HudStyle.switchOff(), p.raised(), p.danger(), false, null));

        Ui6Canvas c = ui.canvas();
        float shown = this.appear.to(1.0F);
        c.push();
        c.opacity(Math.min(1.0F, shown * 1.4F));
        c.translate(-12.0F * (1.0F - shown), 0.0F);
        this.card(ui, settings);
        c.pop();
    }

    private void card(Ui6Context ui, HudSettings settings) {
        Ui6Canvas c = ui.canvas();
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        c.glass(X, Y, W, H, HudStyle.cardRadius(), HudStyle.panel());
        float caption = HudStyle.caption(), section = HudStyle.small(), body = HudStyle.body();
        float title = HudStyle.title() + 2.0F;

        // JELLO ATLAS, tracked out
        float x = LEFT;
        for (char letter : "JELLO ATLAS".toCharArray()) {
            x += ui.textMiddle(medium, String.valueOf(letter), x, 115, section, HudStyle.inkMuted()) + 0.99F;
        }
        float name = ui.textMiddle(light, "MiniMap 2", LEFT, 138, title, HudStyle.ink());
        Ui6Widgets.badge(ui, JelloText.t("atlas.hud.panel.new", "New"), LEFT + name + 10, 138, Ui6Theme.accentPressed());

        ui.textMiddle(medium, JelloText.t("atlas.hud.panel.shape", "Shape"), LEFT, 168, caption, HudStyle.inkMuted());
        int shape = settings.round() ? 1 : 0;
        int chosen = Ui6Controls.segmented(ui, "shape", new String[]{JelloText.t("atlas.hud.panel.square", "Square"), JelloText.t("atlas.hud.panel.round", "Round")}, shape, LEFT, 181,
                RIGHT - LEFT, 34);
        if (chosen != shape) {
            settings.shape.setModeByIndex(chosen);
        }

        row(ui, JelloText.t("atlas.hud.panel.rotate", "Rotate with view"), 239, settings.rotate);

        // zoom: a slider in steps of .25
        ui.textMiddle(light, JelloText.t("atlas.hud.panel.zoom", "Zoom"), LEFT + 4, 274, body, HudStyle.ink());
        float min = settings.zoom.getMin();
        float max = settings.zoom.getMax();
        float value = settings.zoom.getCurrentValue();
        float dragged = Ui6Controls.slider(ui, "zoom", value, min, max, TRACK_X, 264, TRACK_W);
        if (Math.abs(dragged - value) > 1.0E-3F) {
            // an arrow key moves less than a step: take a whole one
            float next = ui.input.keys("zoom").isEmpty() ? Math.round(dragged / ZOOM_STEP) * ZOOM_STEP
                    : value + Math.copySign(ZOOM_STEP, dragged - value);
            settings.zoom.setCurrentValue(Math.max(min, Math.min(max, next)));
        }
        ui.textMiddle(medium, format(settings.zoom.getCurrentValue()), RIGHT - 4, 274, HudStyle.text(), HudStyle.ink(),
                Ui6Canvas.Align.RIGHT);

        Ui6Widgets.divider(ui, LEFT, 297, RIGHT - LEFT);

        row(ui, JelloText.t("atlas.hud.panel.route", "Route line"), 320, settings.route);
        row(ui, JelloText.t("atlas.hud.panel.arrows", "Waypoint edge arrows"), 356, settings.arrows);
        row(ui, JelloText.t("atlas.hud.panel.party", "Party members"), 392, settings.party);
        row(ui, JelloText.t("atlas.hud.panel.coordinates", "Coordinates"), 428, settings.coordinates);
        row(ui, JelloText.t("atlas.hud.panel.north", "North marker"), 464, settings.north);
    }

    /** A label and its switch; a click anywhere in the row flips it. */
    private static void row(Ui6Context ui, String label, float middle, BooleanSetting setting) {
        boolean onRow = ui.input.widget("row " + label, LEFT, middle - 18, RIGHT - LEFT, 36, false).clicked();
        ui.textMiddle(HudStyle.light(), label, LEFT + 4, middle, HudStyle.body(), HudStyle.ink());
        boolean value = Ui6Controls.toggle(ui, label, setting.getCurrentValue() != onRow,
                RIGHT - 4 - Ui6Controls.toggleWidth(), middle - Ui6Controls.toggleHeight() / 2.0F);
        if (value != setting.getCurrentValue()) {
            setting.setCurrentValue(value);
        }
    }

    private static String format(float zoom) {
        String text = JelloNumbers.decimal(zoom, 2);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return (Character.isDigit(text.charAt(text.length() - 1)) ? text : text + "0") + "×";
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        HudSettings settings = settings();
        if (settings != null && settings.options.isBound() && settings.options.getKey().getValue() == event.key()) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}

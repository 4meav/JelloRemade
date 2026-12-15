package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The "MiniMap 2" options card of the Hud board: shape, rotate, zoom and the five switches in one glass card on the
 * left, with the minimap live behind it. Open it with {@link #open}, the "MiniMap options" key, or by clicking the
 * minimap while chat is open.
 */
public final class AtlasHudPanelScreen extends Screen {
    private static final float X = 28.0F;
    private static final float Y = 92.0F;
    private static final float W = 304.0F;
    private static final float H = 402.0F;
    private static final float LEFT = X + 18.0F;
    private static final float RIGHT = X + W - 18.0F;
    private static final float TRACK_X = LEFT + 64.0F;
    private static final float TRACK_W = 160.0F;

    private final @Nullable Screen parent;
    private final HudStyle.Smooth segment = new HudStyle.Smooth(18.0F);
    private final HudStyle.Smooth[] knobs = new HudStyle.Smooth[6];
    private final HudStyle.Smooth appear = new HudStyle.Smooth(14.0F);
    private boolean draggingZoom;

    private AtlasHudPanelScreen(@Nullable Screen parent) {
        super(Component.literal("MiniMap 2"));
        this.parent = parent;
        for (int i = 0; i < this.knobs.length; i++) {
            this.knobs[i] = new HudStyle.Smooth(22.0F);
        }
        this.appear.to(0.0F);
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
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    /** The card is drawn at the boards' size and shrinks to fit short windows. */
    private static float scale() {
        return Math.min(HudPainter.boardScale(), (Ui6Scale.logicalHeight() - 8.0F) / (Y + H));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        HudSettings settings = settings();
        if (settings == null) {
            return;
        }
        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (!c.isEnabled()) {
                return;
            }
            float shown = this.appear.to(1.0F);
            float scale = scale();
            c.scaleAbout(scale, 0.0F, 0.0F);
            c.opacity(Math.min(1.0F, shown * 1.4F));
            c.translate(-12.0F * (1.0F - shown), 0.0F);
            this.draw(c, settings);
        }
    }

    private void draw(Ui6Canvas c, HudSettings settings) {
        Ui6Font light = HudStyle.light();
        Ui6Font medium = HudStyle.medium();
        c.glass(X, Y, W, H, HudStyle.cardRadius(), HudStyle.panel());
        float caption = HudStyle.caption(), section = HudStyle.small(), body = HudStyle.body(), small = HudStyle.text();
        float title = HudStyle.title() + 2.0F;

        // JELLO ATLAS, tracked out
        float x = LEFT;
        for (char letter : "JELLO ATLAS".toCharArray()) {
            String s = String.valueOf(letter);
            x += text(c, medium, s, x, centred(medium, section, 115), section, HudStyle.inkMuted()) + 0.99F;
        }
        float name = text(c, light, "MiniMap 2", LEFT, centred(light, title, 138), title, HudStyle.ink());
        float badge = HudStyle.caption() - 1.5F;
        float chip = medium.width("New", badge) + 16.0F;
        c.roundRect(LEFT + name + 10, 128, chip, 20, HudStyle.pillRadius(20), Ui6Theme.accentSoft());
        text(c, medium, "New", LEFT + name + 10 + chip / 2.0F, centred(medium, badge, 138), badge, Ui6Theme.accentPressed(),
                Ui6Canvas.Align.CENTER);

        // shape: a segmented control
        text(c, medium, "Shape", LEFT, centred(medium, caption, 168), caption, HudStyle.inkMuted());
        c.roundRect(LEFT, 181, RIGHT - LEFT, 34, HudStyle.pillRadius(34), Ui6Color.mulAlpha(HudStyle.divider(), 0.7F));
        float half = (RIGHT - LEFT - 8.0F) / 2.0F;
        float at = this.segment.to(settings.round() ? 1.0F : 0.0F);
        float thumb = LEFT + 3 + at * (half + 2);
        c.shadow(thumb, 184, half, 28, HudStyle.pillRadius(28), HudStyle.markerShadow());
        c.roundRect(thumb, 184, half, 28, HudStyle.pillRadius(28), HudStyle.surface());
        for (int i = 0; i < 2; i++) {
            boolean selected = settings.round() == (i == 1);
            Ui6Font font = selected ? medium : light;
            text(c, font, i == 0 ? "Square" : "Round", LEFT + 3 + i * (half + 2) + half / 2.0F, centred(font, small, 198),
                    small, selected ? HudStyle.ink() : HudStyle.inkMuted(), Ui6Canvas.Align.CENTER);
        }

        this.row(c, 0, "Rotate with view", 239, settings.rotate);

        // zoom: a slider
        text(c, light, "Zoom", LEFT + 4, centred(light, body, 274), body, HudStyle.ink());
        float min = settings.zoom.getMin();
        float value = settings.zoom.getCurrentValue();
        float part = (value - min) / (settings.zoom.getMax() - min);
        c.roundRect(TRACK_X, 272, TRACK_W, 4, 2, HudStyle.switchOff());
        c.roundRect(TRACK_X, 272, TRACK_W * part, 4, 2, HudStyle.accent());
        float knob = TRACK_X + TRACK_W * part;
        c.shadow(knob - 8, 266, 16, 16, 8, HudStyle.markerShadow());
        c.circle(knob, 274, 8, HudStyle.accent());
        c.circle(knob, 274, 6, HudStyle.surface());
        text(c, medium, format(value), RIGHT - 4, centred(medium, small, 274), small, HudStyle.ink(), Ui6Canvas.Align.RIGHT);

        c.rect(LEFT, 297, RIGHT - LEFT, 1, HudStyle.divider());

        this.row(c, 1, "Route line", 320, settings.route);
        this.row(c, 2, "Waypoint edge arrows", 356, settings.arrows);
        this.row(c, 3, "Party members", 392, settings.party);
        this.row(c, 4, "Coordinates", 428, settings.coordinates);
        this.row(c, 5, "North marker", 464, settings.north);
    }

    private static String format(float zoom) {
        String text = String.format(Locale.ROOT, "%.2f", zoom);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return (text.endsWith(".") ? text + "0" : text) + "×";
    }

    private static float text(Ui6Canvas c, Ui6Font font, String text, float x, float y, float size, int color) {
        return text(c, font, text, x, y, size, color, Ui6Canvas.Align.LEFT);
    }

    private static float text(Ui6Canvas c, Ui6Font font, String text, float x, float y, float size, int color,
                              Ui6Canvas.Align align) {
        return HudPainter.text(c, scale(), font, text, x, y, size, color, align);
    }

    private static float centred(Ui6Font font, float size, float middle) {
        return middle - font.lineHeight(size) / 2.0F;
    }

    private void row(Ui6Canvas c, int index, String label, float middle, BooleanSetting setting) {
        float size = HudStyle.body();
        text(c, HudStyle.light(), label, LEFT + 4, centred(HudStyle.light(), size, middle), size, HudStyle.ink());
        float on = this.knobs[index].to(setting.getCurrentValue() ? 1.0F : 0.0F);
        float x = RIGHT - 4 - 34;
        c.roundRect(x, middle - 10, 34, 20, HudStyle.pillRadius(20),
                Ui6Color.lerp(HudStyle.switchOff(), HudStyle.accent(), on));
        float knob = x + 2 + 8 + 14 * on;
        c.shadow(knob - 8, middle - 8, 16, 16, 8, HudStyle.markerShadow());
        c.circle(knob, middle, 8, HudStyle.surface());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        HudSettings settings = settings();
        if (settings == null || event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }
        float scale = scale();
        float mx = Ui6Scale.mouseX() / scale;
        float my = Ui6Scale.mouseY() / scale;
        if (mx < X || mx > X + W || my < Y || my > Y + H) {
            this.onClose();
            return true;
        }
        if (my >= 181 && my <= 215 && mx >= LEFT && mx <= RIGHT) {
            settings.shape.setModeByIndex(mx < (LEFT + RIGHT) / 2.0F ? 0 : 1);
        } else if (my >= 262 && my <= 286 && mx >= TRACK_X - 10 && mx <= TRACK_X + TRACK_W + 10) {
            this.draggingZoom = true;
            drag(settings, mx);
        } else {
            List<BooleanSetting> switches = List.of(settings.rotate, settings.route, settings.arrows, settings.party,
                    settings.coordinates, settings.north);
            float[] rows = {239, 320, 356, 392, 428, 464};
            for (int i = 0; i < rows.length; i++) {
                if (Math.abs(my - rows[i]) <= 18 && mx >= LEFT && mx <= RIGHT) {
                    BooleanSetting setting = switches.get(i);
                    setting.setCurrentValue(!setting.getCurrentValue());
                }
            }
        }
        return true;
    }

    /** Steps of .25 between the slider's ends. */
    private static void drag(HudSettings settings, float mx) {
        float part = Math.max(0.0F, Math.min(1.0F, (mx - TRACK_X) / TRACK_W));
        float min = settings.zoom.getMin();
        float value = min + part * (settings.zoom.getMax() - min);
        settings.zoom.setCurrentValue(Math.round(value * 4.0F) / 4.0F);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        HudSettings settings = settings();
        if (this.draggingZoom && settings != null) {
            drag(settings, Ui6Scale.mouseX() / scale());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.draggingZoom = false;
        return super.mouseReleased(event);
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

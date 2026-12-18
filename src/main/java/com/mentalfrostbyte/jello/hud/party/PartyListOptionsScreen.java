package com.mentalfrostbyte.jello.hud.party;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.welcome.WelcomeArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * The party list's options card (board "Empty": "Options, Jello 6" and "Jello 5"), the same light glass card as MiniMap 2's:
 * Size, Order, Direction arrows, Distances, Away and offline members, and Party on the compass. Opens by right-click on the
 * list in the HUD editor and from Orbit > Party; closing goes back to where it came from. Coordinates are the board's
 * 1280 x 720 units.
 */
public final class PartyListOptionsScreen extends Ui6Screen {
    private static final float X = 313.0F;
    private static final float Y = 93.0F;
    private static final float W = 303.0F;
    private static final float H = 372.0F;
    private static final float LEFT = X + 18.0F;
    private static final float RIGHT = X + W - 18.0F;
    private static final int SWITCH_OFF = 0xFFC9CCD3;

    private final @Nullable Screen parent;

    private PartyListOptionsScreen(@Nullable Screen parent) {
        super(Component.literal(JelloText.t("hud.party.title", "Party list")));
        this.parent = parent;
    }

    /** Opens the card; closing it returns to {@code parent} (null: the game). */
    public static void open(@Nullable Screen parent) {
        Minecraft.getInstance().gui.setScreen(new PartyListOptionsScreen(parent));
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    @Override
    protected float density() {
        float fit = Math.min(Ui6Scale.framebufferWidth() / Ui6Scale.get() / 1280.0F,
                Ui6Scale.framebufferHeight() / Ui6Scale.get() / 720.0F);
        return Math.min(Math.max(0.2F, fit), (Ui6Scale.logicalHeight() - 8.0F) / (Y + H));
    }

    @Override
    protected void draw(Ui6Context ui) {
        if (Minecraft.getInstance().level == null) {
            WelcomeArt.background(ui);
        }

        if (ui.input.widget("outside", 0.0F, 0.0F, ui.width(), ui.height(), false).clicked()) {
            this.onClose();
            return;
        }

        ui.input.block("card", X, Y, W, H);
        Ui6Palette p = Ui6Palette.light();
        ui.setPalette(new Ui6Palette(p.surface(), p.panel(), p.field(), p.ink(), p.muted(), p.faint(), p.divider(),
                p.hover(), p.selected(), Ui6Tokens.color("color.atlas.switchOff", SWITCH_OFF), p.raised(), p.danger(), false,
                null));
        this.card(ui);
    }

    private void card(Ui6Context ui) {
        Ui6Canvas c = ui.canvas();
        Ui6Font light = Ui6Font.get(Ui6Tokens.type("body").fontKey());
        Ui6Font medium = Ui6Font.get("bodyMedium");
        float caption = Ui6Tokens.type("caption").size();
        float section = caption - 1.0F;
        float body = Ui6Tokens.type("body").size();
        float title = Ui6Tokens.type("title").size() + 2.0F;
        c.glass(X, Y, W, H, Ui6Tokens.radius("card"), Ui6Tokens.glass("panel"));

        // JELLO ORBIT, tracked out
        float x = LEFT;
        for (char letter : "JELLO ORBIT".toCharArray()) {
            x += ui.textMiddle(medium, String.valueOf(letter), x, 120, section, Ui6Theme.inkMuted()) + 0.99F;
        }

        ui.textMiddle(light, JelloText.t("hud.party.title", "Party list"), LEFT, 142, title, Ui6Theme.ink());

        ui.textMiddle(medium, JelloText.t("hud.party.options.size", "Size"), LEFT, 170, caption, Ui6Theme.inkMuted());
        int size = PartyListOptions.compact() ? 0 : 1;
        int chosen = Ui6Controls.segmented(ui, "size", new String[]{JelloText.t("hud.party.options.compact", "Compact"), JelloText.t("hud.party.options.expanded", "Expanded")}, size, LEFT, 183, RIGHT - LEFT, 31);
        if (chosen != size) {
            PartyListOptions.setCompact(chosen == 0);
        }

        ui.textMiddle(medium, JelloText.t("hud.party.options.order", "Order"), LEFT, 232, caption, Ui6Theme.inkMuted());
        int order = PartyListOptions.nearestFirst() ? 0 : 1;
        int picked = Ui6Controls.segmented(ui, "order", new String[]{JelloText.t("hud.party.options.nearestFirst", "Nearest first"), JelloText.t("hud.party.options.partyOrder", "Party order")}, order, LEFT, 245,
                RIGHT - LEFT, 31);
        if (picked != order) {
            PartyListOptions.setNearestFirst(picked == 0);
        }

        row(ui, JelloText.t("hud.party.options.arrows", "Direction arrows"), null, 303, PartyListOptions.arrows(), PartyListOptions::setArrows);
        row(ui, JelloText.t("hud.party.options.distances", "Distances"), null, 339, PartyListOptions.distances(), PartyListOptions::setDistances);
        row(ui, JelloText.t("hud.party.options.awayOffline", "Away and offline members"), null, 375, PartyListOptions.awayAndOffline(),
                PartyListOptions::setAwayAndOffline);
        Ui6Widgets.divider(ui, LEFT, 398, RIGHT - LEFT);
        row(ui, JelloText.t("hud.party.options.compass", "Party on the compass"),
                JelloText.t("hud.party.options.compassNote", "Off while this list is shown, so each friend is shown once"), 412,
                PartyListOptions.compass(), PartyListOptions::setCompass);
    }

    /** A label (and a line under it) with its switch; a click anywhere in the row flips it. */
    private static void row(Ui6Context ui, String label, @Nullable String sub, float middle, boolean value,
                            Consumer<Boolean> set) {
        Ui6Font light = Ui6Font.get(Ui6Tokens.type("body").fontKey());
        float body = Ui6Tokens.type("body").size();
        float h = sub == null ? 36.0F : 60.0F;
        boolean onRow = ui.input.widget("row " + label, LEFT, middle - 18, RIGHT - LEFT, h, false).clicked();
        ui.textMiddle(light, label, LEFT, middle, body, Ui6Theme.ink());
        if (sub != null) {
            List<String> lines = ui.canvas().wrap(light, sub, Ui6Tokens.type("caption").size(),
                    RIGHT - LEFT - Ui6Controls.toggleWidth() - 24.0F, 2);
            for (int i = 0; i < lines.size(); i++) {
                ui.textMiddle(light, lines.get(i), LEFT, middle + 21 + i * 14, Ui6Tokens.type("caption").size(),
                        Ui6Theme.inkMuted());
            }
        }

        float switchMiddle = sub == null ? middle : middle + 14;
        boolean wanted = Ui6Controls.toggle(ui, label, value != onRow, RIGHT - Ui6Controls.toggleWidth(),
                switchMiddle - Ui6Controls.toggleHeight() / 2.0F);
        if (wanted != value) {
            set.accept(wanted);
        }
    }
}

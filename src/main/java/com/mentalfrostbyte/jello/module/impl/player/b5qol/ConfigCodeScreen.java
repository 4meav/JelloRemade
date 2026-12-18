package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Paste code (board 16b): the import preview, or one card saying why the code cannot be used. The preview shows the
 * name (editable, made unique), what the code holds, what it turns on, what is skipped and why, the settings left out,
 * and "Use its keybinds", off by default. Add profile adds it as a new profile and nothing else: it never overwrites a
 * profile and never loads one. Cancel, OK, Esc and a click outside go back to {@code back}.
 *
 * <p>Profiles keep the Jello 5 look in either style (user, 2026-12-18): the sheet is drawn, and its input handled,
 * inside {@link JelloUi#jello5}, still through UI 6.
 */
public final class ConfigCodeScreen extends Ui6Screen {
    private static final float W = 640.0F;
    private static final float ERROR_W = 600.0F;
    private static final int AMBER = 0xFFC77700;
    private static final int AMBER_SOFT = 0xFFFFF1D6;
    private static final int RED = 0xFFE5484D;
    private static final int RED_SOFT = 0xFFFDE8E8;
    private static final int CHIP = 0xFFEEF0F3;
    private static final int TURNS_ON_SHOWN = 6;

    private final ConfigCodes.Read read;
    private final @Nullable Screen back;
    private final Ui6TextModel name = new Ui6TextModel().maxLength(ConfigCode.MAX_NAME)
            .accepts(text -> text.chars().noneMatch(c -> c < 32 || "/\\:*?\"<>|§".indexOf(c) >= 0));
    private boolean useKeybinds;
    private float height = 600.0F;

    private ConfigCodeScreen(ConfigCodes.Read read, @Nullable Screen back) {
        super(Component.literal("Import a profile"));
        this.read = read;
        this.back = back;
        if (read.preview() != null) {
            this.name.setText(read.preview().name());
        }
    }

    static ConfigCodeScreen of(ConfigCodes.Read read, @Nullable Screen back) {
        return new ConfigCodeScreen(read, back);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        JelloUi.jello5(() -> super.extractRenderState(graphics));
    }

    @Override
    protected float density() {
        float fit = Math.min(Ui6Scale.framebufferWidth() / Ui6Scale.get() / 1920.0F,
                Ui6Scale.framebufferHeight() / Ui6Scale.get() / 1080.0F);
        return Math.max(0.2F, Math.min(fit, (Ui6Scale.logicalHeight() - 8.0F) / this.height));
    }

    @Override
    protected void draw(Ui6Context ui) {
        ui.setPalette(Ui6Palette.light());
        ConfigCodeImport.Preview preview = this.read.preview();
        if (this.read.result().error() != null || preview == null || preview.nothingWorks()) {
            this.error(ui, preview);
        } else {
            this.preview(ui, preview);
        }
    }

    // ---------------------------------------------------------------- the preview

    private void preview(Ui6Context ui, ConfigCodeImport.Preview preview) {
        float x = Math.round((ui.width() - W) / 2.0F);
        float y = Math.round((ui.height() - this.height) / 2.0F);
        if (this.outside(ui, x, y, W)) {
            return;
        }
        Ui6Widgets.card(ui.canvas(), x, y, W, this.height);
        float left = x + 30.0F;
        float w = W - 60.0F;

        ui.textMiddle(Ui6Context.light(), JelloText.t("configcode.import.title", "Import a profile"), left, y + 44.0F,
                Ui6Tokens.type("title").size() + 10.0F, Ui6Theme.ink());
        String from = JelloText.t("configcode.import.from", "From a code made in {0} · you're in {1}",
                ConfigCodes.modeName(preview.code().mode()), ConfigCodes.modeName(preview.current()));
        ui.textMiddle(Ui6Context.regular(), from, left, y + 76.0F, this.body(), Ui6Theme.inkMuted());

        float cy = y + 108.0F;
        this.caption(ui, JelloText.t("configcode.import.name", "Name"), left, cy, Ui6Theme.inkMuted());
        Ui6TextField.draw(ui, "name", this.name, left, cy + 12.0F, w, 40.0F, ConfigCode.DEFAULT_NAME, null);
        cy += 60.0F;
        String typed = ConfigCode.cleanName(this.name.text());
        String added = this.addedName();
        // Taken: the name typed, or the code's own name when the field still holds the name made from it.
        String taken = !added.equals(typed) ? typed : preview.renamed() && typed.equals(preview.name()) ? preview.code().name() : null;
        if (taken != null) {
            cy += 4.0F + ui.paragraph(Ui6Context.regular(), JelloText.t("configcode.import.renamed",
                    "You already have a profile called {0}, so this one is added as {1}.", taken, added), left, cy + 4.0F, w, this.body(), AMBER, 2);
        }

        cy += 18.0F;
        this.caption(ui, JelloText.t("configcode.import.inCode", "In this code"), left, cy, Ui6Theme.inkMuted());
        float chipX = left;
        String[] counts = {
                preview.modules() == 1 ? JelloText.t("configcode.import.moduleOne", "1 module")
                        : JelloText.t("configcode.import.modules", "{0} modules", preview.modules()),
                preview.settings() == 1 ? JelloText.t("configcode.import.settingOne", "1 setting")
                        : JelloText.t("configcode.import.settings", "{0} settings", preview.settings()),
                preview.keybinds() == 1 ? JelloText.t("configcode.import.keybindOne", "1 keybind")
                        : JelloText.t("configcode.import.keybinds", "{0} keybinds", preview.keybinds())};
        for (String count : counts) {
            chipX += this.chip(ui, count, chipX, cy + 26.0F, CHIP, Ui6Theme.ink()) + 10.0F;
        }
        cy += 50.0F;

        if (!preview.turnsOn().isEmpty()) {
            cy += 12.0F;
            this.caption(ui, JelloText.t("configcode.import.turnsOn", "Turns on"), left, cy, Ui6Theme.inkMuted());
            cy = this.turnsOn(ui, preview, left, cy + 26.0F, w);
        }

        if (!preview.skipped().isEmpty()) {
            cy += 26.0F;
            this.caption(ui, JelloText.t("configcode.import.skipped", "Skipped ({0})", preview.skipped().size()), left, cy, AMBER);
            cy += 10.0F;
            for (ConfigCodeImport.Skip skip : preview.skipped()) {
                float mid = cy + 18.0F;
                ui.textMiddle(Ui6Context.regular(), skip.module(), left, mid, this.body() + 2.0F, Ui6Theme.ink());
                String why = switch (skip.reason()) {
                    case NOT_IN_MODE -> JelloText.t("configcode.import.notInMode", "Not in {0}", ConfigCodes.modeName(preview.current()));
                    case NOT_IN_VERSION -> JelloText.t("configcode.import.notInVersion", "Not in this version");
                    case LOCKED -> JelloText.t("configcode.import.locked", "Locked on {0}", skip.server());
                };
                ui.textMiddle(Ui6Context.regular(), why, left + w, mid, this.body(), Ui6Theme.inkMuted(), Ui6Canvas.Align.RIGHT);
                ui.canvas().rect(left, cy + 35.5F, w, 1.0F, Ui6Theme.divider());
                cy += 36.0F;
            }
        }

        if (preview.leftOut() > 0) {
            cy += 10.0F;
            cy += ui.paragraph(Ui6Context.regular(), preview.leftOut() == 1
                    ? JelloText.t("configcode.import.leftOutOne", "1 setting this version doesn't know was left out.")
                    : JelloText.t("configcode.import.leftOut", "{0} settings this version doesn't know were left out.", preview.leftOut()),
                    left, cy, w, this.body(), Ui6Theme.inkMuted(), 2);
        }

        if (!preview.binds().isEmpty()) {
            cy += 20.0F;
            float mid = cy + 12.0F;
            boolean onRow = ui.input.widget("keys row", left, mid - 16.0F, w - 40.0F, 32.0F, false).clicked();
            String use = preview.binds().size() == 1 ? JelloText.t("configcode.import.useKeybind", "Use its keybind")
                    : JelloText.t("configcode.import.useKeybinds", "Use its {0} keybinds", preview.binds().size());
            ui.textMiddle(Ui6Context.regular(), use, left, mid, this.body() + 4.0F, Ui6Theme.ink());
            this.useKeybinds = Ui6Controls.checkbox(ui, "keys", this.useKeybinds != onRow, left + w - Ui6Tokens.size("check"),
                    mid - Ui6Tokens.size("check") / 2.0F);
            ui.textMiddle(Ui6Context.regular(), preview.binds().size() == 1
                            ? JelloText.t("configcode.import.replaceKey", "It would replace yours on the same key.")
                            : JelloText.t("configcode.import.replaceKeys", "They would replace yours on the same keys."),
                    left, mid + 26.0F, this.body(), Ui6Theme.inkMuted());
            cy += 50.0F;
        }

        cy += 30.0F;
        ui.canvas().rect(left, cy, w, 1.0F, Ui6Theme.divider());
        cy += 14.0F;
        cy += ui.paragraph(Ui6Context.regular(), JelloText.t("configcode.import.safe",
                "Nothing changes until you add it. It's added as a new profile and doesn't load by itself. Codes never hold accounts, waypoints, coordinates, friends or server addresses."),
                left, cy, w, Ui6Tokens.type("small").size() + 1.0F, Ui6Theme.inkMuted(), 3);

        cy += 18.0F;
        String add = JelloText.t("configcode.import.add", "Add profile");
        String cancel = JelloText.t("configcode.import.cancel", "Cancel");
        float addW = ui.textWidth(Ui6Context.medium(), add, Ui6Tokens.type("control").size()) + 40.0F;
        float cancelW = ui.textWidth(Ui6Context.medium(), cancel, Ui6Tokens.type("control").size()) + 40.0F;
        boolean added2 = Ui6Widgets.button(ui, "add", add, left + w - addW, cy, addW, 38.0F, Ui6Widgets.ButtonKind.PRIMARY);
        boolean cancelled = Ui6Widgets.button(ui, "cancel", cancel, left + w - addW - 10.0F - cancelW, cy, cancelW, 38.0F,
                Ui6Widgets.ButtonKind.SECONDARY);
        this.height = cy + 38.0F + 28.0F - y;

        if (added2 || this.name.submitted()) {
            Profile profile = ConfigCodes.add(preview, this.name.text(), this.useKeybinds);
            this.onClose();
            if (profile != null) {
                ProfileManager.toast(profile, JelloText.t("configcode.added", "Added from a code"));
            }
        } else if (cancelled) {
            this.onClose();
        }
    }

    private String addedName() {
        ConfigCodeImport.Preview preview = this.read.preview();
        String typed = ConfigCode.cleanName(this.name.text());
        ProfileManager profiles = ProfileManager.current();
        return preview == null || profiles == null ? typed : ConfigCodeImport.uniqueName(typed, n -> profiles.getConfigByName(n) != null);
    }

    /** The "Turns on" chips, at most two lines, then "+n more". Returns the y below them. */
    private float turnsOn(Ui6Context ui, ConfigCodeImport.Preview preview, float x, float mid, float w) {
        float cx = x;
        int shown = 0;
        int lines = 1;
        for (String module : preview.turnsOn()) {
            float chipW = this.chipWidth(ui, module);
            if (cx + chipW > x + w) {
                if (lines == 2) {
                    break;
                }
                lines++;
                cx = x;
                mid += 32.0F;
            }
            if (shown == TURNS_ON_SHOWN && preview.turnsOn().size() > TURNS_ON_SHOWN + 1) {
                break;
            }
            cx += this.chip(ui, module, cx, mid, Ui6Theme.accentSoft(), Ui6Theme.accent()) + 8.0F;
            shown++;
        }
        int more = preview.turnsOn().size() - shown;
        if (more > 0) {
            String text = JelloText.t("configcode.import.more", "+{0} more", more);
            if (cx + ui.textWidth(Ui6Context.regular(), text, this.body()) > x + w) {
                cx = x;
                mid += 32.0F;
            }
            ui.textMiddle(Ui6Context.regular(), text, cx + 4.0F, mid, this.body(), Ui6Theme.inkMuted());
        }
        return mid + 16.0F;
    }

    private float chipWidth(Ui6Context ui, String label) {
        return ui.textWidth(Ui6Context.regular(), label, this.body() + 1.0F) + 22.0F;
    }

    private float chip(Ui6Context ui, String label, float x, float mid, int fill, int ink) {
        float chipW = this.chipWidth(ui, label);
        ui.canvas().roundRect(x, mid - 14.0F, chipW, 28.0F, Ui6Tokens.radius("field"), fill);
        ui.textMiddle(Ui6Context.regular(), label, x + 11.0F, mid, this.body() + 1.0F, ink);
        return chipW;
    }

    // ---------------------------------------------------------------- the error cards

    private void error(Ui6Context ui, ConfigCodeImport.@Nullable Preview preview) {
        ConfigCode.Result result = this.read.result();
        String title;
        String body;
        char mark = '!';
        boolean amber = false;
        if (result.error() == null && preview == null) {
            title = JelloText.t("configcode.error.noMode.title", "Pick a mode first");
            body = JelloText.t("configcode.error.noMode", "Codes work in Jello and Jello Legit.");
            mark = '–';
            amber = true;
        } else if (result.error() == null) {
            String mode = ConfigCodes.modeName(preview.current());
            title = JelloText.t("configcode.error.nothing.title", "Nothing in it works in {0}", mode);
            body = preview.onlyModeSkips()
                    ? JelloText.t("configcode.error.nothing", "All {0} of its modules are Jello only. Switch to Jello to import it.", preview.modules())
                    : JelloText.t("configcode.error.nothingHere", "None of its {0} modules can be used here.", preview.modules());
            mark = '–';
            amber = true;
        } else {
            switch (result.error()) {
                case NOT_A_CODE -> {
                    title = JelloText.t("configcode.error.notACode.title", "That's not a Jello code");
                    body = JelloText.t("configcode.error.notACode", "A code starts with JELLO1:. Copy all of it and try again.");
                }
                case DAMAGED -> {
                    title = JelloText.t("configcode.error.damaged.title", "This code is damaged");
                    body = JelloText.t("configcode.error.damaged", "Part of it was changed or cut off, so its check doesn't match. Ask for the code again.");
                }
                case TOO_LONG -> {
                    title = JelloText.t("configcode.error.tooLong.title", "This code is too long");
                    body = JelloText.t("configcode.error.tooLong", "Codes can be up to 64 KB. This one is {0} KB.",
                            (result.detail() + 1023) / 1024);
                }
                case UNPACKS_TOO_BIG -> {
                    title = JelloText.t("configcode.error.tooLong.title", "This code is too long");
                    body = JelloText.t("configcode.error.unpacksTooBig", "It unpacks to more than 512 KB, and no Jello code does.");
                }
                default -> {
                    title = JelloText.t("configcode.error.newer.title", "This code needs a newer Jello");
                    body = JelloText.t("configcode.error.newer", "It's a JELLO{0} code, and this version reads JELLO1. Update Jello, then paste it again.",
                            result.detail());
                    mark = '↑';
                    amber = true;
                }
            }
        }

        float x = Math.round((ui.width() - ERROR_W) / 2.0F);
        float y = Math.round((ui.height() - this.height) / 2.0F);
        if (this.outside(ui, x, y, ERROR_W)) {
            return;
        }
        Ui6Widgets.card(ui.canvas(), x, y, ERROR_W, this.height);
        float icon = 34.0F;
        ui.canvas().roundRect(x + 26.0F, y + 28.0F, icon, icon, Ui6Tokens.radius("field"), amber ? AMBER_SOFT : RED_SOFT);
        ui.textMiddle(Ui6Context.medium(), String.valueOf(mark), x + 26.0F + icon / 2.0F, y + 28.0F + icon / 2.0F, this.body() + 4.0F,
                amber ? AMBER : RED, Ui6Canvas.Align.CENTER);
        float left = x + 80.0F;
        float w = ERROR_W - 80.0F - 30.0F;
        ui.textMiddle(Ui6Context.medium(), title, left, y + 44.0F, this.body() + 8.0F, Ui6Theme.ink());
        float cy = y + 64.0F + ui.paragraph(Ui6Context.regular(), body, left, y + 64.0F, w, this.body() + 1.0F, Ui6Theme.inkMuted(), 4);
        String ok = JelloText.t("configcode.error.ok", "OK");
        float okW = ui.textWidth(Ui6Context.medium(), ok, Ui6Tokens.type("control").size()) + 44.0F;
        float okY = cy + 20.0F;
        boolean pressed = Ui6Widgets.button(ui, "ok", ok, x + ERROR_W - 26.0F - okW, okY, okW, 36.0F, Ui6Widgets.ButtonKind.SECONDARY);
        this.height = okY + 36.0F + 24.0F - y;
        if (pressed) {
            this.onClose();
        }
    }

    // ---------------------------------------------------------------- shared

    /** A click outside the card goes back; returns true when it did. Also blocks input under the card. */
    private boolean outside(Ui6Context ui, float x, float y, float w) {
        if (ui.input.widget("outside", 0.0F, 0.0F, ui.width(), ui.height(), false).clicked() && !ui.menu().isOpen()) {
            this.onClose();
            return true;
        }
        ui.input.block("card", x, y, w, this.height);
        return false;
    }

    private float body() {
        return Ui6Tokens.type("body").size() + 2.0F;
    }

    private void caption(Ui6Context ui, String text, float x, float y, int color) {
        ui.textMiddle(Ui6Context.medium(), text.toUpperCase(Locale.ROOT), x, y, Ui6Tokens.type("caption").size() - 1.0F, color);
    }
}

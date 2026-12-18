package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ProfileAutoSwitch;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6MenuItem;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The Profiles screen's Per server tab (board 08). The Profiles and Keybinds tabs open the screens that already hold
 * those. Coordinates are the board's units, relative to the card.
 *
 * <p>Profiles keep the Jello 5 look in either style (user, 2026-12-18): the screen, Share a profile included, is drawn
 * and its input handled inside {@link JelloUi#jello5}, still through UI 6, as the config code import sheet is.
 */
public final class ServerProfilesScreen extends Ui6Screen {
    private static final float W = 880.0F;
    private static final float MIN_H = 790.0F;
    private static final float ROW = 50.0F;
    private static final int AMBER = 0xFFC77700;
    private static final int AMBER_SOFT = 0xFFFFF1D6;
    private static final int CHIP = 0xFFEEF0F3;
    private static final int GREEN = 0xFF1E9E54;
    private static final int[] TILES = {0xFFF5A623, 0xFF8B5CF6, 0xFF22C55E, 0xFF3B82F6, 0xFFEF4444, 0xFF14B8A6};

    private final ServerProfiles module;
    private final Ui6TextModel address = new Ui6TextModel().maxLength(64);
    private boolean adding;
    private float height = MIN_H;
    /** The profile Share a profile copies; the current one until another is picked. */
    private @Nullable Profile sharing;
    private @Nullable String copied;
    private long copiedAt;

    private ServerProfilesScreen(ServerProfiles module) {
        super(Component.literal("Profiles"));
        this.module = module;
    }

    public static void open(ServerProfiles module) {
        Minecraft.getInstance().gui.setScreen(new ServerProfilesScreen(module));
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
        float x = Math.round((ui.width() - W) / 2.0F);
        float y = Math.round((ui.height() - this.height) / 2.0F);
        if (ui.input.widget("outside", 0.0F, 0.0F, ui.width(), ui.height(), false).clicked() && !ui.menu().isOpen()) {
            this.onClose();
            return;
        }
        ui.input.block("card", x, y, W, this.height);
        ui.setPalette(Ui6Palette.light());
        Ui6Widgets.card(ui.canvas(), x, y, W, this.height);

        float title = Ui6Tokens.type("title").size() + 10.0F;
        ui.textMiddle(Ui6Context.light(), JelloText.t("serverprofiles.title", "Profiles"), x + 30.0F, y + 44.0F, title, Ui6Theme.ink());
        String[] tabs = {JelloText.t("serverprofiles.tab.profiles", "Profiles"), JelloText.t("serverprofiles.tab.perServer", "Per server"),
                JelloText.t("serverprofiles.tab.keybinds", "Keybinds")};
        int tab = Ui6Controls.segmented(ui, "tabs", tabs, 1, x + W - 312.0F, y + 28.0F, 282.0F, 32.0F);
        if (tab == 0) {
            Minecraft.getInstance().gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
            return;
        } else if (tab == 2) {
            Minecraft.getInstance().gui.setScreen(new KeyboardHolder(Component.literal("Keybind Manager")));
            return;
        }

        ProfileManager profiles = ProfileManager.current();
        float cy = y + 82.0F;
        this.caption(ui, JelloText.t("serverprofiles.join", "Load a profile when you join"), x + 30.0F, cy);
        cy += 14.0F;
        if (profiles == null) {
            ui.paragraph(Ui6Context.regular(), JelloText.t("serverprofiles.noProfiles", "Pick a mode first: profiles come with Jello and Jello Legit."),
                    x + 30.0F, cy + 10.0F, W - 60.0F, this.body(), Ui6Theme.inkMuted(), 2);
            cy += 50.0F;
        } else {
            List<PerServer.Row> rows = PerServer.rows(profiles.getAllConfigs());
            for (int i = 0; i < rows.size(); i++) {
                this.row(ui, profiles, rows.get(i), i, x + 30.0F, cy, W - 60.0F);
                cy += ROW;
            }
            cy = this.addButtons(ui, profiles, rows, x + 30.0F, cy + 12.0F);
        }

        cy += 30.0F;
        this.caption(ui, JelloText.t("serverprofiles.off", "Turn modules off when"), x + 30.0F, cy);
        cy += 14.0F;
        cy = this.offRow(ui, OffLists.When.DEATH, JelloText.t("serverprofiles.when.death", "You die"), x + 30.0F, cy, W - 60.0F);
        cy = this.offRow(ui, OffLists.When.WORLD, JelloText.t("serverprofiles.when.world", "The world changes"), x + 30.0F, cy, W - 60.0F);
        cy = this.offRow(ui, OffLists.When.PULL_BACK, JelloText.t("serverprofiles.when.pullBack", "The server pulls you back"), x + 30.0F, cy, W - 60.0F);

        float tellY = cy + 26.0F;
        String tell = JelloText.t("serverprofiles.tellMe", "Tell me when a module goes off");
        boolean onRow = ui.input.widget("tell row", x + 30.0F, tellY - 16.0F, W - 100.0F, 32.0F, false).clicked();
        ui.textMiddle(Ui6Context.regular(), tell, x + 30.0F, tellY, this.body() + 2.0F, Ui6Theme.ink());
        boolean value = this.module.tellMe.getCurrentValue();
        boolean wanted = Ui6Controls.checkbox(ui, "tell", value != onRow, x + W - 50.0F, tellY - 10.0F);
        if (wanted != value) {
            this.module.tellMe.setCurrentValue(wanted);
        }

        float bottom = tellY + 20.0F;
        if (profiles != null && ConfigCodes.mode() != null) {
            bottom = this.share(ui, profiles, x + 30.0F, tellY + 44.0F, W - 60.0F);
        }
        this.height = Math.max(MIN_H, bottom - y + 40.0F);
    }

    // ------------------------------------------------------------------------------------------------ share (config codes)

    /** "Share a profile" (board 16): a profile, Include keybinds, Copy code and Paste code. Returns the y below it. */
    private float share(Ui6Context ui, ProfileManager profiles, float x, float top, float w) {
        Ui6Canvas c = ui.canvas();
        String caption = JelloText.t("serverprofiles.share", "Share a profile");
        this.caption(ui, caption, x, top);
        float captionW = ui.textWidth(Ui6Context.medium(), caption.toUpperCase(Locale.ROOT), Ui6Tokens.type("caption").size() - 1.0F);
        Ui6Widgets.badge(ui, JelloText.t("serverprofiles.new", "New"), x + captionW + 10.0F, top, Ui6Theme.accent());

        Profile sharing = this.sharing != null && profiles.getAllConfigs().contains(this.sharing) ? this.sharing : profiles.getCurrentConfig();
        float mid = top + 36.0F;
        ui.textMiddle(Ui6Context.regular(), JelloText.t("serverprofiles.share.profile", "Profile"), x, mid, this.body() + 4.0F, Ui6Theme.ink());
        float pw = 200.0F;
        float px = x + w - pw;
        Ui6Input.State picker = ui.input.widget("share picker", px, mid - 14.0F, pw, 28.0F, true);
        c.roundRect(px, mid - 14.0F, pw, 28.0F, Ui6Tokens.radius("control"), picker.hovered() ? Ui6Theme.accentSoft() : CHIP);
        String chosen = sharing != null ? sharing.profileName : "";
        ui.textMiddle(Ui6Context.medium(), c.fit(Ui6Context.medium(), chosen, this.body(), pw - 34.0F), px + 10.0F, mid, this.body(), Ui6Theme.ink());
        ui.textMiddle(Ui6Context.regular(), "›", px + pw - 12.0F, mid, this.body(), Ui6Theme.inkMuted(), Ui6Canvas.Align.RIGHT);
        if (picker.clicked()) {
            List<Ui6MenuItem> items = new ArrayList<>();
            for (Profile profile : profiles.getAllConfigs()) {
                items.add(Ui6MenuItem.of(profile.profileName, () -> this.sharing = profile).asChecked(profile == sharing));
            }
            ui.menu().open(px, mid + 18.0F, pw, items);
        }
        c.rect(x, mid + 24.5F, w, 1.0F, Ui6Theme.divider());

        mid += 50.0F;
        boolean onRow = ui.input.widget("share keys row", x, mid - 16.0F, w - 40.0F, 32.0F, false).clicked();
        ui.textMiddle(Ui6Context.regular(), JelloText.t("serverprofiles.share.keybinds", "Include keybinds"), x, mid, this.body() + 4.0F, Ui6Theme.ink());
        boolean keys = ConfigCodes.includeKeybinds();
        boolean wantedKeys = Ui6Controls.checkbox(ui, "share keys", keys != onRow, x + w - 20.0F, mid - 10.0F);
        if (wantedKeys != keys) {
            ConfigCodes.setIncludeKeybinds(wantedKeys);
        }
        c.rect(x, mid + 24.5F, w, 1.0F, Ui6Theme.divider());

        float by = mid + 44.0F;
        String copy = JelloText.t("serverprofiles.share.copy", "Copy code");
        String paste = JelloText.t("serverprofiles.share.paste", "Paste code");
        float copyW = ui.textWidth(Ui6Context.medium(), copy, Ui6Tokens.type("control").size()) + 36.0F;
        float pasteW = ui.textWidth(Ui6Context.medium(), paste, Ui6Tokens.type("control").size()) + 36.0F;
        if (Ui6Widgets.button(ui, "share copy", copy, x, by, copyW, 36.0F, Ui6Widgets.ButtonKind.PRIMARY) && sharing != null) {
            int length = ConfigCodes.copy(sharing, wantedKeys);
            this.copied = length < 0 ? null : JelloText.t("serverprofiles.share.copied", "Copied the code for {0} · {1} characters",
                    sharing.profileName, length);
            this.copiedAt = System.currentTimeMillis();
        }
        if (Ui6Widgets.button(ui, "share paste", paste, x + copyW + 10.0F, by, pasteW, 36.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            ConfigCodes.paste(this);
        }

        float ny = by + 50.0F;
        ny += ui.paragraph(Ui6Context.regular(), JelloText.t("serverprofiles.share.note",
                "A code holds modules, their settings and, if you tick it, keybinds. Never accounts, waypoints, coordinates, friends or server addresses."),
                x, ny, w, this.body(), Ui6Theme.inkMuted(), 3);
        if (this.copied != null && System.currentTimeMillis() - this.copiedAt < 6000L) {
            ui.textMiddle(Ui6Context.regular(), "✓ " + this.copied, x, ny + 16.0F, this.body(), GREEN);
        }
        return ny + 32.0F;
    }

    private float body() {
        return Ui6Tokens.type("body").size() + 2.0F;
    }

    private void caption(Ui6Context ui, String text, float x, float y) {
        ui.textMiddle(Ui6Context.medium(), text.toUpperCase(Locale.ROOT), x, y, Ui6Tokens.type("caption").size() - 1.0F,
                Ui6Theme.inkMuted());
    }

    // ------------------------------------------------------------------------------------------------ servers

    private void row(Ui6Context ui, ProfileManager profiles, PerServer.Row row, int index, float x, float top, float w) {
        Ui6Canvas c = ui.canvas();
        float mid = top + ROW / 2.0F;
        boolean any = row.rule().equals(PerServer.ANY);
        boolean single = row.rule().equals(ProfileRules.SINGLEPLAYER);

        // the tile: the host's letter, singleplayer's mark, or the dots of any other server
        float tile = 32.0F;
        int tileColor = single ? 0xFF5F6670 : any ? 0xFFDCDFE4 : TILES[Math.floorMod(row.rule().hashCode(), TILES.length)];
        c.roundRect(x, mid - tile / 2.0F, tile, tile, 6.0F, tileColor);
        if (single) {
            c.roundRect(x + tile / 2.0F - 4.0F, mid - 4.0F, 8.0F, 8.0F, 1.5F, 0xFFFFFFFF);
        } else {
            ui.textMiddle(Ui6Context.medium(), any ? "…" : PerServer.letter(row.rule()), x + tile / 2.0F, mid,
                    this.body(), any ? Ui6Theme.inkMuted() : 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        }

        String name = single ? JelloText.t("serverprofiles.singleplayer", "Singleplayer worlds")
                : any ? JelloText.t("serverprofiles.any", "Any other server") : row.rule();
        ServerRules.Server rules = row.isServer() ? ServerRules.book().server(ServerRules.host(row.rule())) : null;
        boolean legit = Client.getInstance().clientMode == ClientMode.LEGIT;
        float nameSize = this.body() + 4.0F;
        if (rules != null) {
            ui.textMiddle(Ui6Context.regular(), name, x + 50.0F, mid - 9.0F, nameSize, Ui6Theme.ink());
            String sub = legit ? JelloText.t("serverprofiles.rulesLegit", "Jello Legit · server rules on file")
                    : JelloText.t("serverprofiles.rules", "Server rules on file");
            ui.textMiddle(Ui6Context.regular(), sub, x + 50.0F, mid + 11.0F, this.body(), Ui6Theme.inkMuted());
        } else {
            ui.textMiddle(Ui6Context.regular(), name, x + 50.0F, mid, nameSize, any ? Ui6Theme.inkMuted() : Ui6Theme.ink());
        }

        // the profile picker
        float px = x + 436.0F;
        float pw = 200.0F;
        Ui6Input.State picker = ui.input.widget("picker " + row.rule(), px, mid - 14.0F, pw, 28.0F, true);
        c.roundRect(px, mid - 14.0F, pw, 28.0F, Ui6Tokens.radius("control"), picker.hovered() ? Ui6Theme.accentSoft() : CHIP);
        String chosen = row.profile() != null ? row.profile().profileName : JelloText.t("serverprofiles.keep", "Keep current");
        ui.textMiddle(Ui6Context.medium(), ui.canvas().fit(Ui6Context.medium(), chosen, this.body(), pw - 34.0F), px + 10.0F, mid,
                this.body(), Ui6Theme.ink());
        ui.textMiddle(Ui6Context.regular(), "›", px + pw - 12.0F, mid, this.body(), Ui6Theme.inkMuted(), Ui6Canvas.Align.RIGHT);
        if (picker.clicked()) {
            ui.menu().open(px, mid + 18.0F, pw, this.pickerItems(profiles, row));
        }

        if (rules != null && legit) {
            int locked = lockedOn(rules);
            if (locked > 0) {
                String pill = JelloText.t("serverprofiles.locked", "{0} locked here", locked);
                float size = Ui6Tokens.type("small").size();
                float pillW = ui.textWidth(Ui6Context.regular(), pill, size) + 14.0F;
                c.roundRect(x + w - pillW, mid - 10.0F, pillW, 20.0F, 4.0F, AMBER_SOFT);
                ui.textMiddle(Ui6Context.regular(), pill, x + w - pillW / 2.0F, mid, size, AMBER, Ui6Canvas.Align.CENTER);
            }
        }
        c.rect(x, top + ROW - 0.5F, w, 1.0F, Ui6Theme.divider());
    }

    private List<Ui6MenuItem> pickerItems(ProfileManager profiles, PerServer.Row row) {
        List<Ui6MenuItem> items = new ArrayList<>();
        if (!row.isServer()) {
            items.add(Ui6MenuItem.of(JelloText.t("serverprofiles.keep", "Keep current"), () -> this.assign(profiles, row.rule(), null))
                    .asChecked(row.profile() == null));
        }
        for (Profile profile : profiles.getAllConfigs()) {
            items.add(Ui6MenuItem.of(profile.profileName, () -> this.assign(profiles, row.rule(), profile)).asChecked(profile == row.profile()));
        }
        if (row.isServer()) {
            items.add(Ui6MenuItem.of(JelloText.t("serverprofiles.remove", "Remove this server"), () -> this.assign(profiles, row.rule(), null))
                    .asDanger());
        }
        return items;
    }

    private void assign(ProfileManager profiles, String rule, @Nullable Profile to) {
        for (Profile changed : PerServer.assign(profiles.getAllConfigs(), rule, to)) {
            profiles.saveConfigFile(changed);
        }
    }

    /** How many of this mode's modules the server's rules lock. */
    private static int lockedOn(ServerRules.Server server) {
        if (Client.getInstance().moduleManager == null) {
            return 0;
        }
        ServerRules.Book book = ServerRules.book();
        LocalDate today = LocalDate.now();
        int locked = 0;
        for (Module module : Client.getInstance().moduleManager.getModules()) {
            ServerRules.Verdict verdict = book.verdict(server, module.getClass().getSimpleName(), today);
            if (verdict != null && verdict.locks()) {
                locked++;
            }
        }
        return locked;
    }

    private float addButtons(Ui6Context ui, ProfileManager profiles, List<PerServer.Row> rows, float x, float top) {
        if (this.adding) {
            Ui6TextField.draw(ui, "address", this.address, x, top, 330.0F, 36.0F,
                    JelloText.t("serverprofiles.address", "play.example.net"), null);
            ui.input.focus("address");
            if (this.address.submitted()) {
                String rule = ProfileRules.normalizeRule(this.address.text());
                Profile current = profiles.getCurrentConfig();
                if (rule != null && !rule.equals(PerServer.ANY) && current != null) {
                    this.assign(profiles, rule, PerServer.holder(profiles.getAllConfigs(), rule) != null
                            ? PerServer.holder(profiles.getAllConfigs(), rule) : current);
                }
                this.adding = false;
            } else if (ui.input.escaped("address")) {
                this.adding = false;
            }
            return top + 36.0F;
        }

        String add = JelloText.t("serverprofiles.add", "+ Add server");
        float addW = ui.textWidth(Ui6Context.medium(), add, Ui6Tokens.type("control").size()) + 36.0F;
        if (Ui6Widgets.button(ui, "add", add, x, top, addW, 36.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            this.adding = true;
            this.address.setText("");
        }

        String here = ProfileAutoSwitch.target(Minecraft.getInstance());
        String hereRule = here == null || here.equals(ProfileRules.SINGLEPLAYER) ? null : ProfileRules.normalizeRule(here);
        boolean listed = hereRule != null && rows.stream().anyMatch(r -> r.rule().equals(hereRule));
        boolean canUse = hereRule != null && !listed && profiles.getCurrentConfig() != null;
        String use = JelloText.t("serverprofiles.useHere", "Use the server I'm on");
        float useW = ui.textWidth(Ui6Context.medium(), use, Ui6Tokens.type("control").size()) + 36.0F;
        ui.canvas().push();
        if (!canUse) {
            ui.canvas().opacity(0.45F);
        }
        boolean pressed = Ui6Widgets.button(ui, "use here", use, x + addW + 10.0F, top, useW, 36.0F, Ui6Widgets.ButtonKind.SECONDARY);
        ui.canvas().pop();
        if (pressed && canUse) {
            this.assign(profiles, hereRule, profiles.getCurrentConfig());
        }
        return top + 36.0F;
    }

    // ------------------------------------------------------------------------------------------------ turn off when

    private float offRow(Ui6Context ui, OffLists.When when, String label, float x, float top, float w) {
        Ui6Canvas c = ui.canvas();
        float mid = top + 24.0F;
        ui.textMiddle(Ui6Context.regular(), label, x, mid, this.body() + 4.0F, Ui6Theme.ink());
        OffLists lists = this.module.lists();
        float cx = x + 264.0F;
        float size = this.body();
        for (String name : lists.get(when)) {
            float chipW = ui.textWidth(Ui6Context.regular(), name, size) + 20.0F;
            Ui6Input.State chip = ui.input.widget("chip " + when + " " + name, cx, mid - 13.0F, chipW, 26.0F, true);
            c.roundRect(cx, mid - 13.0F, chipW, 26.0F, Ui6Tokens.radius("field"), chip.hovered() ? 0x1FE5484D : CHIP);
            ui.textMiddle(Ui6Context.regular(), name, cx + 10.0F, mid, size, chip.hovered() ? 0xFFE5484D : Ui6Theme.ink());
            ui.tooltip("chip tip " + when + " " + name, chip.hovered(), JelloText.t("serverprofiles.chip", "Click to take it off the list"));
            if (chip.clicked()) {
                lists.remove(when, name);
                lists.save();
            }
            cx += chipW + 8.0F;
        }
        String add = JelloText.t("serverprofiles.addModule", "+ Add");
        float addW = ui.textWidth(Ui6Context.regular(), add, size) + 12.0F;
        Ui6Input.State plus = ui.input.widget("add " + when, cx, mid - 13.0F, addW, 26.0F, true);
        ui.textMiddle(Ui6Context.regular(), add, cx + 6.0F, mid, size, plus.hovered() ? Ui6Theme.accentHover() : Ui6Theme.accent());
        if (plus.clicked()) {
            ui.menu().open(cx, mid + 16.0F, 200.0F, this.addItems(when));
        }
        c.rect(x, top + 48.0F - 0.5F, w, 1.0F, Ui6Theme.divider());
        return top + 48.0F;
    }

    /** The modules you have on (the ones a list could turn off), by name; HUD and GUI modules are left out. */
    private List<Ui6MenuItem> addItems(OffLists.When when) {
        List<Ui6MenuItem> items = new ArrayList<>();
        OffLists lists = this.module.lists();
        List<String> listed = lists.get(when);
        List<Module> on = new ArrayList<>();
        if (Client.getInstance().moduleManager != null) {
            for (Module module : Client.getInstance().moduleManager.getModules()) {
                if (module.isEnabled() && module != this.module && module.getCategory() != ModuleCategory.GUI
                        && !listed.contains(module.getName())) {
                    on.add(module);
                }
            }
        }
        on.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
        for (Module module : on.subList(0, Math.min(on.size(), 14))) {
            items.add(Ui6MenuItem.of(module.getName(), () -> {
                lists.add(when, module.getName());
                lists.save();
                // a list does nothing while Server Profiles is off: filling one is asking for it
                if (!this.module.isEnabled()) {
                    this.module.setState(true);
                }
            }));
        }
        if (items.isEmpty()) {
            items.add(Ui6MenuItem.of(JelloText.t("serverprofiles.noneOn", "Turn a module on to add it here"), () -> {
            }));
        }
        return items;
    }
}

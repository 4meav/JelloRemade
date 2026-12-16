package com.mentalfrostbyte.jello.ui6.dev;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Avatar;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Dialog;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6List;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Menu;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6MenuItem;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Timeline;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Dev-only gallery of the whole widget kit, drawn in the units of a 1280 x 720 design board. Every widget here is live.
 * {@code Shift+F10} opens it in a development launch; {@link #show} presets an overlay for screenshots.
 */
public final class Ui6GalleryScreen extends Ui6Screen {
    private static final String IMAGE = "assets/sigma/gui/background/background.png";
    private static final String[] NAMES = {"AltBuilder", "Mossy", "NightOwl", "Dune_Walker", "CatKnight", "Mira_Fox",
            "KaitoDev", "Pixelpine", "Juno_Ray", "Bramble", "TessaWave", "Cobalt9"};
    private static final String[] PLACES = {"Overworld", "Nether", "In the launcher", "Main menu"};

    private boolean shadows = true;
    private boolean water;
    private boolean grid = true;
    private boolean labels;
    private int radio;
    private float zoom = 0.45F;
    private float height = 64.0F;
    private int shape = 1;
    private int view;
    private int tab;
    private int chip;
    private int quality;
    private int selected = 1;
    private double time = 11.6;
    private boolean dialog;
    private boolean sheet;
    private boolean dark;
    private final Ui6TextModel search = new Ui6TextModel().keyHint("/");
    private final Ui6TextModel name = new Ui6TextModel("Cherry Plateau");
    private final Ui6TextModel number = new Ui6TextModel("63").maxLength(5).accepts(s -> s.matches("-?\\d*"));
    private final Ui6TextModel fileName = new Ui6TextModel("cherry-plateau-flyover-4k60");
    private boolean music = true;
    private Ui6Toast toast;

    public Ui6GalleryScreen() {
        super(Component.literal("Jello UI 6 widgets"));
    }

    @Override
    protected float density() {
        return 1.5F;
    }

    /** Opens one overlay: {@code dialog}, {@code sheet}, {@code menu}, {@code toast} or {@code dark}. */
    public void show(String what) {
        this.dialog = what.equals("dialog");
        this.sheet = what.equals("sheet");
        this.dark = what.equals("dark");
        if (what.equals("menu")) {
            this.ui.menu().open(560.0F, 300.0F, this.contextItems());
        }

        if (what.equals("toast")) {
            this.showToasts();
        }
    }

    private List<Ui6MenuItem> contextItems() {
        return List.of(
                Ui6MenuItem.of(Ui6Icon.PIN, "Ping here", () -> {
                }).withHint("P"),
                Ui6MenuItem.of(Ui6Icon.PLAY, "Go here", () -> {
                }),
                Ui6MenuItem.of(Ui6Icon.PLUS, "Add waypoint", () -> {
                }),
                Ui6MenuItem.of(Ui6Icon.COPY, "Copy coordinates", () -> {
                }),
                Ui6MenuItem.of(Ui6Icon.TRASH, "Remove", () -> {
                }).asDanger());
    }

    private void showToasts() {
        this.toast = new Ui6Toast("Juno_Ray is online").kicker("FRIEND ONLINE").body("Playing Skyfall Creative")
                .art((ui, r) -> Ui6Avatar.head(ui, skin("Juno_Ray"), r.x(), r.y(), r.w()))
                .action("Join", true, () -> {
                }).action("Dismiss", false, () -> {
                }).seconds(60.0F);
        Ui6Toasts.show(new Ui6Toast("Saved last 60 s").body("Survival world, 108 MB").icon(Ui6Icon.CAMERA)
                .hint("Press J to open in Studio").seconds(60.0F).atBottom());
        Ui6Toasts.show(this.toast);
    }

    private static Identifier skin(String player) {
        UUID id = UUID.nameUUIDFromBytes(player.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return DefaultPlayerSkin.get(id).body().texturePath();
    }

    @Override
    protected void draw(Ui6Context ui) {
        Ui6Canvas c = ui.canvas();
        ui.setPalette(this.dark ? Ui6Palette.dark() : Ui6Palette.light());
        Ui6Texture picture = Ui6Texture.resource(IMAGE);
        if (Minecraft.getInstance().level == null && picture != null) {
            c.image(picture, 0.0F, 0.0F, ui.width(), ui.height(), 0.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
        } else {
            ui.dimWorld(0.35F);
        }

        ui.text(Ui6Context.bold(), "Jello UI 6 widgets", 24.0F, 16.0F, 24.0F, 0xFFFFFFFF);
        ui.text(Ui6Context.regular(), "Every control is live. Esc closes.", 268.0F, 25.0F, 12.0F, 0xB3FFFFFF);
        boolean toDark = Ui6Controls.toggle(ui, "dark", this.dark, ui.width() - 58.0F, 22.0F);
        ui.textMiddle(Ui6Context.medium(), "Dark", ui.width() - 66.0F, 32.0F, 12.0F, 0xFFFFFFFF, Ui6Canvas.Align.RIGHT);
        this.dark = toDark;

        this.controls(ui, 24.0F, 56.0F);
        this.lists(ui, 444.0F, 56.0F);
        this.time(ui, 864.0F, 56.0F);

        Ui6Dialog.show(ui, "dialog", this.dialog, 420.0F, 300.0F, r -> this.dialog(ui, r), () -> this.dialog = false);
        Ui6Dialog.sheet(ui, "sheet", this.sheet, 320.0F, r -> this.sheet(ui, r), () -> this.sheet = false);
    }

    private void card(Ui6Context ui, float x, float y, String title) {
        Ui6Widgets.surface(ui, x, y, 392.0F, 648.0F, 16.0F);
        ui.text(Ui6Context.light(), title, x + 20.0F, y + 14.0F, 20.0F, ui.palette().ink());
    }

    private void section(Ui6Context ui, String label, float x, float y) {
        ui.text(Ui6Context.medium(), label.toUpperCase(Locale.ROOT), x, y, 10.0F, ui.palette().faint());
    }

    private void controls(Ui6Context ui, float x, float y) {
        this.card(ui, x, y, "Controls");
        Ui6Palette p = ui.palette();
        float left = x + 20.0F;
        float at = y + 50.0F;

        this.section(ui, "Buttons", left, at);
        Ui6Widgets.button(ui, "b1", Ui6Icon.PLAY, "Go here", left, at + 16.0F, 96.0F, 32.0F, Ui6Widgets.ButtonKind.PRIMARY);
        Ui6Widgets.button(ui, "b2", "Not now", left + 104.0F, at + 16.0F, 84.0F, 32.0F, Ui6Widgets.ButtonKind.SECONDARY);
        Ui6Widgets.button(ui, "b3", "Invite", left + 196.0F, at + 16.0F, 72.0F, 32.0F, Ui6Widgets.ButtonKind.TONAL);
        Ui6Widgets.button(ui, "b4", "Stop", left + 276.0F, at + 16.0F, 72.0F, 32.0F, Ui6Widgets.ButtonKind.DANGER);
        Ui6Icon[] icons = {Ui6Icon.PLUS, Ui6Icon.GEAR, Ui6Icon.MORE, Ui6Icon.TRASH};
        for (int i = 0; i < icons.length; i++) {
            Ui6Widgets.iconButton(ui, "ib" + i, icons[i], left + 40.0F * i, at + 56.0F, 32.0F,
                    i == 0 ? Ui6Widgets.ButtonKind.PRIMARY : Ui6Widgets.ButtonKind.TONAL);
            ui.tooltip("tip" + i, ui.input.hot() != null && ui.input.hot().equals("ib" + i), icons[i].name().toLowerCase(Locale.ROOT));
        }

        float badge = left + 176.0F;
        badge += Ui6Widgets.badge(ui, "New", badge, at + 72.0F, Ui6Theme.accent()) + 8.0F;
        badge += Ui6Widgets.badge(ui, "Nether", badge, at + 72.0F, 0xFF8B5CF6) + 8.0F;
        badge += Ui6Widgets.keycap(ui, "Esc", badge, at + 72.0F) + 6.0F;
        Ui6Widgets.keycap(ui, "F8", badge, at + 72.0F);

        at += 104.0F;
        this.section(ui, "Switches", left, at);
        this.shadows = Ui6Controls.toggle(ui, "t1", this.shadows, left, at + 18.0F);
        this.water = Ui6Controls.toggle(ui, "t2", this.water, left + 46.0F, at + 18.0F);
        this.grid = Ui6Controls.checkbox(ui, "c1", this.grid, left + 108.0F, at + 19.0F);
        this.labels = Ui6Controls.checkbox(ui, "c2", this.labels, left + 134.0F, at + 19.0F);
        for (int i = 0; i < 3; i++) {
            if (Ui6Controls.radio(ui, "r" + i, this.radio == i, left + 184.0F + 28.0F * i, at + 19.0F)) {
                this.radio = i;
            }
        }

        at += 52.0F;
        this.section(ui, "Sliders", left, at);
        this.zoom = Ui6Controls.slider(ui, "zoom", this.zoom, 0.0F, 1.0F, left, at + 16.0F, 300.0F);
        ui.textMiddle(Ui6Context.medium(), String.format(Locale.ROOT, "%.1fx", 0.5F + this.zoom * 3.5F), x + 372.0F,
                at + 26.0F, 12.0F, p.ink(), Ui6Canvas.Align.RIGHT);

        at += 52.0F;
        this.section(ui, "Segmented and tabs", left, at);
        this.shape = Ui6Controls.segmented(ui, "shape", new String[]{"Square", "Round"}, this.shape, left, at + 16.0F, 172.0F, 30.0F);
        this.view = Ui6Controls.segmented(ui, "view", new String[]{"2D", "3D"}, this.view, left + 190.0F, at + 16.0F, 130.0F, 30.0F);
        this.tab = Ui6Controls.tabs(ui, "tabs", new String[]{"All", "Replays", "Clips", "Projects"}, this.tab, left, at + 56.0F, 30.0F);
        Ui6Widgets.divider(ui, left, at + 86.0F, 352.0F);

        at += 98.0F;
        this.section(ui, "Chips", left, at);
        String[] chips = {"Overworld", "Nether", "End"};
        String[] counts = {"8", "2", "1"};
        float cx = left;
        for (int i = 0; i < chips.length; i++) {
            if (Ui6Controls.chip(ui, "chip" + i, chips[i], counts[i], this.chip == i, cx, at + 16.0F)) {
                this.chip = i;
            }

            cx += Ui6Controls.chipWidth(ui, chips[i], counts[i]) + 8.0F;
        }

        at += 52.0F;
        this.section(ui, "Progress", left, at);
        Ui6Controls.progress(ui, left, at + 26.0F, 220.0F, 6.0F, 0.62F);
        Ui6Controls.progressRing(ui, left + 264.0F, at + 29.0F, 16.0F, 4.0F, 0.62F);
        Ui6Controls.spinner(ui, left + 318.0F, at + 29.0F, 12.0F, 3.0F);

        at += 58.0F;
        this.section(ui, "Gradients, arcs, lines", left, at);
        c(ui).gradientH(left, at + 18.0F, 96.0F, 44.0F, 10.0F, Ui6Theme.accent(), 0xFF8B5CF6);
        c(ui).gradientV(left + 104.0F, at + 18.0F, 60.0F, 44.0F, 10.0F, 0xFFF59E0B, 0xFFEF4444);
        c(ui).arc(left + 200.0F, at + 40.0F, 22.0F, 5.0F, 300.0F, 250.0F, Ui6Theme.accent());
        c(ui).triangle(left + 238.0F, at + 56.0F, left + 254.0F, at + 24.0F, left + 270.0F, at + 56.0F, 2.0F, 0xFF10B981);
        c(ui).polyline(new float[]{left + 284.0F, at + 56.0F, left + 306.0F, at + 24.0F, left + 326.0F, at + 48.0F,
                left + 350.0F, at + 20.0F}, 3.0F, 8.0F, 6.0F, p.ink());

        at += 72.0F;
        this.section(ui, "Sectors", left, at);
        this.sectors(ui, left, at + 58.0F);
    }

    /** A wheel of flat slices, rounded ones, a pie, more than half a turn, and a whole ring. */
    private void sectors(Ui6Context ui, float left, float cy) {
        int slice = Ui6Color.withAlpha(ui.palette().ink(), 0.22F);
        for (int i = 0; i < 8; i++) {
            c(ui).sector(left + 44.0F, cy, 18.0F, 44.0F, i * 45.0F - 22.0F, 44.0F, i == 1 ? Ui6Theme.accent() : slice);
        }

        for (int i = 0; i < 4; i++) {
            c(ui).sector(left + 140.0F, cy, 20.0F, 44.0F, i * 90.0F + 3.0F, 84.0F, 7.0F, i == 0 ? Ui6Theme.accent() : slice);
        }

        c(ui).sector(left + 196.0F, cy + 16.0F, 0.0F, 44.0F, 10.0F, 62.0F, 6.0F, 0xFF10B981);
        c(ui).sector(left + 276.0F, cy, 16.0F, 30.0F, 225.0F, 270.0F, 5.0F, 0xFFF59E0B);
        c(ui).sector(left + 336.0F, cy, 16.0F, 26.0F, 0.0F, 360.0F, 0xFF8B5CF6);
    }

    private static Ui6Canvas c(Ui6Context ui) {
        return ui.canvas();
    }

    private void lists(Ui6Context ui, float x, float y) {
        this.card(ui, x, y, "Text and lists");
        Ui6Palette p = ui.palette();
        float left = x + 20.0F;
        float at = y + 50.0F;
        Ui6TextField.draw(ui, "search", this.search, left, at, 352.0F, 32.0F, "Search players", Ui6Icon.SEARCH);
        Ui6TextField.draw(ui, "name", this.name, left, at + 40.0F, 222.0F, 32.0F, "Waypoint name", null);
        Ui6TextField.draw(ui, "number", this.number, left + 230.0F, at + 40.0F, 122.0F, 32.0F, "Y", null);

        at += 84.0F;
        this.quality = Ui6Menu.dropdown(ui, "quality", new String[]{"Newest first", "Oldest first", "Largest first"},
                this.quality, left, at, 148.0F, 30.0F);
        if (Ui6Widgets.button(ui, "context", "Context menu", left + 160.0F, at, 112.0F, 30.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            ui.menu().open(left + 160.0F, at + 34.0F, this.contextItems());
        }

        String needle = this.search.text().toLowerCase(Locale.ROOT);
        List<String> players = java.util.Arrays.stream(NAMES).filter(n -> n.toLowerCase(Locale.ROOT).contains(needle)).toList();
        at += 42.0F;
        int clicked = Ui6List.draw(ui, "players", left - 8.0F, at, 368.0F, 374.0F, players.size(), 46.0F, this.selected,
                (i, row, state, on) -> {
                    String player = players.get(i);
                    int number = java.util.Arrays.asList(NAMES).indexOf(player);
                    if (number % 3 == 2) {
                        Ui6Avatar.initials(ui, player, row.x() + 8.0F, row.y() + 7.0F, 32.0F);
                    } else {
                        Ui6Avatar.head(ui, skin(player), row.x() + 8.0F, row.y() + 7.0F, 32.0F);
                    }

                    Ui6Avatar.status(ui, row.x() + 8.0F, row.y() + 7.0F, 32.0F, number < 5 ? 0xFF34C759 : 0xFF9AA1AC);
                    ui.text(Ui6Context.medium(), player, row.x() + 50.0F, row.y() + 7.0F, 13.0F, p.ink());
                    ui.text(Ui6Context.regular(), PLACES[number % PLACES.length], row.x() + 50.0F, row.y() + 25.0F, 11.0F, p.muted());
                    if (number < 3) {
                        Ui6Widgets.button(ui, "join" + player, "Join", row.right() - 66.0F, row.y() + 10.0F, 54.0F, 26.0F,
                                Ui6Widgets.ButtonKind.PRIMARY);
                    }

                    if (state.rightClicked()) {
                        ui.menu().open(ui.input.pointerX(), ui.input.pointerY(), this.contextItems());
                    }
                });
        if (clicked >= 0) {
            this.selected = clicked;
        }

        at += 386.0F;
        for (int i = 0; i < 4; i++) {
            float ax = Ui6Avatar.stackX(left, 30.0F, i);
            Ui6Avatar.border(ui, ax, at, 30.0F);
            Ui6Avatar.head(ui, skin(NAMES[i]), ax, at, 30.0F);
        }

        ui.textMiddle(Ui6Context.regular(), "AltBuilder, Mossy and 3 more", left + 106.0F, at + 15.0F, 12.0F, p.muted());
    }

    private void time(Ui6Context ui, float x, float y) {
        this.card(ui, x, y, "Time, overlays, icons");
        Ui6Palette p = ui.palette();
        float left = x + 20.0F;
        float at = y + 50.0F;

        this.section(ui, "Timeline", left, at);
        Ui6Timeline.ruler(ui, left + 7.0F, at + 14.0F, 338.0F, 0.0, 34.0,
                t -> String.format(Locale.ROOT, "0:%02d", Math.round(t)));
        this.time = Ui6Timeline.scrubber(ui, "time", this.time, 34.0, left, at + 36.0F, 352.0F, 2.0, 6.5, 9.0, 12.2, 18.9, 24.9);
        float head = left + 7.0F + 338.0F * (float) (this.time / 34.0);
        Ui6Timeline.playhead(ui.canvas(), head, at + 70.0F, at + 112.0F, 0xFFEF4444);
        ui.canvas().roundRect(left, at + 72.0F, 352.0F, 16.0F, 5.0F, Ui6Color.withAlpha(Ui6Theme.accent(), 0.2F));
        ui.canvas().roundRect(left, at + 92.0F, 352.0F, 16.0F, 5.0F, Ui6Color.withAlpha(0xFF10B981, 0.2F));
        ui.textMiddle(Ui6Context.regular(), String.format(Locale.ROOT, "0:%04.1f of 0:34.0", this.time), left, at + 124.0F,
                11.0F, p.muted());

        at += 140.0F;
        this.section(ui, "Overlays", left, at);
        if (Ui6Widgets.button(ui, "openDialog", "Open dialog", left, at + 16.0F, 110.0F, 30.0F, Ui6Widgets.ButtonKind.PRIMARY)) {
            this.dialog = true;
        }

        if (Ui6Widgets.button(ui, "openSheet", "Open sheet", left + 120.0F, at + 16.0F, 104.0F, 30.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
            this.sheet = true;
        }

        if (Ui6Widgets.button(ui, "openToast", "Show toasts", left + 234.0F, at + 16.0F, 110.0F, 30.0F, Ui6Widgets.ButtonKind.TONAL)) {
            this.showToasts();
        }

        at += 62.0F;
        this.section(ui, "Vertical slider", left, at);
        this.height = Ui6Controls.verticalSlider(ui, "height", this.height, -60.0F, 320.0F, left + 4.0F, at + 18.0F, 150.0F);
        ui.textMiddle(Ui6Context.medium(), "Y " + Math.round(this.height), left + 34.0F, at + 30.0F, 12.0F, p.ink());

        this.section(ui, "Icons", left + 96.0F, at);
        Ui6Icon[] all = Ui6Icon.values();
        for (int i = 0; i < all.length; i++) {
            float ix = left + 92.0F + 34.0F * (i % 8);
            float iy = at + 30.0F + 34.0F * (i / 8);
            all[i].draw(ui.canvas(), ix, iy, 18.0F, p.ink());
        }

        this.game(ui, left, at + 186.0F);
    }

    /** The bridges to the game: item icons, an entity model and the soft glow. */
    private void game(Ui6Context ui, float x, float y) {
        this.section(ui, "Items, model, glow", x, y);
        Ui6Canvas c = ui.canvas();
        ItemStack[] stacks = {new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.GOLDEN_APPLE, 12), new ItemStack(Items.BOW)};
        stacks[0].setDamageValue(stacks[0].getMaxDamage() / 3);
        for (int i = 0; i < stacks.length; i++) {
            c.roundRect(x + 46.0F * i, y + 18.0F, 40.0F, 40.0F, Ui6Tokens.radius("control"), ui.palette().field());
            c.item(stacks[i], x + 46.0F * i + 4.0F, y + 22.0F, 32.0F);
        }

        // Blocks under vanilla's light (the upper row) and flat (the lower), with a count and a durability bar.
        ItemStack[] blocks = {new ItemStack(Items.GRASS_BLOCK, 12), new ItemStack(Items.CHEST), stacks[0]};
        for (int row = 0; row < 2; row++) {
            for (int i = 0; i < blocks.length; i++) {
                c.roundRect(x + 46.0F * i, y + 62.0F + 44.0F * row, 40.0F, 40.0F, Ui6Tokens.radius("control"), ui.palette().field());
                c.item(blocks[i], x + 46.0F * i + 4.0F, y + 66.0F + 44.0F * row, 32.0F, true, row == 1);
            }
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            c.roundRect(x + 146.0F, y + 18.0F, 66.0F, 104.0F, Ui6Tokens.radius("control"), ui.palette().field());
            c.entity(player, x + 146.0F, y + 22.0F, 66.0F, 96.0F, 25.0F, -5.0F);
        }

        c.glow(x + 228.0F, y + 36.0F, 110.0F, 20.0F, 10.0F, 18.0F, 0xB0000000);
        c.text(Ui6Context.medium(), "Glow box", x + 283.0F, y + 38.0F, 13.0F, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        c.textGlow(Ui6Context.medium(), "Glow text", x + 283.0F, y + 82.0F, 18.0F, 0xC0000000, 3.0F, Ui6Canvas.Align.CENTER);
        c.text(Ui6Context.medium(), "Glow text", x + 283.0F, y + 82.0F, 18.0F, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }

    private void dialog(Ui6Context ui, Ui6Rect r) {
        Ui6Palette p = ui.palette();
        ui.text(Ui6Context.light(), "Export video", r.x() + 24.0F, r.y() + 18.0F, 22.0F, p.ink());
        ui.paragraph(Ui6Context.regular(), "Rendered inside the game from the replay data, so any resolution is sharp.",
                r.x() + 24.0F, r.y() + 50.0F, r.w() - 48.0F, 12.0F, p.muted(), 2);
        ui.text(Ui6Context.medium(), "File name", r.x() + 24.0F, r.y() + 92.0F, 11.0F, p.faint());
        Ui6TextField.draw(ui, "fileName", this.fileName, r.x() + 24.0F, r.y() + 110.0F, r.w() - 48.0F, 32.0F, "Name", null);
        ui.textMiddle(Ui6Context.medium(), "Include music", r.x() + 24.0F, r.y() + 170.0F, 13.0F, p.ink());
        this.music = Ui6Controls.toggle(ui, "music", this.music, r.right() - 58.0F, r.y() + 160.0F);
        Ui6Widgets.divider(ui, r.x(), r.bottom() - 60.0F, r.w());
        if (Ui6Widgets.button(ui, "cancel", "Cancel", r.right() - 236.0F, r.bottom() - 46.0F, 90.0F, 32.0F,
                Ui6Widgets.ButtonKind.SECONDARY)) {
            this.dialog = false;
        }

        if (Ui6Widgets.button(ui, "export", Ui6Icon.DOWNLOAD, "Export 4K", r.right() - 136.0F, r.bottom() - 46.0F, 112.0F, 32.0F,
                Ui6Widgets.ButtonKind.PRIMARY)) {
            this.dialog = false;
        }
    }

    private void sheet(Ui6Context ui, Ui6Rect r) {
        Ui6Palette p = ui.palette();
        ui.text(Ui6Context.light(), "Friends", r.x() + 20.0F, r.y() + 16.0F, 24.0F, p.ink());
        ui.text(Ui6Context.regular(), "5 online, 3 in game", r.x() + 20.0F, r.y() + 48.0F, 11.0F, p.muted());
        if (Ui6Widgets.iconButton(ui, "closeSheet", Ui6Icon.CLOSE, r.right() - 44.0F, r.y() + 16.0F, 28.0F,
                Ui6Widgets.ButtonKind.TONAL)) {
            this.sheet = false;
        }

        Ui6List.draw(ui, "sheetList", r.x() + 8.0F, r.y() + 74.0F, r.w() - 16.0F, r.h() - 86.0F, NAMES.length, 48.0F, 0,
                (i, row, state, on) -> {
                    Ui6Avatar.head(ui, skin(NAMES[i]), row.x() + 10.0F, row.y() + 8.0F, 32.0F);
                    ui.text(Ui6Context.medium(), NAMES[i], row.x() + 52.0F, row.y() + 8.0F, 13.0F, p.ink());
                    ui.text(Ui6Context.regular(), PLACES[i % PLACES.length], row.x() + 52.0F, row.y() + 26.0F, 11.0F, p.muted());
                });
    }
}

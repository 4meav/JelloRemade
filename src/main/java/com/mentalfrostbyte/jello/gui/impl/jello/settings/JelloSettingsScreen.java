package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.CreditsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.others.VersionText;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.Blaze3D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * Jello Settings (lane C2), from the main menu's sliders button: client UI preferences only, never modules. Laid out
 * like the ClickGUI's settings popup: a bold white title over the blurred panorama, one white rounded card with a grey
 * category column (the selected one a solid blue row, as a selected module) and the category's rows, each a thin label,
 * a grey sub-line and the Jello check. Categories fade in when switched; every change is saved at once.
 * <p>
 * Every row links a setting that exists already; nothing here is a new feature:
 * <ul>
 *   <li>Screens: the Jello Multiplayer screen ({@link JelloUiPrefs}) and the Jello main menu
 *   ({@code GuiManager.vanillaTitleScreen}), each with a live thumbnail of the screen itself, plus GUI blur.</li>
 *   <li>Interface: GPU-accelerated blur and menu blur ({@code GuiManager}), and the Spotlight key.</li>
 *   <li>Notifications: the status pill's totem pops and module toggles ({@code UxStore}).</li>
 *   <li>Visuals (lane M3): OptiFine-style options, drawn by {@link VisualsPage}.</li>
 *   <li>About: the versions, the settings folder and the credits.</li>
 * </ul>
 * Not shown, because the setting does not exist: a "Main menu" category (the menu has no background or particle
 * options), an Alt Manager toggle (vanilla has no screen to fall back to), "Animate screens" and a blur level (blur is
 * on or off). Lane F2's Jello UI scale row stays hidden ({@link #UI_SCALE_READY}) until the setting is on main.
 * <p>
 * Every size and font runs from a compact layout at Minecraft's default 854x480 window to the design at 1920x1080 and
 * up ({@link #m}); text too long for its row is cut with "...", and the content scrolls if it is taller than the card.
 */
public class JelloSettingsScreen extends Screen {
    /** Lane F2's Jello UI scale setting: the row stays hidden until it lands on main. */
    private static final boolean UI_SCALE_READY = false;

    private static final int ACCENT = UxRender.ACCENT;
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int CATEGORY_INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.78F);
    private static final int COLUMN = 0xFFF3F4F6;
    private static final int HAIRLINE = 0xFFEDEEF0;
    private static final int KEYCAP = 0xFFF2F3F5;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};
    private static final int[] MEDIUM_SIZES = {20, 25, 40, 50};
    private static final TrueTypeFont[] MEDIUM = {ResourceRegistry.JelloMediumFont20, ResourceRegistry.JelloMediumFont25,
            ResourceRegistry.JelloMediumFont40, ResourceRegistry.JelloMediumFont50};

    /** The compact sizes of {@link #m} are for Minecraft's default window, 854x480; the full ones for 1920x1080. */
    private static final float SMALL = 480.0F / 1080.0F;
    private static final int FADE_MS = 220;

    private static final int THUMB_NONE = 0;
    private static final int THUMB_MULTIPLAYER = 1;
    private static final int THUMB_MAIN_MENU = 2;

    private static final String OFF_SUB = "Off  ·  using Minecraft's screen";

    private enum Kind { TOGGLE, HEADER, KEY, INFO, LINK, NOTE }

    /** One row of a category; positions are relative to the card's top. */
    private static final class Row {
        final Kind kind;
        final String label;
        final String sub;
        int thumb = THUMB_NONE;
        @Nullable BooleanSupplier get;
        @Nullable Consumer<Boolean> set;
        boolean byDefault;
        String value = "";
        String link = "";
        @Nullable Runnable action;
        int y;
        int height;
        int checkY;
        boolean hairline;
        @Nullable JelloCheck box;
        // Link hit area, written while drawing.
        int linkX1;
        int linkX2;
        int linkY = -1;

        Row(Kind kind, String label, String sub) {
            this.kind = kind;
            this.label = label;
            this.sub = sub;
        }
    }

    private static final class Category {
        final String name;
        final String description;
        final List<Row> rows = new ArrayList<>();
        boolean resettable;
        /** A page that draws its own content instead of rows (Visuals). */
        @Nullable VisualsPage page;
        /** Where the rows end, from the card's top. */
        int bottom;

        Category(String name, String description) {
            this.name = name;
            this.description = description;
        }
    }

    private static @Nullable JelloSettingsScreen active;
    private static boolean tickInstalled;

    private final List<Category> categories = new ArrayList<>();
    private int current;
    private long switchedAt;
    private final String footerVersion;
    private String spotlightKey = "";
    private int mouseX;
    private int mouseY;
    private float bgX;
    private float bgY;
    private boolean bgInit = true;
    private int resetX1;
    private int resetX2;
    private int resetY = -1;
    private final Alert vanillaMenuAlert;
    private @Nullable JelloCheck mainMenuBox;
    private @Nullable JelloMultiplayerScreen multiplayerPreview;
    private @Nullable MainMenuScreen menuPreview;
    private float scroll;
    private float scrollTarget;

    // Sizes for this window (measure()): 0 <= k <= 1 from 854x480 to 1920x1080.
    private float k;
    private TrueTypeFont titleFont;
    private TrueTypeFont subtitleFont;
    private TrueTypeFont categoryFont;
    private TrueTypeFont footerFont;
    private TrueTypeFont headingFont;
    private TrueTypeFont descriptionFont;
    private TrueTypeFont labelFont;
    private TrueTypeFont sublineFont;
    private TrueTypeFont linkFont;
    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int cardR;
    private int titleUp;
    private int escUp;
    private int subtitleUp;
    private int columnW;
    private int categoryTop;
    private int categoryH;
    private int categoryStep;
    private int categoryTextX;
    private int footerUp1;
    private int footerUp2;
    private int contentX;
    private int contentRight;
    private int headingY;
    private int descriptionY;
    private int rowsTop;
    private int thumbW;
    private int thumbH;
    private int thumbR;
    private int thumbRow;
    private int thumbGap;
    private int thumbLabelY;
    private int thumbSubY;
    private int rowH;
    private int labelY;
    private int subY;
    private int headerRow;
    private int headerGap;
    private int headerTextY;
    private int noteRow;
    private int noteTextY;
    private int hairlineUp;
    private int check;
    private int checkVisual;
    private int sideY;
    private int resetUp;
    private int textGap;
    private int capPad;
    private int capGap;
    private int capY;
    private int capH;
    private int capR;
    private int capTextX;
    private int capTextY;
    private int rise;
    private int hitUp;
    private int hitDown;

    public JelloSettingsScreen() {
        super("Jello Settings");
        this.setListening(false);
        JelloSettingsScreen previous = active;
        if (previous != null && previous != this) {
            previous.dispose();
        }
        active = this;
        if (!tickInstalled) {
            tickInstalled = true;
            ClientTickEvents.END_CLIENT_TICK.register(JelloSettingsScreen::tickActive);
        }

        this.measure(this.getWidthA(), this.getHeightA());
        this.footerVersion = "Jello " + Client.FULL_VERSION;

        GuiManager gui = Client.getInstance().guiManager;
        Category screens = this.category("Screens", "Turn a Jello screen off to use Minecraft's own instead.");
        screens.resettable = true;
        this.thumbToggle(screens, THUMB_MULTIPLAYER, "Multiplayer", "Server cards, ping graph and friends online", JelloUiPrefs::customMultiplayer,
                JelloUiPrefs::setCustomMultiplayer);
        Row mainMenu = this.thumbToggle(screens, THUMB_MAIN_MENU, "Main menu", "Animated background and round buttons",
                () -> !GuiManager.isVanillaTitleScreen(), this::setMainMenu);
        this.header(screens, "Behaviour");
        this.toggle(screens, "Background blur", "Blur the world behind Jello screens", true, gui::getGuiBlur, gui::setGuiBlur);

        Category ui = this.category("Interface", "Blur and keys for the client's own screens.");
        ui.resettable = true;
        this.header(ui, "Blur");
        this.toggle(ui, "GPU-accelerated blur", "Higher quality blur behind in-game panels", true, gui::getHqIngameBlur, gui::setHqIngameBlur);
        this.toggle(ui, "Menu blur", "Blur behind the pause menu and inventories", true, gui::getMenuBlur, gui::setMenuBlur);
        if (UI_SCALE_READY) {
            this.toggle(ui, "Jello UI scale", "", true, () -> true, on -> { });
        }
        this.header(ui, "Keys");
        Row key = new Row(Kind.KEY, "Spotlight key", "Opens the Spotlight search");
        key.link = "Change";
        key.action = this::openKeybinds;
        ui.rows.add(key);

        Category notifications = this.category("Notifications", "What pops up in the status pill at the top of the screen.");
        notifications.resettable = true;
        this.toggle(notifications, "Totem pops", "Show totem pops in the status pill", true, UxStore::pillTotems, UxStore::setPillTotems);
        this.toggle(notifications, "Module toggles", "Show modules turning on and off in the status pill", true, UxStore::pillToggles,
                UxStore::setPillToggles);
        notifications.rows.add(new Row(Kind.NOTE, "Toasts, chat lines and Do Not Disturb are in the Notifier module.", ""));

        Category visuals = this.category("Visuals", "OptiFine-style options. Resource packs made for OptiFine work too.");
        visuals.page = new VisualsPage();

        Category about = this.category("About", "This client, and where its settings live.");
        Row client = new Row(Kind.INFO, "Jello", "Client version");
        client.value = Client.FULL_VERSION;
        about.rows.add(client);
        Row game = new Row(Kind.INFO, "Minecraft", "Fabric, Java " + Runtime.version().feature());
        game.value = VersionText.range();
        about.rows.add(game);
        Row folder = new Row(Kind.LINK, "Settings", "Kept in sigma5 and saved as you change them");
        folder.link = "Open folder";
        folder.action = () -> Blaze3D.openPath(Client.getInstance().file.toPath().toAbsolutePath());
        about.rows.add(folder);
        Row credits = new Row(Kind.LINK, "Credits", "The people behind Jello");
        credits.link = "Open";
        credits.action = () -> Minecraft.getInstance().gui.setScreen(new CreditsHolder(Component.literal("Credits")));
        about.rows.add(credits);

        for (Category category : this.categories) {
            this.layout(category);
        }
        this.mainMenuBox = mainMenu.box;
        this.spotlightKey = spotlightKeyLabel();

        this.addToList(this.vanillaMenuAlert = new Alert(this, "vanilla menu", true, "Vanilla menu",
                new AlertComponent(ComponentType.HEADER, "Vanilla menu?", 50),
                new AlertComponent(ComponentType.FIRST_LINE, "The title screen becomes vanilla's.", 15),
                new AlertComponent(ComponentType.FIRST_LINE, "To undo, set vanillaTitleScreen", 15),
                new AlertComponent(ComponentType.FIRST_LINE, "to false in sigma5/config.json.", 40),
                new AlertComponent(ComponentType.BUTTON, "Use vanilla", 50)));
        this.vanillaMenuAlert.onPress(element -> {
            GuiManager.setVanillaTitleScreen(true);
            if (this.mainMenuBox != null) {
                this.mainMenuBox.method13705(false, false);
            }
            save();
        });

        this.multiplayerPreview = JelloMultiplayerScreen.preview();
        this.menuPreview = new MainMenuScreen();
        this.select(0);
        this.switchedAt = Util.getMillis() - FADE_MS;
    }

    // =====================================================================================================
    // Sizes
    // =====================================================================================================

    /** A size between its compact value (854x480 window) and its full one (1920x1080 and up). */
    private int m(int compact, int full) {
        return Math.round(compact + (full - compact) * this.k);
    }

    private TrueTypeFont light(int compact, int full) {
        return nearest(LIGHT_SIZES, LIGHT, compact + (full - compact) * this.k);
    }

    private TrueTypeFont medium(int compact, int full) {
        return nearest(MEDIUM_SIZES, MEDIUM, compact + (full - compact) * this.k);
    }

    private static TrueTypeFont nearest(int[] sizes, TrueTypeFont[] fonts, float size) {
        int best = 0;
        for (int i = 1; i < sizes.length; i++) {
            if (Math.abs(sizes[i] - size) < Math.abs(sizes[best] - size)) {
                best = i;
            }
        }
        return fonts[best];
    }

    /** Sizes the card and everything in it to the window; at 1920x1080 and up it is the design as drawn. */
    private void measure(int w, int h) {
        float scale = Math.min(w / 1920.0F, h / 1080.0F);
        this.k = Math.max(0.0F, Math.min(1.0F, (scale - SMALL) / (1.0F - SMALL)));
        this.titleFont = this.medium(25, 50);
        this.subtitleFont = this.light(14, 20);
        this.categoryFont = this.light(18, 25);
        this.footerFont = this.light(12, 18);
        this.headingFont = this.light(24, 36);
        this.descriptionFont = this.light(14, 20);
        this.labelFont = this.light(18, 25);
        this.sublineFont = this.light(14, 18);
        this.linkFont = this.light(14, 20);

        int top = this.m(78, 150);
        int bottom = this.m(14, 24);
        this.cardW = Math.max(320, Math.min(this.m(806, 1320), w - 2 * this.m(24, 80)));
        this.cardH = Math.max(200, Math.min(this.m(388, 794), h - top - this.m(14, 40)));
        this.cardX = (w - this.cardW) / 2;
        this.cardY = Math.max(top, Math.min((h - this.cardH) / 2 + this.m(30, 71), h - bottom - this.cardH));
        this.cardR = this.m(10, 14);
        this.titleUp = this.m(62, 128);
        this.escUp = this.m(48, 92);
        this.subtitleUp = this.m(28, 56);

        this.columnW = this.m(190, 300);
        this.categoryTop = this.m(16, 30);
        this.categoryH = this.m(38, 60);
        this.categoryStep = this.categoryH + 1;
        this.categoryTextX = this.m(24, 40);
        this.footerUp1 = this.m(42, 66);
        this.footerUp2 = this.m(26, 44);

        this.contentX = this.cardX + this.columnW + this.m(32, 52);
        this.contentRight = this.cardX + this.cardW - this.m(28, 50);
        this.headingY = this.m(18, 38);
        this.descriptionY = this.m(54, 96);
        this.rowsTop = this.m(88, 146);
        this.thumbW = this.m(96, 144);
        this.thumbH = Math.round(this.thumbW * (float) h / (float) Math.max(1, w));
        this.thumbR = this.m(5, 7);
        this.thumbRow = Math.max(this.m(66, 100), this.thumbH + this.m(10, 19));
        this.thumbGap = this.m(18, 26);
        this.thumbLabelY = this.m(8, 14);
        this.thumbSubY = this.m(30, 48);
        this.rowH = this.m(54, 82);
        this.labelY = this.m(1, 2);
        this.subY = this.m(24, 34);
        this.headerRow = this.m(30, 44);
        this.headerGap = this.m(14, 22);
        this.headerTextY = this.m(8, 12);
        this.noteRow = this.m(40, 56);
        this.noteTextY = this.m(12, 18);
        this.hairlineUp = this.m(8, 10);
        this.check = this.m(24, 34);
        this.checkVisual = this.m(38, 56);
        this.sideY = this.m(10, 16);
        this.resetUp = this.m(34, 52);
        this.textGap = this.m(14, 20);
        this.capPad = this.m(16, 22);
        this.capGap = this.m(12, 18);
        this.capY = this.m(8, 13);
        this.capH = this.m(24, 30);
        this.capR = this.m(5, 7);
        this.capTextX = this.m(8, 11);
        this.capTextY = this.m(12, 18);
        this.rise = this.m(6, 10);
        this.hitUp = this.m(3, 4);
        this.hitDown = this.m(20, 28);
    }

    /** {@code text} cut to {@code width} with "..."; the same string when it fits. */
    private static String fit(TrueTypeFont font, String text, int width) {
        if (font.getWidth(text) <= width) {
            return text;
        }
        int dots = font.getWidth("...");
        int end = text.length();
        while (end > 0 && font.getWidth(text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** The bottom of the scrolling content's window, from the card's top: above "Reset to defaults" when it is shown. */
    private int viewBottom(Category category) {
        return category.resettable ? this.cardH - this.resetUp - this.m(4, 8) : this.cardH - this.m(10, 16);
    }

    private int maxScroll(Category category) {
        return Math.max(0, category.bottom - this.viewBottom(category));
    }

    // =====================================================================================================
    // Building
    // =====================================================================================================

    private Category category(String name, String description) {
        Category category = new Category(name, description);
        this.categories.add(category);
        return category;
    }

    private Row toggle(Category category, String label, String sub, boolean byDefault, BooleanSupplier get, Consumer<Boolean> set) {
        Row row = new Row(Kind.TOGGLE, label, sub);
        row.get = get;
        row.set = set;
        row.byDefault = byDefault;
        category.rows.add(row);
        return row;
    }

    private Row thumbToggle(Category category, int thumb, String label, String sub, BooleanSupplier get, Consumer<Boolean> set) {
        Row row = this.toggle(category, label, sub, true, get, set);
        row.thumb = thumb;
        return row;
    }

    private void header(Category category, String title) {
        category.rows.add(new Row(Kind.HEADER, title.toUpperCase(Locale.ROOT), ""));
    }

    /** Places a category's rows and makes the checks of its toggles (shown only while it is the current one). */
    private void layout(Category category) {
        if (category.page != null) {
            category.bottom = this.rowsTop + category.page.measure(this.k, this.contentRight - this.contentX);
            return;
        }
        int y = this.rowsTop;
        List<Row> rows = category.rows;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == Kind.HEADER && i > 0) {
                y += this.headerGap;
            }
            row.y = y;
            row.height = switch (row.kind) {
                case HEADER -> this.headerRow;
                case NOTE -> this.noteRow;
                default -> row.thumb != THUMB_NONE ? this.thumbRow : this.rowH;
            };
            Row next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            row.hairline = row.kind != Kind.HEADER && row.kind != Kind.NOTE && next != null && next.kind != Kind.HEADER && next.kind != Kind.NOTE;
            int visual = row.thumb != THUMB_NONE ? this.thumbH : this.checkVisual;
            row.checkY = row.y + (visual - this.check) / 2;
            if (row.kind == Kind.TOGGLE && row.get != null && row.set != null) {
                JelloCheck box = new JelloCheck(this, "setting " + category.name + " " + i, this.contentRight - this.check, this.cardY + row.checkY,
                        this.check);
                box.method13705(row.get.getAsBoolean(), false);
                Consumer<Boolean> set = row.set;
                box.onPress(element -> {
                    set.accept(box.method13703());
                    save();
                });
                this.addToList(box);
                row.box = box;
            }
            y += row.height;
        }
        category.bottom = y;
    }

    // =====================================================================================================
    // Settings
    // =====================================================================================================

    /** Turning the Jello main menu off asks first: there is no button back on vanilla's title screen. */
    private void setMainMenu(boolean on) {
        if (on) {
            GuiManager.setVanillaTitleScreen(false);
            return;
        }
        if (this.mainMenuBox != null) {
            this.mainMenuBox.method13705(true, false);
        }
        this.vanillaMenuAlert.setFocused(true);
        this.vanillaMenuAlert.method13603(true);
    }

    private void openKeybinds() {
        save();
        Minecraft.getInstance().gui.setScreen(new KeyboardHolder(Component.literal("Keybind Manager")));
    }

    /** "Reset to defaults": the current category's toggles (and the Spotlight key) back to how a fresh client has them. */
    private void resetCategory() {
        Category category = this.categories.get(this.current);
        for (Row row : category.rows) {
            if (row.box != null && row.set != null && row.box.method13703() != row.byDefault) {
                row.box.method13705(row.byDefault, false);
                row.set.accept(row.byDefault);
            } else if (row.kind == Kind.KEY) {
                KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
                if (keys != null) {
                    keys.bindScreen(KeyManager.DEFAULT_SPOTLIGHT_KEY, KeyManager.SPOTLIGHT_SCREEN);
                    this.spotlightKey = spotlightKeyLabel();
                }
            }
        }
        save();
    }

    /** Settings are saved as they change ("Saved automatically"); UxStore keeps its own file. */
    private static void save() {
        Client.getInstance().saveClientData();
    }

    private static String spotlightKeyLabel() {
        try {
            KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
            String key = keys != null ? keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN) : null;
            String label = PaletteIndex.keyLabel(key);
            if (label == null) {
                return "Unbound";
            }
            return KeyManager.DEFAULT_SPOTLIGHT_KEY.equals(key) ? label + "  (default)" : label;
        } catch (RuntimeException e) {
            return "Unbound";
        }
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    /** Frees the thumbnails' textures once this screen is no longer shown. */
    private static void tickActive(Minecraft mc) {
        JelloSettingsScreen screen = active;
        if (screen == null) {
            return;
        }
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || host.getRoot() != screen) {
            screen.dispose();
            active = null;
        }
    }

    private void dispose() {
        if (this.multiplayerPreview != null) {
            this.multiplayerPreview.disposePreview();
            this.multiplayerPreview = null;
        }
        this.menuPreview = null;
    }

    /** The index of the category called {@code name}, or -1 (for {@code DevShot} and the dev checks). */
    public int categoryIndex(String name) {
        for (int i = 0; i < this.categories.size(); i++) {
            if (this.categories.get(i).name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** Shows the category at {@code index} without the fade; also used by {@code DevShot}. */
    public void showCategory(int index) {
        this.select(index);
        this.switchedAt = Util.getMillis() - FADE_MS;
    }

    private void select(int index) {
        if (index < 0 || index >= this.categories.size()) {
            return;
        }
        if (index != this.current) {
            this.switchedAt = Util.getMillis();
            this.scroll = 0.0F;
            this.scrollTarget = 0.0F;
        }
        this.current = index;
        for (int c = 0; c < this.categories.size(); c++) {
            for (Row row : this.categories.get(c).rows) {
                if (row.box != null) {
                    row.box.setSelfVisible(c == index);
                }
            }
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.menuPreview != null) {
            // The thumbnail's bubbles drift with its own updates; (0, 0) keeps its parallax at rest and hovers nothing.
            this.menuPreview.updatePanelDimensions(0, 0);
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        if (mouseButton != 0 || this.vanillaMenuAlert.isHovered()) {
            return false;
        }
        // Categories.
        if (mouseX >= this.cardX && mouseX < this.cardX + this.columnW) {
            for (int i = 0; i < this.categories.size(); i++) {
                int top = this.cardY + this.categoryTop + i * this.categoryStep;
                if (mouseY >= top && mouseY < top + this.categoryH) {
                    if (i != this.current) {
                        UxRender.sound("clicksound");
                        this.select(i);
                    }
                    return true;
                }
            }
            return false;
        }
        if (this.fade() < 1.0F) {
            return false;
        }
        Category category = this.categories.get(this.current);
        if (this.resetY >= 0 && category.resettable && mouseY >= this.resetY - this.hitUp && mouseY <= this.resetY + this.hitDown
                && mouseX >= this.resetX1 && mouseX <= this.resetX2) {
            this.resetCategory();
            return true;
        }
        if (mouseY < this.cardY || mouseY >= this.cardY + this.viewBottom(category)) {
            return false;
        }
        if (category.page != null) {
            return category.page.click(mouseX, mouseY);
        }
        int scrolled = Math.round(this.scroll);
        for (Row row : category.rows) {
            if (row.action != null && row.linkY >= 0 && mouseY >= row.linkY - this.hitUp && mouseY <= row.linkY + this.hitDown
                    && mouseX >= row.linkX1 && mouseX <= row.linkX2) {
                row.action.run();
                return true;
            }
            // A click anywhere on a toggle's row flips it, as on its check.
            int top = this.cardY + row.y - scrolled;
            if (row.box != null && mouseX >= this.contentX && mouseX < this.contentRight && mouseY >= top
                    && mouseY < top + row.height - this.hairlineUp - 2) {
                row.box.method13704(!row.box.method13703());
                return true;
            }
        }
        return false;
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        if (this.vanillaMenuAlert.isHovered()) {
            return;
        }
        if (this.mouseX >= this.cardX + this.columnW && this.mouseX < this.cardX + this.cardW && this.mouseY >= this.cardY
                && this.mouseY < this.cardY + this.cardH) {
            int max = this.maxScroll(this.categories.get(this.current));
            this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget - amount * this.m(40, 60)));
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256) {
            if (this.vanillaMenuAlert.isHovered()) {
                this.vanillaMenuAlert.method13603(false);
                return;
            }
            save();
            Minecraft.getInstance().gui.setScreen(new TitleScreen());
        } else if (!this.vanillaMenuAlert.isHovered() && (keyCode == 264 || keyCode == 265)) {
            this.select(this.current + (keyCode == 264 ? 1 : -1));
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public int getFPS() {
        return 60;
    }

    /** The Jello fade of the category content: 0 just switched, 1 settled (ease-out). */
    private float fade() {
        float t = Math.min(1.0F, (float) (Util.getMillis() - this.switchedAt) / FADE_MS);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    @Override
    public void draw(float partialTicks) {
        this.drawBackground();
        String esc = "Esc to close";
        int escW = this.subtitleFont.getWidth(esc);
        RenderUtil.drawString(this.titleFont, this.cardX, this.cardY - this.titleUp,
                fit(this.titleFont, "Jello Settings", this.cardW - escW - this.textGap), WHITE);
        RenderUtil.drawString(this.subtitleFont, this.cardX + this.m(2, 3), this.cardY - this.subtitleUp,
                fit(this.subtitleFont, "How the client looks and behaves. Modules stay in the Click GUI.", this.cardW), UxRender.alpha(WHITE, 0.9F));
        RenderUtil.drawString(this.subtitleFont, this.cardX + this.cardW - escW, this.cardY - this.escUp, esc, UxRender.alpha(WHITE, 0.8F));

        // The card: grey column on the left, white content on the right.
        UxRender.shadow(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, this.m(18, 30), this.m(5, 8), 0.16F);
        UxRender.round(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, COLUMN);
        UxRender.round(this.cardX + this.columnW, this.cardY, this.cardW - this.columnW, this.cardH, this.cardR, WHITE);
        UxRender.rect(this.cardX + this.columnW, this.cardY, this.cardR, this.cardH, WHITE);
        this.drawCategories();

        Category category = this.categories.get(this.current);
        int viewBottom = this.viewBottom(category);
        int max = this.maxScroll(category);
        this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget));
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        int scrolled = Math.round(this.scroll);
        boolean clipped = max > 0;
        float alpha = this.fade();
        int dy = Math.round((1.0F - alpha) * this.rise) - scrolled;
        int width = this.contentRight - this.contentX;
        if (clipped) {
            UxRender.clip(this.cardX + this.columnW, this.cardY, this.cardW - this.columnW, viewBottom);
        }
        RenderUtil.drawString(this.headingFont, this.contentX, this.cardY + this.headingY + dy, fit(this.headingFont, category.name, width),
                UxRender.alpha(INK, alpha));
        RenderUtil.drawString(this.descriptionFont, this.contentX, this.cardY + this.descriptionY + dy,
                fit(this.descriptionFont, category.description, width), UxRender.alpha(SUB, alpha));
        if (category.page != null) {
            category.page.draw(this.contentX, this.cardY + this.rowsTop + dy, alpha, this.mouseX, this.mouseY, !this.vanillaMenuAlert.isHovered());
        }
        List<Row> rows = category.rows;
        for (int i = 0; i < rows.size(); i++) {
            this.drawRow(rows.get(i), dy, alpha, viewBottom, clipped);
        }
        if (clipped) {
            UxRender.unclip();
            this.drawScrollbar(category, viewBottom, max, alpha);
        }
        if (category.resettable) {
            String reset = "Reset to defaults";
            this.resetX2 = this.contentRight;
            this.resetX1 = this.contentRight - this.linkFont.getWidth(reset);
            this.resetY = this.cardY + this.cardH - this.resetUp;
            RenderUtil.drawString(this.linkFont, this.resetX1, this.resetY, reset,
                    UxRender.alpha(this.linkColor(this.resetX1, this.resetX2, this.resetY), alpha));
        } else {
            this.resetY = -1;
        }
        super.draw(alpha);
    }

    private void drawCategories() {
        int textWidth = this.columnW - this.categoryTextX - this.m(10, 16);
        for (int i = 0; i < this.categories.size(); i++) {
            int top = this.cardY + this.categoryTop + i * this.categoryStep;
            boolean selected = i == this.current;
            boolean over = !selected && !this.vanillaMenuAlert.isHovered() && this.mouseX >= this.cardX && this.mouseX < this.cardX + this.columnW
                    && this.mouseY >= top && this.mouseY < top + this.categoryH;
            if (selected) {
                UxRender.rect(this.cardX, top, this.columnW, this.categoryH, ACCENT);
            } else if (over) {
                UxRender.rect(this.cardX, top, this.columnW, this.categoryH, 0x0A000000);
            }
            RenderUtil.drawString(this.categoryFont, this.cardX + this.categoryTextX, top + (this.categoryH - this.categoryFont.getHeight()) / 2.0F,
                    fit(this.categoryFont, this.categories.get(i).name, textWidth), selected ? WHITE : CATEGORY_INK);
        }
        int bottom = this.cardY + this.cardH;
        RenderUtil.drawString(this.footerFont, this.cardX + this.categoryTextX, bottom - this.footerUp1,
                fit(this.footerFont, this.footerVersion, textWidth), SUB);
        RenderUtil.drawString(this.footerFont, this.cardX + this.categoryTextX, bottom - this.footerUp2, "Saved automatically", SUB);
    }

    /**
     * One row, {@code dy} below its place (the fade's rise less the scroll). With {@code clipped}, only what is inside the
     * content's window (from the card's top to {@code viewBottom}) shows or takes clicks.
     */
    private void drawRow(Row row, int dy, float alpha, int viewBottom, boolean clipped) {
        int top = this.cardY + row.y + dy;
        int x = this.contentX;
        int width = this.contentRight - x;
        switch (row.kind) {
            case HEADER -> RenderUtil.drawString(this.sublineFont, x, top + this.headerTextY, fit(this.sublineFont, row.label, width),
                    UxRender.alpha(SUB, alpha));
            case NOTE -> RenderUtil.drawString(this.sublineFont, x, top + this.noteTextY, fit(this.sublineFont, row.label, width),
                    UxRender.alpha(SUB, alpha));
            default -> {
                boolean on = row.box == null || row.box.method13703();
                int sideTop = top + this.sideY;
                boolean sideInView = sideTop + this.linkFont.getHeight() / 2 >= this.cardY && sideTop + this.linkFont.getHeight() / 2 <= this.cardY + viewBottom;
                // The text ends before whatever sits at the row's right: the check, a link, a key cap or a value.
                int right = this.contentRight;
                if (row.box != null) {
                    right = this.contentRight - this.check - this.textGap;
                } else if (row.kind == Kind.KEY) {
                    right = this.drawKeyRow(row, top, alpha, sideInView) - this.textGap;
                } else if (row.kind == Kind.LINK) {
                    this.drawLink(row, this.contentRight, sideTop, alpha, sideInView);
                    right = row.linkX1 - this.textGap;
                } else if (row.kind == Kind.INFO) {
                    int valueX = this.contentRight - this.linkFont.getWidth(row.value);
                    RenderUtil.drawString(this.linkFont, valueX, sideTop, row.value, UxRender.alpha(SUB, alpha));
                    right = valueX - this.textGap;
                }
                int textX = x;
                int labelTop = top + this.labelY;
                int subTop = top + this.subY;
                if (row.thumb != THUMB_NONE) {
                    this.drawThumb(row.thumb, x, top, on, alpha);
                    textX = x + this.thumbW + this.thumbGap;
                    labelTop = top + this.thumbLabelY;
                    subTop = top + this.thumbSubY;
                }
                RenderUtil.drawString(this.labelFont, textX, labelTop, fit(this.labelFont, row.label, right - textX), UxRender.alpha(INK, alpha));
                RenderUtil.drawString(this.sublineFont, textX, subTop, fit(this.sublineFont, on ? row.sub : OFF_SUB, right - textX),
                        UxRender.alpha(SUB, alpha));
                if (row.box != null) {
                    int checkTop = this.cardY + row.checkY + dy;
                    int middle = checkTop + this.check / 2;
                    row.box.setYA(checkTop);
                    row.box.setSelfVisible(middle >= this.cardY && middle <= this.cardY + viewBottom);
                    row.box.clipTo(clipped ? this.cardY : 0, clipped ? this.cardY + viewBottom : -1);
                }
            }
        }
        if (row.hairline) {
            UxRender.hairline(this.contentX, top + row.height - this.hairlineUp, width, UxRender.alpha(HAIRLINE, alpha));
        }
    }

    /** The Spotlight key as a key cap, then "Change" (opens the Keybind Manager); returns the cap's left edge. */
    private int drawKeyRow(Row row, int top, float alpha, boolean inView) {
        this.drawLink(row, this.contentRight, top + this.sideY, alpha, inView);
        int capW = this.sublineFont.getWidth(this.spotlightKey) + this.capPad;
        int capX = row.linkX1 - this.capGap - capW;
        UxRender.round(capX, top + this.capY, capW, this.capH, this.capR, UxRender.alpha(KEYCAP, alpha));
        RenderUtil.drawString(this.sublineFont, capX + this.capTextX, top + this.capTextY, this.spotlightKey, UxRender.alpha(INK, alpha));
        return capX;
    }

    private void drawLink(Row row, int right, int y, float alpha, boolean inView) {
        row.linkX2 = right;
        row.linkX1 = right - this.linkFont.getWidth(row.link);
        row.linkY = inView ? y : -1;
        RenderUtil.drawString(this.linkFont, row.linkX1, y, row.link, UxRender.alpha(this.linkColor(row.linkX1, row.linkX2, y), alpha));
    }

    private int linkColor(int x1, int x2, int y) {
        boolean over = !this.vanillaMenuAlert.isHovered() && this.mouseX >= x1 && this.mouseX <= x2 && this.mouseY >= y - this.hitUp
                && this.mouseY <= y + this.hitDown;
        return over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT;
    }

    /** A thin bar at the card's right edge while the content is taller than the card. */
    private void drawScrollbar(Category category, int viewBottom, int max, float alpha) {
        int trackTop = this.cardY + this.m(10, 16);
        int trackH = this.cardY + viewBottom - trackTop;
        int barH = Math.max(this.m(20, 30), Math.round(trackH * (float) viewBottom / (float) category.bottom));
        int barY = trackTop + Math.round((trackH - barH) * this.scroll / max);
        UxRender.round(this.cardX + this.cardW - this.m(9, 12), barY, 3.0F, barH, 1.5F, UxRender.alpha(0x2E000000, alpha));
    }

    /**
     * A live thumbnail: the screen itself (a preview instance) drawn at thumbnail scale inside a rounded frame. Off,
     * a white veil greys it out.
     */
    private void drawThumb(int thumb, int x, int y, boolean on, float alpha) {
        int w = this.thumbW;
        int h = this.thumbH;
        UxRender.shadow(x, y, w, h, this.thumbR, this.m(8, 12), this.m(2, 3), 0.12F * alpha);
        UxRender.rect(x, y, w, h, 0xFFF2F3F5);
        CustomGuiScreen screen = thumb == THUMB_MULTIPLAYER ? this.multiplayerPreview : this.menuPreview;
        if (screen != null) {
            float scale = w / (float) this.getWidthA();
            RenderUtil.startScissor((float) x, (float) y, (float) w, (float) h);
            GL11.glPushMatrix();
            GL11.glTranslatef(x, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
            screen.draw(1.0F);
            GL11.glPopMatrix();
            RenderUtil.restoreScissor();
        }
        float veil = (on ? 0.0F : 0.62F) + (1.0F - alpha) * (on ? 1.0F : 0.38F);
        if (veil > 0.0F) {
            UxRender.rect(x, y, w, h, UxRender.alpha(WHITE, veil));
        }
        float k = this.thumbR * 0.4F + 1.0F;
        UxRender.roundStroke(x - k, y - k, w + 2 * k, h + 2 * k, this.thumbR + k, 2 * k, WHITE);
    }

    /** The blurred panorama (as behind the Alt Manager, without its white veil), drifting with the mouse. */
    private void drawBackground() {
        int w = this.getWidthA();
        int h = this.getHeightA();
        float targetY = (float) this.mouseY / (float) Math.max(1, h) * -114.0F;
        float targetX = -this.mouseX;
        if (this.bgInit) {
            this.bgInit = false;
            this.bgX = targetX;
            this.bgY = targetY;
        }
        this.bgX += (targetX - this.bgX) * 0.5F;
        this.bgY += (targetY - this.bgY) * 0.5F;
        RenderUtil.drawImage((int) this.bgX, (int) this.bgY, w * 2, h + 114, Resources.panoramaPNG);
    }
}

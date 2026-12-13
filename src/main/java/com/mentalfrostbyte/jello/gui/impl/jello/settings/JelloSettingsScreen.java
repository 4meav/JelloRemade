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
 *   <li>About: the versions, the settings folder and the credits.</li>
 * </ul>
 * Not shown, because the setting does not exist: a "Main menu" category (the menu has no background or particle
 * options), an Alt Manager toggle (vanilla has no screen to fall back to), "Animate screens" and a blur level (blur is
 * on or off). Lane F2's Jello UI scale row stays hidden ({@link #UI_SCALE_READY}) until the setting is on main.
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

    private static final TrueTypeFont TITLE = ResourceRegistry.JelloMediumFont50;
    private static final TrueTypeFont SUBTITLE = ResourceRegistry.JelloLightFont20;
    private static final TrueTypeFont CATEGORY = ResourceRegistry.JelloLightFont25;
    private static final TrueTypeFont FOOTER = ResourceRegistry.JelloLightFont18;
    private static final TrueTypeFont HEADING = ResourceRegistry.JelloLightFont36;
    private static final TrueTypeFont DESCRIPTION = ResourceRegistry.JelloLightFont20;
    private static final TrueTypeFont LABEL = ResourceRegistry.JelloLightFont25;
    private static final TrueTypeFont SUBLINE = ResourceRegistry.JelloLightFont18;
    private static final TrueTypeFont LINK = ResourceRegistry.JelloLightFont20;

    private static final int CARD_W = 1320;
    private static final int CARD_H = 794;
    private static final int CARD_R = 14;
    private static final int COLUMN_W = 300;
    private static final int CATEGORY_TOP = 30;
    private static final int CATEGORY_H = 60;
    private static final int CATEGORY_STEP = 61;
    private static final int CONTENT_LEFT = 52;
    private static final int CONTENT_RIGHT = 50;
    private static final int ROWS_TOP = 146;
    private static final int THUMB_W = 144;
    private static final int THUMB_R = 7;
    private static final int THUMB_ROW = 100;
    private static final int ROW = 82;
    private static final int HEADER_ROW = 44;
    private static final int NOTE_ROW = 56;
    private static final int CHECK = 34;
    private static final int FADE_MS = 220;
    private static final int FADE_RISE = 10;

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
    private final int cardX;
    private final int cardY;
    private final int cardW;
    private final int cardH;
    private final int contentX;
    private final int contentRight;
    private final int thumbH;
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

        int w = this.getWidthA();
        int h = this.getHeightA();
        this.cardW = Math.min(CARD_W, w - 160);
        this.cardH = Math.max(420, Math.min(CARD_H, h - 274));
        this.cardX = (w - this.cardW) / 2;
        this.cardY = Math.max(150, (h - this.cardH) / 2 + 71);
        this.contentX = this.cardX + COLUMN_W + CONTENT_LEFT;
        this.contentRight = this.cardX + this.cardW - CONTENT_RIGHT;
        this.thumbH = Math.round(THUMB_W * (float) h / (float) Math.max(1, w));
        this.footerVersion = "Jello for Sigma " + Client.FULL_VERSION;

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

        Category about = this.category("About", "This client, and where its settings live.");
        Row client = new Row(Kind.INFO, "Jello for Sigma", "Client version");
        client.value = Client.FULL_VERSION;
        about.rows.add(client);
        Row game = new Row(Kind.INFO, "Minecraft", "Fabric, Java " + Runtime.version().feature());
        game.value = VersionText.range();
        about.rows.add(game);
        Row folder = new Row(Kind.LINK, "Settings", "Kept in sigma5 and saved as you change them");
        folder.link = "Open folder";
        folder.action = () -> Blaze3D.openPath(Client.getInstance().file.toPath().toAbsolutePath());
        about.rows.add(folder);
        Row credits = new Row(Kind.LINK, "Credits", "The people behind Sigma Jello");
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
        int y = ROWS_TOP;
        List<Row> rows = category.rows;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == Kind.HEADER && i > 0) {
                y += 22;
            }
            row.y = y;
            row.height = switch (row.kind) {
                case HEADER -> HEADER_ROW;
                case NOTE -> NOTE_ROW;
                default -> row.thumb != THUMB_NONE ? THUMB_ROW : ROW;
            };
            Row next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            row.hairline = row.kind != Kind.HEADER && row.kind != Kind.NOTE && next != null && next.kind != Kind.HEADER && next.kind != Kind.NOTE;
            int visual = row.thumb != THUMB_NONE ? this.thumbH : 56;
            row.checkY = row.y + (visual - CHECK) / 2;
            if (row.kind == Kind.TOGGLE && row.get != null && row.set != null) {
                JelloCheck box = new JelloCheck(this, "setting " + category.name + " " + i, this.contentRight - CHECK, this.cardY + row.checkY, CHECK);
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
        if (mouseX >= this.cardX && mouseX < this.cardX + COLUMN_W) {
            for (int i = 0; i < this.categories.size(); i++) {
                int top = this.cardY + CATEGORY_TOP + i * CATEGORY_STEP;
                if (mouseY >= top && mouseY < top + CATEGORY_H) {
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
        if (this.resetY >= 0 && this.categories.get(this.current).resettable && mouseY >= this.resetY - 4 && mouseY <= this.resetY + 26
                && mouseX >= this.resetX1 && mouseX <= this.resetX2) {
            this.resetCategory();
            return true;
        }
        for (Row row : this.categories.get(this.current).rows) {
            if (row.action != null && row.linkY >= 0 && mouseY >= row.linkY - 4 && mouseY <= row.linkY + 28 && mouseX >= row.linkX1
                    && mouseX <= row.linkX2) {
                row.action.run();
                return true;
            }
            // A click anywhere on a toggle's row flips it, as on its check.
            int top = this.cardY + row.y;
            if (row.box != null && mouseX >= this.contentX && mouseX < this.contentRight && mouseY >= top && mouseY < top + row.height - 12) {
                row.box.method13704(!row.box.method13703());
                return true;
            }
        }
        return false;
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
        int titleY = this.cardY - 128;
        RenderUtil.drawString(TITLE, this.cardX, titleY, "Jello Settings", WHITE);
        RenderUtil.drawString(SUBTITLE, this.cardX + 3, this.cardY - 56, "How the client looks and behaves. Modules stay in the Click GUI.",
                UxRender.alpha(WHITE, 0.9F));
        String esc = "Esc to close";
        RenderUtil.drawString(SUBTITLE, this.cardX + this.cardW - SUBTITLE.getWidth(esc), this.cardY - 92, esc, UxRender.alpha(WHITE, 0.8F));

        // The card: grey column on the left, white content on the right.
        UxRender.shadow(this.cardX, this.cardY, this.cardW, this.cardH, CARD_R, 30.0F, 8.0F, 0.16F);
        UxRender.round(this.cardX, this.cardY, this.cardW, this.cardH, CARD_R, COLUMN);
        UxRender.round(this.cardX + COLUMN_W, this.cardY, this.cardW - COLUMN_W, this.cardH, CARD_R, WHITE);
        UxRender.rect(this.cardX + COLUMN_W, this.cardY, CARD_R, this.cardH, WHITE);
        this.drawCategories();

        float alpha = this.fade();
        int dy = Math.round((1.0F - alpha) * FADE_RISE);
        Category category = this.categories.get(this.current);
        RenderUtil.drawString(HEADING, this.contentX, this.cardY + 38 + dy, category.name, UxRender.alpha(INK, alpha));
        RenderUtil.drawString(DESCRIPTION, this.contentX, this.cardY + 96 + dy, category.description, UxRender.alpha(SUB, alpha));
        List<Row> rows = category.rows;
        for (int i = 0; i < rows.size(); i++) {
            this.drawRow(rows.get(i), dy, alpha);
        }
        if (category.resettable) {
            String reset = "Reset to defaults";
            this.resetX2 = this.contentRight;
            this.resetX1 = this.contentRight - LINK.getWidth(reset);
            this.resetY = this.cardY + this.cardH - 52;
            RenderUtil.drawString(LINK, this.resetX1, this.resetY, reset, UxRender.alpha(this.linkColor(this.resetX1, this.resetX2, this.resetY), alpha));
        } else {
            this.resetY = -1;
        }
        super.draw(alpha);
    }

    private void drawCategories() {
        for (int i = 0; i < this.categories.size(); i++) {
            int top = this.cardY + CATEGORY_TOP + i * CATEGORY_STEP;
            boolean selected = i == this.current;
            boolean over = !selected && !this.vanillaMenuAlert.isHovered() && this.mouseX >= this.cardX && this.mouseX < this.cardX + COLUMN_W
                    && this.mouseY >= top && this.mouseY < top + CATEGORY_H;
            if (selected) {
                UxRender.rect(this.cardX, top, COLUMN_W, CATEGORY_H, ACCENT);
            } else if (over) {
                UxRender.rect(this.cardX, top, COLUMN_W, CATEGORY_H, 0x0A000000);
            }
            RenderUtil.drawString(CATEGORY, this.cardX + 40, top + (CATEGORY_H - CATEGORY.getHeight()) / 2.0F, this.categories.get(i).name,
                    selected ? WHITE : CATEGORY_INK);
        }
        int bottom = this.cardY + this.cardH;
        RenderUtil.drawString(FOOTER, this.cardX + 40, bottom - 66, this.footerVersion, SUB);
        RenderUtil.drawString(FOOTER, this.cardX + 40, bottom - 44, "Saved automatically", SUB);
    }

    private void drawRow(Row row, int dy, float alpha) {
        int top = this.cardY + row.y + dy;
        int x = this.contentX;
        switch (row.kind) {
            case HEADER -> RenderUtil.drawString(SUBLINE, x, top + 12, row.label, UxRender.alpha(SUB, alpha));
            case NOTE -> RenderUtil.drawString(SUBLINE, x, top + 18, row.label, UxRender.alpha(SUB, alpha));
            default -> {
                boolean on = row.box == null || row.box.method13703();
                if (row.thumb != THUMB_NONE) {
                    this.drawThumb(row.thumb, x, top, on, alpha);
                    x += THUMB_W + 26;
                    RenderUtil.drawString(LABEL, x, top + 14, row.label, UxRender.alpha(INK, alpha));
                    RenderUtil.drawString(SUBLINE, x, top + 48, on ? row.sub : OFF_SUB, UxRender.alpha(SUB, alpha));
                } else {
                    RenderUtil.drawString(LABEL, x, top + 2, row.label, UxRender.alpha(INK, alpha));
                    RenderUtil.drawString(SUBLINE, x, top + 34, row.sub, UxRender.alpha(SUB, alpha));
                }
                if (row.kind == Kind.KEY) {
                    this.drawKeyRow(row, top, alpha);
                } else if (row.kind == Kind.LINK) {
                    this.drawLink(row, this.contentRight, top + 16, alpha);
                } else if (row.kind == Kind.INFO) {
                    RenderUtil.drawString(LINK, this.contentRight - LINK.getWidth(row.value), top + 16, row.value, UxRender.alpha(SUB, alpha));
                }
                if (row.box != null) {
                    row.box.setYA(this.cardY + row.checkY + dy);
                }
            }
        }
        if (row.hairline) {
            UxRender.hairline(this.contentX, top + row.height - 10, this.contentRight - this.contentX, UxRender.alpha(HAIRLINE, alpha));
        }
    }

    /** The Spotlight key as a key cap, then "Change" (opens the Keybind Manager). */
    private void drawKeyRow(Row row, int top, float alpha) {
        this.drawLink(row, this.contentRight, top + 16, alpha);
        int capW = SUBLINE.getWidth(this.spotlightKey) + 22;
        int capX = row.linkX1 - 18 - capW;
        UxRender.round(capX, top + 13, capW, 30, 7, UxRender.alpha(KEYCAP, alpha));
        RenderUtil.drawString(SUBLINE, capX + 11, top + 18, this.spotlightKey, UxRender.alpha(INK, alpha));
    }

    private void drawLink(Row row, int right, int y, float alpha) {
        row.linkX2 = right;
        row.linkX1 = right - LINK.getWidth(row.link);
        row.linkY = y;
        RenderUtil.drawString(LINK, row.linkX1, y, row.link, UxRender.alpha(this.linkColor(row.linkX1, row.linkX2, y), alpha));
    }

    private int linkColor(int x1, int x2, int y) {
        boolean over = !this.vanillaMenuAlert.isHovered() && this.mouseX >= x1 && this.mouseX <= x2 && this.mouseY >= y - 4 && this.mouseY <= y + 28;
        return over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT;
    }

    /**
     * A live thumbnail: the screen itself (a preview instance) drawn at thumbnail scale inside a rounded frame. Off,
     * a white veil greys it out.
     */
    private void drawThumb(int thumb, int x, int y, boolean on, float alpha) {
        int h = this.thumbH;
        UxRender.shadow(x, y, THUMB_W, h, THUMB_R, 12.0F, 3.0F, 0.12F * alpha);
        UxRender.rect(x, y, THUMB_W, h, 0xFFF2F3F5);
        CustomGuiScreen screen = thumb == THUMB_MULTIPLAYER ? this.multiplayerPreview : this.menuPreview;
        if (screen != null) {
            float scale = THUMB_W / (float) this.getWidthA();
            RenderUtil.startScissor((float) x, (float) y, (float) THUMB_W, (float) h);
            GL11.glPushMatrix();
            GL11.glTranslatef(x, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
            screen.draw(1.0F);
            GL11.glPopMatrix();
            RenderUtil.restoreScissor();
        }
        float veil = (on ? 0.0F : 0.62F) + (1.0F - alpha) * (on ? 1.0F : 0.38F);
        if (veil > 0.0F) {
            UxRender.rect(x, y, THUMB_W, h, UxRender.alpha(WHITE, veil));
        }
        float k = THUMB_R * 0.4F + 1.0F;
        UxRender.roundStroke(x - k, y - k, THUMB_W + 2 * k, h + 2 * k, THUMB_R + k, 2 * k, WHITE);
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

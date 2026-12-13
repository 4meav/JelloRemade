package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * Jello Settings (lane C2), from the main menu's sliders button: client UI preferences only, never modules. Each row
 * links a setting that exists already; nothing here is a new feature.
 * <ul>
 *   <li>Screens: the Jello main menu (off: vanilla's title screen, {@code GuiManager.vanillaTitleScreen}) and the
 *   Jello Multiplayer screen ({@link JelloUiPrefs}). The Alt Manager has no vanilla screen to fall back to.</li>
 *   <li>Blur: Jello Options' GUI blur, GPU-accelerated blur and menu blur ({@code GuiManager}).</li>
 *   <li>Notifications: the status pill's totem-pop and module-toggle popups ({@code UxStore}).</li>
 *   <li>Keys: the Spotlight key as bound, with a link to the Keybind Manager.</li>
 * </ul>
 * The main menu has no background or particle settings, and lane F2's Jello UI scale is not on main yet: its row is
 * kept hidden ({@link #UI_SCALE_READY}) until the setting exists.
 */
public class JelloSettingsScreen extends Screen {
    /** Lane F2's Jello UI scale setting: the row stays hidden until it lands on main. */
    private static final boolean UI_SCALE_READY = false;
    private static final int ROW_H = 64;
    private static final int SECTION_H = 38;
    private static final int PAD = 40;
    private static final int ACCENT = ColorHelper.field27961.getPrimaryColor();
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.85F);
    private static final int GREY = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int KEYCAP = 0xFFF2F3F5;
    private static final TrueTypeFont LABEL = ResourceRegistry.JelloLightFont20;
    private static final TrueTypeFont DESC = ResourceRegistry.JelloLightFont14;

    /** One row: a section header (get == null) or a toggle. */
    private record Row(@Nullable String section, String label, String description, @Nullable BooleanSupplier get,
                       @Nullable Consumer<Boolean> set, int column, boolean hidden) {
    }

    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> positions = new ArrayList<>();
    private final int panelX;
    private final int panelY;
    private final int panelW;
    private final int panelH;
    private final int columnW;
    private final String spotlightKey;
    private int keyRowY;
    private int changeX1;
    private int changeX2;
    private int mouseX;
    private int mouseY;
    private float bgX;
    private float bgY;
    private boolean bgInit = true;
    private final Alert vanillaMenuAlert;
    private @Nullable Checkbox mainMenuBox;

    public JelloSettingsScreen() {
        super("Jello Settings");
        this.setListening(false);
        int w = this.getWidthA();
        int h = this.getHeightA();

        GuiManager gui = Client.getInstance().guiManager;
        this.section(0, "Screens");
        this.toggle(0, "Jello main menu", "Off shows vanilla's title screen", () -> !GuiManager.isVanillaTitleScreen(), on -> this.setMainMenu(on));
        this.toggle(0, "Jello Multiplayer", "Off shows vanilla's server list (with the Jello Portal)", JelloUiPrefs::customMultiplayer,
                JelloUiPrefs::setCustomMultiplayer);
        this.section(0, "Notifications");
        this.toggle(0, "Status pill: totem pops", "Show totem pops in the status pill", UxStore::pillTotems, UxStore::setPillTotems);
        this.toggle(0, "Status pill: module toggles", "Show module on and off in the status pill", UxStore::pillToggles, UxStore::setPillToggles);
        this.section(1, "Blur");
        this.toggle(1, "GUI blur", "Blur behind Jello's screens", gui::getGuiBlur, gui::setGuiBlur);
        this.toggle(1, "GPU-accelerated blur", "Higher quality in-game blur", gui::getHqIngameBlur, gui::setHqIngameBlur);
        this.toggle(1, "Menu blur", "Blur behind the pause menu and inventories", gui::getMenuBlur, gui::setMenuBlur);
        this.rows.add(new Row(null, "Jello UI scale", "", null, null, 1, !UI_SCALE_READY));
        this.section(1, "Keys");
        this.rows.add(new Row(null, "Spotlight key", "Opens the Spotlight search", null, null, 1, false));

        this.spotlightKey = spotlightKeyLabel();

        // Two columns; the panel is as tall as the longer one.
        this.panelW = Math.min(1100, w - 76);
        this.columnW = (this.panelW - PAD * 3) / 2;
        int[] columnY = {0, 0};
        for (Row row : this.rows) {
            if (row.hidden) {
                this.positions.add(null);
                continue;
            }
            int height = row.section != null ? SECTION_H : ROW_H;
            this.positions.add(new int[]{row.column, columnY[row.column]});
            columnY[row.column] += height;
        }
        int contentH = Math.max(columnY[0], columnY[1]);
        this.panelH = Math.min(h - 114 - 30, contentH + PAD * 2 + 30);
        this.panelX = (w - this.panelW) / 2;
        this.panelY = 114;

        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            int[] pos = this.positions.get(i);
            if (pos == null || row.get == null) {
                continue;
            }
            int x = this.columnX(pos[0]) + this.columnW - 25;
            int y = this.panelY + PAD + pos[1] + 16;
            Checkbox box = new Checkbox(this, "setting" + i, x, y, 25, 25);
            box.method13705(row.get.getAsBoolean(), false);
            Consumer<Boolean> set = row.set;
            box.onPress(element -> set.accept(box.method13703()));
            this.addToList(box);
            if ("Jello main menu".equals(row.label)) {
                this.mainMenuBox = box;
            }
        }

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
        });
    }

    private void section(int column, String title) {
        this.rows.add(new Row(title.toUpperCase(java.util.Locale.ROOT), title, "", null, null, column, false));
    }

    private void toggle(int column, String label, String description, BooleanSupplier get, Consumer<Boolean> set) {
        this.rows.add(new Row(null, label, description, get, set, column, false));
    }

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

    private int columnX(int column) {
        return this.panelX + PAD + column * (this.columnW + PAD);
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        if (!this.vanillaMenuAlert.isHovered() && mouseButton == 0 && mouseY >= this.keyRowY - 4 && mouseY <= this.keyRowY + 28
                && mouseX >= this.changeX1 && mouseX <= this.changeX2) {
            Client.getInstance().saveClientData();
            Minecraft.getInstance().gui.setScreen(new KeyboardHolder(Component.literal("Keybind Manager")));
            return true;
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
            Client.getInstance().saveClientData();
            Minecraft.getInstance().gui.setScreen(new TitleScreen());
        }
    }

    @Override
    public void draw(float partialTicks) {
        this.drawBackground();
        int color = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont40, 38, 30, "Jello", color);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont25, 38 + 87, 45, "Settings", color);
        RenderUtil.method11465(this.panelX, this.panelY, this.panelW, this.panelH, WHITE);

        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            int[] pos = this.positions.get(i);
            if (pos == null) {
                continue;
            }
            int x = this.columnX(pos[0]);
            int y = this.panelY + PAD + pos[1];
            if (row.section != null) {
                RenderUtil.drawString(DESC, x, y + 12, row.section, GREY);
                continue;
            }
            RenderUtil.drawString(LABEL, x, y + 8, row.label, INK);
            RenderUtil.drawString(DESC, x, y + 34, row.description, GREY);
            if (row.get == null) {
                this.drawKeyRow(x, y);
            }
        }
        String note = "Client UI only. Modules and their settings stay in the Click GUI.";
        RenderUtil.drawString(DESC, this.panelX + PAD, this.panelY + this.panelH - PAD + 4, note, GREY);
        super.draw(partialTicks);
    }

    /** The Spotlight key as a key cap, and "Change" (opens the Keybind Manager). */
    private void drawKeyRow(int x, int y) {
        String change = "Change";
        int right = x + this.columnW;
        int changeW = LABEL.getWidth(change);
        this.changeX2 = right;
        this.changeX1 = right - changeW;
        this.keyRowY = y + 16;
        boolean over = !this.vanillaMenuAlert.isHovered() && this.mouseX >= this.changeX1 && this.mouseX <= this.changeX2
                && this.mouseY >= this.keyRowY - 4 && this.mouseY <= this.keyRowY + 28;
        RenderUtil.drawString(LABEL, this.changeX1, y + 18, change, over ? ACCENT : RenderUtil2.applyAlpha(ACCENT, 0.8F));
        int capW = DESC.getWidth(this.spotlightKey) + 20;
        int capX = this.changeX1 - 18 - capW;
        com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.round(capX, y + 16, capW, 26, 6, KEYCAP);
        RenderUtil.drawString(DESC, capX + 10, y + 21, this.spotlightKey, INK);
    }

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
        RenderUtil.drawRoundedRect(0.0F, 0.0F, (float) w, (float) h, RenderUtil2.applyAlpha(WHITE, 0.95F));
    }
}

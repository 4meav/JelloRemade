package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.image.types.SmallImage;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.configs.ConfigScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels.PluginBadge;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels.ServerRuleNote;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.MusicPlayer;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.BrainFreeze;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class ClickGuiScreen extends Screen {
    public BlurOverlay blurOverlay;
    private static final Minecraft mc = Minecraft.getInstance();
    /**
     * Open/close progress: 1 is open. Opening springs from 0.5 (the old first frame: panels at 1.25x, half alpha)
     * with overshoot; closing settles to 0. Replaces the 450 ms elastic open and 125 ms close (user polish list).
     */
    private static Spring presence;
    private static boolean animationStarted;
    private static boolean animationCompleted;
    private final Map<ModuleCategory, PanelGroup> categoryPanels = new HashMap<>();
    /** The panels in grid order (left to right, then the second row). */
    private final List<PanelGroup> gridPanels = new ArrayList<>();
    public MusicPlayer musicPlayer;
    public BrainFreezeOverlay brainFreeze;
    public ConfigScreen configButton;
    public SettingGroup settingGroup;
    public Alert dependenciesAlert;
    public PanelGroup panelGroup = null;
    /** The profile switcher at the top right; null while there are fewer than two profiles. */
    public ProfileSwitcher profileSwitcher;
    private boolean profileSwitcherRebuild;

    public ClickGuiScreen() {
        super("JelloScreen");
        animationCompleted = animationCompleted | !animationStarted;
        int x = 30;
        int y = 30;
        this.addToList(this.brainFreeze = new BrainFreezeOverlay(this, "brainFreeze"));

        for (ModuleCategory category : panelOrder()) {
            if (!this.categoryPanels.containsKey(category)) {
                PanelGroup clickGUIPanels = new PanelGroup(this, category.name(), x, y, category);
                this.categoryPanels.put(category, clickGUIPanels);
                this.gridPanels.add(clickGUIPanels);
                this.addToList(clickGUIPanels);

                x += clickGUIPanels.getWidthA() + 10;
                if (this.categoryPanels.size() == 4) {
                    x = 30;
                    y += clickGUIPanels.getHeightA() - 20;
                }

                clickGUIPanels.method13507(var2 -> this.runThisOnDimensionUpdate(() -> {
                    this.addToList(this.settingGroup = new SettingGroup(this, "settings", 0, 0, this.widthA, this.heightA, var2));
                    this.settingGroup.setReAddChildren(true);
                    int[] row = rowBounds(clickGUIPanels, var2);
                    if (row != null) {
                        this.settingGroup.expandFrom(row[0], row[1], row[2], row[3]);
                    }
                }));
            }
        }

        this.addToList(this.musicPlayer = new MusicPlayer(this, "musicPlayer"));
        this.musicPlayer.method13215(true);
        SmallImage moreButton;
        this.addToList(moreButton = new SmallImage(this, "more", this.getWidthA() - 69, this.getHeightA() - 55, 55, 41, Resources.optionsPNG1));

        moreButton.getTextColor().setPrimaryColor(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.3F));
        moreButton.setListening(false);

        this.musicPlayer.setSelfVisible(true);
        this.addToList(this.profileSwitcher = ProfileSwitcher.create(this));
        moreButton.onClick((var1, var2) -> this.runThisOnDimensionUpdate(() -> {
            if (this.configButton != null && this.hasChild(this.configButton)) {
                this.method13234(this.configButton);
            } else {
                this.addToList(this.configButton = new ConfigScreen(this, "morepopover", this.getWidthA() - 14, this.getHeightA() - 14));
                this.configButton.setReAddChildren(true);
            }
        }));

        // With no animation pending the GUI is already open: a resize rebuild, or a reopen after it was closed some
        // other way than its key (setScreen, another screen, a disconnect), which leaves animationStarted set.
        // 1.16 drew those fully open at once (alpha 1 whenever no animation ran); otherwise the open plays from 0.5.
        presence = new Spring(Spring.BOUNCY, animationCompleted ? 0.5F : 1.0F);
        this.blurOverlay = new BlurOverlay(this, this, "overlay");
        RenderUtil2.blur();
        RenderUtil2.setShaderParamsRounded(0.0F);
    }

    /**
     * Whether the music player can play: yt-dlp was found. If not, shows the "Dependencies." alert, whose "Download"
     * button fetches yt-dlp from its official GitHub release. Upstream checked for Python and the Visual C++ runtime
     * and opened their download pages (and returned true either way).
     */
    public boolean hasJelloMusicRequirements() {
        if (Client.getInstance().musicManager.hasYtDlp()) {
            return true;
        } else if (this.dependenciesAlert == null) {
            this.runThisOnDimensionUpdate(() -> {
                List<AlertComponent> alerts = new ArrayList<>();
                alerts.add(new AlertComponent(ComponentType.HEADER, JelloText.t("clickgui.music.alert.title", "Music"), 40));
                alerts.add(new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("clickgui.music.alert.requires", "Jello Music requires:"), 20));
                alerts.add(new AlertComponent(ComponentType.FIRST_LINE, "- yt-dlp (github.com/yt-dlp)", 30));
                alerts.add(new AlertComponent(ComponentType.BUTTON, JelloText.t("clickgui.music.alert.download", "Download"), 55));
                this.showAlert(this.dependenciesAlert = new Alert(this, "music", true, "Dependencies.", alerts.toArray(new AlertComponent[0])));

                this.dependenciesAlert.onPress(thread -> Client.getInstance().musicManager.installYtDlp());

                this.dependenciesAlert.method13604(thread -> this.runThisOnDimensionUpdate(() -> {
                    this.removeChildren(this.dependenciesAlert);
                    this.dependenciesAlert = null;
                }));

                this.dependenciesAlert.method13603(true);
            });
        }

        return false;
    }

    /**
     * The old client laid the panels out in the order each category's alphabetically first module came up in the
     * module map, which gave the order below. New modules (AntiAFK sorts before AntiVoid) would reshuffle that, so the
     * old order is pinned; a category it does not list follows in the old first-module order.
     */
    private static final List<ModuleCategory> PANEL_ORDER = List.of(
            ModuleCategory.GUI, ModuleCategory.COMBAT, ModuleCategory.RENDER, ModuleCategory.WORLD,
            ModuleCategory.MISC, ModuleCategory.PLAYER, ModuleCategory.ITEM, ModuleCategory.MOVEMENT
    );

    /** The visible part of a module's row in its panel, in screen coordinates, or null if it is scrolled out of view. */
    private static int[] rowBounds(PanelGroup panel, Module module) {
        if (panel.modListView == null) {
            return null;
        }

        for (CustomGuiScreen row : panel.modListView.getButton().getChildren()) {
            if (row.getName().equals(module.getName() + "Button")) {
                int top = Math.max(row.method13272(), panel.modListView.method13272());
                int bottom = Math.min(row.method13272() + row.getHeightA(), panel.modListView.method13272() + panel.modListView.getHeightA());
                return bottom > top ? new int[]{row.method13271(), top, row.getWidthA(), bottom - top} : null;
            }
        }

        return null;
    }

    private static List<ModuleCategory> panelOrder() {
        List<ModuleCategory> present = new ArrayList<>();
        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (!present.contains(module.getCategoryBasedOnMode())) {
                present.add(module.getCategoryBasedOnMode());
            }
        }

        List<ModuleCategory> ordered = new ArrayList<>();
        for (ModuleCategory category : PANEL_ORDER) {
            if (present.contains(category)) {
                ordered.add(category);
            }
        }

        for (ModuleCategory category : present) {
            if (!ordered.contains(category)) {
                ordered.add(category);
            }
        }

        return ordered;
    }

    public void method13315() {
        for (PanelGroup panel : this.categoryPanels.values()) {
            panel.method13504();
        }
    }

    /** Adds or removes the profile switcher when the second profile is added or removed (it reads the rest live). */
    private void refreshProfileSwitcher() {
        if (this.profileSwitcherRebuild || ProfileSwitcher.wanted() == (this.profileSwitcher != null)) {
            return;
        }
        this.profileSwitcherRebuild = true;
        this.runThisOnDimensionUpdate(() -> {
            this.profileSwitcherRebuild = false;
            if (this.profileSwitcher != null) {
                this.removeChildren(this.profileSwitcher);
            }
            this.addToList(this.profileSwitcher = ProfileSwitcher.create(this));
        });
    }

    /** Right and bottom edge of the 1.16 grid of 200x320 panels (four columns from x 30, the second row at y 360). */
    private static final int GRID_RIGHT = 860;
    private static final int GRID_BOTTOM = 680;
    private static final int COMPACT_MARGIN = 12;
    private static final int COMPACT_GAP = 10;
    /** A panel's title bar plus two module rows: the shortest a compact panel gets. */
    private static final int COMPACT_MIN_HEIGHT = 120;
    /** A category panel's title band, above its module list ({@code PanelGroup}), and one module row of that list. */
    private static final int COMPACT_HEADER = 60;
    private static final int COMPACT_ROW = 30;

    /**
     * Fits the panels into windows smaller than the 1.16 grid (Minecraft's default 854x480 cut the second row off
     * below its title bars): the grid is laid out again, centred, with panels at most 200x320 and shorter to fit, each
     * list scrolling inside its panel. Four columns while panels can stay at least 150 wide, else two. Windows that
     * hold the 1.16 grid keep it, with the panels where the user dragged them.
     */
    private void layoutCompactGrid() {
        int count = this.gridPanels.size();
        boolean fits = this.getWidthA() >= GRID_RIGHT && this.getHeightA() >= GRID_BOTTOM;
        if (fits || count == 0) {
            for (PanelGroup panel : this.gridPanels) {
                panel.compactSlot = null;
            }
            return;
        }

        int cols = Math.min(count, 4);
        if ((this.getWidthA() - COMPACT_MARGIN * 2 - COMPACT_GAP * (cols - 1)) / cols < 150) {
            cols = Math.min(count, 2);
        }
        int rows = (count + cols - 1) / cols;
        int width = Math.min(200, (this.getWidthA() - COMPACT_MARGIN * 2 - COMPACT_GAP * (cols - 1)) / cols);
        int height = Math.max(COMPACT_MIN_HEIGHT, Math.min(320, (this.getHeightA() - COMPACT_MARGIN * 2 - COMPACT_GAP * (rows - 1)) / rows));
        // Whole module rows under the title (a cut last row looked like the end of the list).
        height = COMPACT_HEADER + Math.max(1, (height - COMPACT_HEADER) / COMPACT_ROW) * COMPACT_ROW;
        int left = (this.getWidthA() - (width * cols + COMPACT_GAP * (cols - 1))) / 2;
        int top = Math.max(0, (this.getHeightA() - (height * rows + COMPACT_GAP * (rows - 1))) / 2);
        for (int i = 0; i < count; i++) {
            int col = i % cols;
            int row = i / cols;
            this.gridPanels.get(i).compactSlot = new int[]{
                    left + col * (width + COMPACT_GAP), top + row * (height + COMPACT_GAP), width, height};
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        this.refreshProfileSwitcher();
        this.layoutCompactGrid();
        this.musicPlayer.setSelfVisible(this.musicPlayer.getWidthA() < this.getWidthA() && this.musicPlayer.getHeightA() < this.getHeightA());
        super.updatePanelDimensions(newHeight, newWidth);
        // The blur ramps in over the first half of the open (the old code reached full blur at 25% of the curve).
        RenderUtil2.setShaderParamsRounded(Math.max(0.0F, Math.min(1.0F, (presence.get() - 0.5F) * 4.0F)));
        this.brainFreeze.setSelfVisible(Client.getInstance().moduleManager.getModuleByClass(BrainFreeze.class).isEnabled());
        if (this.configButton != null) {
            int newHeightValue = newHeight - this.configButton.method13271();
            int newWidthValue = newWidth - this.configButton.method13272();
            boolean conditionMet = newHeightValue >= -10 && newWidthValue >= -10;
            if (!conditionMet) {
                this.configButton.method13613();
            }
        }

        if (this.configButton != null && this.configButton.method13614()) {
            this.removeChildren(this.configButton);
            this.configButton = null;
        }

        if (presence.getTarget() == 0.0F && this.settingGroup != null && !this.settingGroup.field20671) {
            this.settingGroup.field20671 = true;
        }

        if (this.settingGroup != null && this.settingGroup.field20671 && this.settingGroup.isClosed()) {
            this.runThisOnDimensionUpdate(() -> {
                this.removeChildren(this.settingGroup);
                this.settingGroup = null;
            });
        }

        // animationCompleted means "animating"; animationStarted means "open". A key press mid-animation flips the
        // target, and the spring reverses from where it is.
        if (animationCompleted) {
            if (!animationStarted) {
                presence.setTarget(1.0F, Spring.BOUNCY);
                if (presence.isAt(1.0F)) {
                    animationStarted = true;
                    this.handleAnimationCompletion(animationStarted);
                }
            } else {
                presence.setTarget(0.0F, Spring.SNAPPY);
                if (presence.get() <= 0.02F) {
                    animationStarted = false;
                    this.handleAnimationCompletion(animationStarted);
                }
            }
        }

        if (animationCompleted && animationStarted) {
            RenderUtil2.resetShaders();
        }
    }

    @Override
    public int getFPS() {
        return Minecraft.getInstance().getFps();
    }

    @Override
    public JsonObject toConfigWithExtra(JsonObject config) {
        RenderUtil2.resetShaders();
        this.method13234(this.blurOverlay);
        return super.toConfigWithExtra(config);
    }

    @Override
    public void loadConfig(JsonObject config) {
        super.loadConfig(config);
    }

    private void handleAnimationCompletion(boolean started) {
        animationCompleted = false;
        if (!started) {
            mc.gui.setScreen(null);
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton <= 1) {
            return super.onClick(mouseX, mouseY, mouseButton);
        } else {
            this.keyPressed(mouseButton);
            return false;
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        int keyBindForClickGui = KeyManager.toGlfwKey(Client.getInstance().moduleManager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN));
        if (keyCode == 256 || keyCode == keyBindForClickGui && this.settingGroup == null && !this.method13227()) {
            if (animationCompleted) {
                animationStarted = !animationStarted;
            }

            animationCompleted = true;
        }
    }

    @Override
    public void draw(float partialTicks) {
        // 0.5 to 1 while opening (overshooting a little), 1 while open, down to 0 while closing.
        float alphaFactor = presence.get();
        float alpha = 0.2F * partialTicks * Math.max(0.0F, Math.min(1.0F, alphaFactor));
        GuiUx.rect(
                (float) this.xA,
                (float) this.yA,
                (float) (this.xA + this.widthA),
                (float) (this.yA + this.heightA),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), alpha)
        );
        float fadeAmount = 1.0F;
        if (this.settingGroup != null) {
            float backdrop = this.settingGroup.backdrop.get();
            fadeAmount -= Math.max(0.0F, Math.min(1.0F, backdrop)) * 0.1F;
            alphaFactor *= 1.0F + backdrop * 0.2F;
        }

        if (Client.getInstance().moduleManager.getConfigurationManager().getCurrentConfig() != null && !Client.getInstance().notificationManager.isRenderingNotification()) {
            String configName = Client.getInstance().moduleManager.getConfigurationManager().getCurrentConfig().profileName;
            GuiUx.text(
                    ResourceRegistry.JelloLightFont20,
                    (float) (this.widthA - GuiUx.width(ResourceRegistry.JelloLightFont20, configName) - 80),
                    (float) (this.heightA - 47),
                    configName,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F * Math.max(0.0F, Math.min(1.0F, alphaFactor)))
            );
        }

        for (CustomGuiScreen child : this.getChildren()) {
            float x = (float) (child.getXA() + child.getWidthA() / 2 - mc.getWindow().getScreenWidth() / 2) * (1.0F - alphaFactor) * 0.5F;
            float y = (float) (child.getYA() + child.getHeightA() / 2 - mc.getWindow().getScreenHeight() / 2) * (1.0F - alphaFactor) * 0.5F;
            child.draw((int) x, (int) y);
            child.method13279(1.5F - alphaFactor * 0.5F, 1.5F - alphaFactor * 0.5F);
        }

        super.draw(partialTicks * Math.max(0.0F, Math.min(1.0F, alphaFactor)) * fadeAmount);
        if (this.panelGroup != null) {
            this.panelGroup.setReAddChildren(false);
        }

        this.blurOverlay.setReAddChildren(false);
        this.method13234(this.blurOverlay);
        // A plugin module's note (which plugin it comes from), over the panels.
        PluginBadge.draw(partialTicks * Math.max(0.0F, Math.min(1.0F, alphaFactor)));
        // Jello Legit: why a module is locked or marked on this server.
        ServerRuleNote.draw(partialTicks * Math.max(0.0F, Math.min(1.0F, alphaFactor)));
    }
}

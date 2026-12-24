package com.mentalfrostbyte.jello.gui.impl.jello.mainmenu;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.changelog.Changelog;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.impl.SwitchScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.altmanager.AltManagerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.store.PluginStoreScreen;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Text;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.gui.impl.others.VersionText;
import com.mojang.realmsclient.RealmsMainScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitInviteCard;
import com.mentalfrostbyte.jello.network.ui.OrbitMenuButton;

public class JelloMainMenu extends CustomGuiScreen {
    private final Button singleplayerButton;
    private final Button multiplayerButton;
    private final Button realmsButton;
    private final Button optionsButton;
    private final Button altManagerButton;
    /** C2: Jello Settings (client UI preferences); Jello only, Classic keeps its own menu. */
    private final Button settingsButton;
    private static final Texture SETTINGS_ICON = Resources.loadTexture("com/mentalfrostbyte/gui/resources/jello/icons/settings.png");
    private final Text version;
    private final Text copyright;
    private final TextButton switchButton;
    private final TextButton changelogButton;
    private final TextButton quitButton;
    /** The plugin store, last in the row of text links at the top left. */
    private final TextButton pluginsButton;
    /**
     * Orbit, the seventh round button: friends, party, messages, and Skins and the Wardrobe. Null while Jello Orbit is
     * off ({@link BuiltInFeature#ORBIT}): then the row has six buttons and Skins and Wardrobe are text links again.
     */
    private final @Nullable Button orbitButton;
    /** C2: the Skins library, after Switch in the top row; only while Orbit is off. */
    private final @Nullable TextButton skinsButton;
    /** Lane M7: the Wardrobe, after Skins in the top-left text links; only while Orbit is off. */
    private final @Nullable TextButton wardrobeButton;
    /** Whether this menu was built with Orbit: the row's width depends on it. */
    private final boolean orbit = BuiltInFeature.ORBIT.isEnabled();
    public int field21134 = 0;

    public JelloMainMenu(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
        super(var1, var2, var3, var4, var5, var6);
        this.setListening(false);
        TrueTypeFont font = ResourceRegistry.JelloLightFont20;
        int var17 = 0;
        String prod = "© Meav Prod";
        this.addToList(
                this.singleplayerButton = new MainMenuButton(
                        this,
                        "Singleplayer",
                        this.method13447(var17++),
                        this.method13448(),
                        128,
                        128,
                        Resources.singleplayerPNG,
                        new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())
                )
        );
        // The versions this install joins, as Jello 5 showed ViaMCP's: "1.8 to 26.4" with ViaFabric, "26.3" without.
        String version = JelloText.t("screens.mainmenu.version", "Jello {0}  -  {1}", Client.FULL_VERSION, VersionText.joinable());
        this.addToList(
                this.multiplayerButton = new MainMenuButton(
                        this,
                        "Multiplayer",
                        this.method13447(var17++),
                        this.method13448(),
                        128,
                        128,
                        Resources.multiplayerPNG,
                        new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())
                )
        );
        this.addToList(
                this.realmsButton = new MainMenuButton(
                        this,
                        "Realms",
                        this.method13447(var17++),
                        this.method13448(),
                        128,
                        128,
                        Resources.shopPNG,
                        new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())
                )
        );
        this.addToList(
                this.optionsButton = new MainMenuButton(
                        this,
                        "Options",
                        this.method13447(var17++),
                        this.method13448(),
                        128,
                        128,
                        Resources.optionsPNG,
                        new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())
                )
        );
        this.addToList(this.altManagerButton = new MainMenuButton(this, "Alt Manager", this.method13447(var17++), this.method13448(), 128, 128, Resources.altPNG, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())));
        this.addToList(this.settingsButton = new MainMenuButton(this, "Jello Settings", this.method13447(var17++), this.method13448(), 128, 128, SETTINGS_ICON, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor())));
        if (this.orbit) {
            this.addToList(this.orbitButton = new OrbitMenuButton(this, this.method13447(var17++), this.method13448()));
            this.addToList(new OrbitInviteCard(this));
        } else {
            this.orbitButton = null;
        }
        this.addToList(this.copyright = new Text(this, "Copyright", 10, this.getHeightA() - 31, GuiUx.width(font, prod), 128, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor()), prod, font));
        this.addToList(this.version = new Text(this, "Version", this.getWidthA() - GuiUx.width(font, version) - 9, this.getHeightA() - 31, 128, 128, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor()), version, font));
        this.copyright.shadow = true;
        this.version.shadow = true;
        this.addToList(this.switchButton = new TextButton(this, "switch", 220, 24, 50, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)), JelloText.t("screens.common.switch", "Switch"), ResourceRegistry.JelloLightFont20));
        this.addToList(this.changelogButton = new TextButton(this, "changelog", 432, 24, 110, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)), JelloText.t("screens.mainmenu.changelog", "Changelog"), ResourceRegistry.JelloLightFont20));
        if (this.orbit) {
            this.skinsButton = null;
            this.wardrobeButton = null;
        } else {
            this.addToList(this.skinsButton = new TextButton(this, "skins", 296, 24, 50, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)), JelloText.t("screens.mainmenu.skins", "Skins"), ResourceRegistry.JelloLightFont20));
            this.addToList(this.wardrobeButton = new TextButton(this, "wardrobe", 366, 24, 90, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)), JelloText.t("screens.jelloOptions.wardrobe", "Wardrobe"), ResourceRegistry.JelloLightFont20));
            this.skinsButton.onClick((var1x, var2x) -> this.displayScreen(new SkinsScreen()));
            this.wardrobeButton.onClick((var1x, var2x) -> com.mentalfrostbyte.jello.cosmetics.WardrobeScreen.open());
        }
        this.addToList(this.pluginsButton = new TextButton(this, "plugins", this.orbit ? 298 : 466, 24, 64, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)), JelloText.t("screens.mainmenu.plugins", "Plugins"), ResourceRegistry.JelloLightFont20));
        this.pluginsButton.onClick((var1x, var2x) -> this.displayGUI(new PluginStoreScreen(Minecraft.getInstance().gui.screen())));
        this.addToList(this.quitButton = new TextButton(this, "quit", 30, 24, 50, 50, new ColorHelper(RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.4F)), JelloText.t("screens.common.exit", "Exit"), ResourceRegistry.JelloLightFont20));
        this.quitButton.onClick((var1x, var2x) -> {
            ((MainMenuScreen) this.getParent()).method13341();
            new Thread(() -> {
                try {
                    Thread.sleep(2000L);
                    Minecraft.getInstance().stop();
                } catch (InterruptedException e) {
                    Minecraft.getInstance().stop();
                }
            }).start();
        });
        this.changelogButton.onClick((var1x, var2x) -> ((MainMenuScreen) this.getParent()).animateIn());
        this.switchButton.onClick((var1x, var2x) -> this.displayScreen(new SwitchScreen()));
        if (this.orbitButton != null) {
            this.orbitButton.onClick((var1x, var2x) -> this.openOrbit());
        }
        this.singleplayerButton.onClick((var1x, var2x) -> this.displayGUI(new SelectWorldScreen(Minecraft.getInstance().gui.screen())));
        // C2: GuiManager shows the Jello Multiplayer screen in place of vanilla's list unless Jello Settings turns it off
        // (then vanilla's list, with the Jello Portal and mixin.menus' Sigma buttons).
        this.multiplayerButton.onClick((var1x, var2x) -> this.displayGUI(new JoinMultiplayerScreen(Minecraft.getInstance().gui.screen())));
        this.optionsButton.onClick((var1x, var2x) -> this.displayGUI(new OptionsScreen(Minecraft.getInstance().gui.screen(), Minecraft.getInstance().options)));
        this.altManagerButton.onClick((var1x, var2x) -> this.displayScreen(new AltManagerScreen()));
        this.settingsButton.onClick((var1x, var2x) -> this.displayScreen(new JelloSettingsScreen()));
        this.realmsButton.onClick((var1x, var2x) -> this.method13443());
    }

    /** The Orbit hub; it opens on its Join step until the player has joined. */
    private void openOrbit() {
        this.displayGUI(new OrbitHubScreen(OrbitHubScreen.Page.HOME, Minecraft.getInstance().gui.screen()));
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (NetworkEntry.active() && NetworkEntry.isFriendsKey(keyCode)) {
            this.openOrbit();
        }
    }

    public void method13443() {
        // PORT: upstream only played the click sound; open the Realms screen the button is labelled for.
        this.displayGUI(new RealmsMainScreen(Minecraft.getInstance().gui.screen()));
    }

    @Override
    public void draw(float partialTicks) {
        this.method13224();
        Texture largeLogo = Resources.logoLargePNG;
        int imageWidth = largeLogo.getImageWidth();
        int imageHeight = largeLogo.getImageHeight();
        if (GuiManager.scaleFactor > 1.0F) {
            largeLogo = Resources.logoLarge2xPNG;
        }

        GuiUx.image(
                (float) (this.getWidthA() / 2 - imageWidth / 2),
                (float) (this.getHeightA() / 2 - imageHeight),
                (float) imageWidth,
                (float) imageHeight,
                largeLogo,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
        );
        super.draw(partialTicks);
        if (Changelog.unseen()) {
            // Jello 6: a New dot after "Changelog" until this version's changelog has been opened.
            float x = this.changelogButton.getXA() + this.changelogButton.getWidthA() / 2.0F
                    + GuiUx.width(ResourceRegistry.JelloLightFont20, JelloText.t("screens.mainmenu.changelog", "Changelog")) / 2.0F + 8.0F;
            float y = this.changelogButton.getYA() + this.changelogButton.getHeightA() / 2.0F - 8.0F;
            GuiUx.circle(x, y, 7.0F, RenderUtil2.applyAlpha(GuiUx.accent(), partialTicks));
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        int var5 = 30;
        int var6 = 90;
        this.changelogButton.setXA(var6 + 0);
        this.quitButton.setXA(var5 + 0);
        super.updatePanelDimensions(newHeight, newWidth);
    }

    public void playClickSound() {
        Client.getInstance().soundManager.play("clicksound"); // TODO(merge): Client.soundManager (F3/D SoundManager facade)
    }

    public void displayGUI(net.minecraft.client.gui.screens.Screen var1) {
        Minecraft.getInstance().gui.setScreen(var1);
        this.playClickSound();
    }

    public void displayScreen(Screen var1) {
        Client.getInstance().guiManager.handleScreen(var1);
        this.playClickSound();
    }

    private int method13447(int var1) {
        // Seven buttons (Jello Settings, then Orbit): 6 x 122 + 128 = 860 px, centred and 3 px right as 1.16's five-button
        // row. An 854 x 480 window still shows every circle: the textures' clear edges take the 6 px overhang.
        // Without Orbit, six buttons: the row stays centred, 3 px right as 1.16's five-button row.
        return this.getWidthA() / 2 - (this.orbit ? 427 : 366) + var1 * 128 + var1 * -6;
    }

    private int method13448() {
        return this.getHeightA() / 2 + 14;
    }
}

package com.mentalfrostbyte.jello.gui.host;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Text;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.impl.LoadingScreen;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Stands in for a Sigma screen that is not ported yet (the Jello main menu until lane C2 lands it,
 * the ClickGUI until C1 does). Built only from the widget library, so it also exercises the host.
 */
public class PlaceholderScreen extends Screen {
    private final String title;

    public PlaceholderScreen() {
        this("Jello");
    }

    public PlaceholderScreen(String title) {
        super("placeholder");
        // A fixed, centred layout: opt out of saved layouts, which would bring back positions from another window size.
        this.setListening(false);
        this.title = title;
        boolean mainMenu = "Main Menu".equals(title);
        int buttonWidth = 220;
        int buttonHeight = 40;
        int x = (this.getWidthA() - buttonWidth) / 2;
        int y = this.getHeightA() / 2 - 40;

        this.addToList(new Text(this, "title", x - 100, y - 90, buttonWidth + 200, 40,
                new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.LIGHT_GREYISH_BLUE.getColor(),
                        ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.LIGHT_GREYISH_BLUE.getColor()),
                title + " (placeholder)", ResourceRegistry.JelloLightFont36));

        if (mainMenu) {
            Button singleplayer;
            Button multiplayer;
            Button options;
            Button quit;
            this.addToList(singleplayer = new Button(this, "singleplayer", x, y, buttonWidth, buttonHeight, ColorHelper.field27961, JelloText.t("screens.common.singleplayer", "Singleplayer")));
            this.addToList(multiplayer = new Button(this, "multiplayer", x, y + 50, buttonWidth, buttonHeight, ColorHelper.field27961, JelloText.t("screens.common.multiplayer", "Multiplayer")));
            this.addToList(options = new Button(this, "options", x, y + 100, buttonWidth, buttonHeight, ColorHelper.field27961, JelloText.t("screens.common.options", "Options")));
            this.addToList(quit = new Button(this, "quit", x, y + 150, buttonWidth, buttonHeight, ColorHelper.field27961, JelloText.t("screens.common.quit", "Quit")));
            singleplayer.onClick((var0, var1) -> Minecraft.getInstance().gui.setScreen(new SelectWorldScreen(SigmaScreenHost.current())));
            multiplayer.onClick((var0, var1) -> Minecraft.getInstance().gui.setScreen(new JoinMultiplayerScreen(SigmaScreenHost.current())));
            options.onClick((var0, var1) -> Minecraft.getInstance().gui.setScreen(new OptionsScreen(SigmaScreenHost.current(), Minecraft.getInstance().options)));
            quit.onClick((var0, var1) -> Minecraft.getInstance().stop());
        } else {
            Button close;
            this.addToList(new Checkbox(this, "check", x, y, 40, 24));
            this.addToList(close = new Button(this, "close", x, y + 50, buttonWidth, buttonHeight, ColorHelper.field27961, JelloText.t("screens.common.close", "Close")));
            close.onClick((var0, var1) -> Minecraft.getInstance().gui.setScreen(null));
        }
    }

    @Override
    public void draw(float partialTicks) {
        if (LoadingScreen.back != null) {
            GuiUx.image(0.0F, 0.0F, (float) this.getWidthA(), (float) this.getHeightA(), LoadingScreen.back);
        }

        GuiUx.box(0.0F, 0.0F, (float) this.getWidthA(), (float) this.getHeightA(),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F));
        super.draw(partialTicks);
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !"Main Menu".equals(this.title)) {
            Minecraft.getInstance().gui.setScreen(null);
        }
    }
}

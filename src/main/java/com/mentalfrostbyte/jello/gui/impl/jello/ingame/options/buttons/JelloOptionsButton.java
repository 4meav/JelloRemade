package com.mentalfrostbyte.jello.gui.impl.jello.ingame.options.buttons;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.JelloOptionsHolder;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;

/** The pause menu with the "Jello Options" button (GuiManager swaps vanilla's PauseScreen for this). */
public class JelloOptionsButton extends PauseScreen {
    public static Date field4622 = new Date(0L);

    public JelloOptionsButton() {
        super(true);
        if (field4622.before(new Date(System.currentTimeMillis() - 3000L))) {
            field4622 = new Date();
            Client.logger.info("Saving profiles...");

            try {
                // No module manager before a mode is picked (quick play or a dev world that skips the title screen).
                if (Client.getInstance().moduleManager != null) {
                    Client.getInstance().moduleManager.getConfigurationManager().saveAndReplaceConfigs();
                }
                Client.getInstance().saveClientData();
            } catch (IOException var4) {
                Client.logger.warn("Unable to save mod profiles...", var4);
            }
        }
    }

    @Override
    protected void init() {
        if (Client.getInstance().clientMode.isJello()) {
            this.addRenderableWidget(
                    Button.builder(
                                    Component.literal("Jello Options"),
                                    var1 -> this.minecraft.gui.setScreen(new JelloOptionsHolder())
                            )
                            .bounds(this.width / 2 - 102, this.height - 45, 100, 20)
                            .build()
            );
            // Lane M7: the Wardrobe shares the row, half each.
            this.addRenderableWidget(
                    Button.builder(Component.literal("Wardrobe"), var1 -> com.mentalfrostbyte.jello.cosmetics.WardrobeScreen.open())
                            .bounds(this.width / 2 + 2, this.height - 45, 100, 20)
                            .build()
            );
        }

        super.init();

        // 1.16 removed the "Send Feedback" / "Report Bugs" row (y == height / 4 + 56); 26.3 has them as icon buttons.
        for (GuiEventListener var4 : new ArrayList<>(this.children())) {
            if (var4 instanceof AbstractWidget widget
                    && widget.getMessage().getContents() instanceof TranslatableContents contents
                    && (contents.getKey().equals("menu.sendFeedback") || contents.getKey().equals("menu.reportBugs"))) {
                this.removeWidget(widget);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

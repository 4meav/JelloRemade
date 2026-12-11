package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.BotManager;
import com.mentalfrostbyte.jello.managers.util.combat.AntiBotBase;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.antibot.HypixelAntiBot;
import com.mentalfrostbyte.jello.module.impl.combat.antibot.MovementAntiBot;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import team.sdhq.eventBus.EventBus;

/**
 * Picks the bot-detection strategy that {@link BotManager} runs every tick; combat modules skip
 * {@code botManager.isBot(entity)}.
 * <p>
 * Changes from upstream: the strategy is put on the event bus here and taken off when replaced or when AntiBot is
 * disabled (upstream's AntiBotBase registered itself in its constructor, so every mode switch leaked a listening
 * strategy); a mode change while AntiBot is disabled no longer installs a strategy.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class AntiBot extends Module {
    private AntiBotBase strategy;

    public AntiBot() {
        super(ModuleCategory.COMBAT, "AntiBot", "Avoid the client to focus bots.");
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Advanced", "Hypixel").addObserver(setting -> {
            if (this.isEnabled()) {
                this.setup();
            }
        }));
    }

    @Override
    public void initialize() {
        if (this.isEnabled()) {
            this.setup();
        }
    }

    @Override
    public void onEnable() {
        this.setup();
    }

    @Override
    public void onDisable() {
        this.removeStrategy();
        BotManager botManager = Client.getInstance().botManager;
        botManager.antiBot = null;
        botManager.clear();
    }

    public void setup() {
        BotManager botManager = Client.getInstance().botManager;
        this.removeStrategy();
        botManager.clear();

        this.strategy = switch (this.getStringSettingValueByName("Mode")) {
            case "Hypixel" -> new HypixelAntiBot();
            default -> new MovementAntiBot(); // "Advanced"
        };
        EventBus.register(this.strategy);
        botManager.antiBot = this.strategy;
    }

    private void removeStrategy() {
        if (this.strategy != null) {
            EventBus.unregister(this.strategy);
            this.strategy = null;
        }
    }
}

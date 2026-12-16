package com.example.jelloexample;

import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.plugin.api.JelloPlugin;
import com.mentalfrostbyte.jello.plugin.api.PluginContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The Jello example plugin: a "Step Counter" module, a HUD line with the count, a {@code .steps} command, a Spotlight
 * action and a plugin setting. The count is kept in the plugin's data folder.
 * <p>
 * Testing Jello's error handling: {@code -Djello.examplePlugin.fail=load} throws while loading, {@code =event} from
 * the module's tick listener, {@code =command} from {@code .steps}. Jello turns the plugin off and keeps running.
 */
public final class ExamplePlugin implements JelloPlugin {
    static final String FAIL = System.getProperty("jello.examplePlugin.fail", "");

    static PluginContext context;
    static BooleanSetting chatMilestones;

    private Path countFile;

    @Override
    public void onLoad(PluginContext ctx) {
        if (FAIL.equals("load")) {
            throw new IllegalStateException("Test failure while loading (-Djello.examplePlugin.fail=load)");
        }
        context = ctx;

        chatMilestones = ctx.registerSetting(new BooleanSetting("Milestones in chat", "Says in chat when you pass a milestone", true));
        ctx.registerModule(StepCounter::new);
        ctx.registerHudElement(new StepsHud());
        ctx.registerCommand(new StepsCommand());
        ctx.registerSpotlightAction("reset", "Reset step counter", "Jello Example Plugin", StepCounter::reset);

        this.countFile = ctx.dataDir().resolve("blocks.txt");
        try {
            if (Files.exists(this.countFile)) {
                StepCounter.set(Double.parseDouble(Files.readString(this.countFile).trim()));
            }
        } catch (IOException | NumberFormatException exception) {
            ctx.logger().warn("Could not read {}", this.countFile, exception);
        }
        ctx.logger().info("Loaded; {} blocks walked so far", StepCounter.blocks());
    }

    @Override
    public void onEnable() {
        context.logger().info("Running");
    }

    @Override
    public void onDisable() {
        try {
            Files.writeString(this.countFile, Long.toString(StepCounter.blocks()));
        } catch (IOException exception) {
            context.logger().warn("Could not save {}", this.countFile, exception);
        }
        context.logger().info("Stopped");
    }
}

package com.example.jelloexample;

import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.plugin.api.JelloPlugin;
import com.mentalfrostbyte.jello.plugin.api.PluginContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * The Jello example plugin: a "Step Counter" module, a screen of its own ({@link StepsScreen}), a HUD line with the count,
 * a {@code .steps} command, a Spotlight action and three plugin settings (shown on its page in Jello Settings). The count
 * is kept in the plugin's data folder, saved every minute in the background.
 * <p>
 * Testing Jello's error handling: {@code -Djello.examplePlugin.fail=load} throws while loading, {@code =event} from
 * the module's tick listener, {@code =command} from {@code .steps}, {@code =screen} while drawing its screen and
 * {@code =task} from its background task. Jello turns the plugin off and keeps running.
 */
public final class ExamplePlugin implements JelloPlugin {
    static final String FAIL = System.getProperty("jello.examplePlugin.fail", "");

    static PluginContext context;
    static BooleanSetting chatMilestones;
    static NumberSetting<Float> teleportLimit;
    static ModeSetting units;

    private Path countFile;

    @Override
    public void onLoad(PluginContext ctx) {
        if (FAIL.equals("load")) {
            throw new IllegalStateException("Test failure while loading (-Djello.examplePlugin.fail=load)");
        }
        context = ctx;

        chatMilestones = ctx.registerSetting(new BooleanSetting("Milestones in chat", "Says in chat when you pass a milestone", true));
        teleportLimit = ctx.registerSetting(new NumberSetting<>("Longest step", "Longer moves are not counted", 2.0F, 1.0F, 10.0F, 0.5F));
        units = ctx.registerSetting(new ModeSetting("Units", "How the HUD line shows the distance", 0, "Blocks", "Kilometres"));
        ctx.registerModule(StepCounter::new);
        ctx.registerHudElement(new StepsHud());
        ctx.registerScreen("steps", "Steps", "How far you walked", StepsScreen::new);
        ctx.registerCommand(new StepsCommand());
        ctx.registerSpotlightAction("reset", "Reset step counter", "Starts counting from 0 again", StepCounter::reset);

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
        context.tasks().every(Duration.ofMinutes(1), this::save);
        if (FAIL.equals("task")) {
            context.tasks().after(Duration.ofSeconds(1), () -> {
                throw new IllegalStateException("Test failure in a task (-Djello.examplePlugin.fail=task)");
            });
        }
    }

    @Override
    public void onDisable() {
        this.save();
        context.logger().info("Stopped");
    }

    private synchronized void save() {
        try {
            Files.writeString(this.countFile, Long.toString(StepCounter.blocks()));
        } catch (IOException exception) {
            context.logger().warn("Could not save {}", this.countFile, exception);
        }
    }
}

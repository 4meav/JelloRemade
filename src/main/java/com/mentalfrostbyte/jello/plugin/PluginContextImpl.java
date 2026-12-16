package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.plugin.api.PluginContext;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.plugin.api.PluginModule;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Supplier;

/** The {@link PluginContext} handed to one plugin. Registrations are recorded on its {@link LoadedPlugin}. */
final class PluginContextImpl implements PluginContext {
    private final LoadedPlugin plugin;
    private final Logger logger;

    PluginContextImpl(LoadedPlugin plugin) {
        this.plugin = plugin;
        this.logger = LoggerFactory.getLogger("Jello/Plugin/" + plugin.info.id());
    }

    @Override
    public PluginInfo info() {
        return this.plugin.info;
    }

    @Override
    public Logger logger() {
        return this.logger;
    }

    @Override
    public void registerModule(Supplier<? extends PluginModule> factory) {
        this.plugin.moduleFactories.add(Objects.requireNonNull(factory, "factory"));
    }

    @Override
    public void registerHudElement(SigmaHudElement element) {
        this.plugin.hudElements.add(new GuardedHudElement(this.plugin, Objects.requireNonNull(element, "element")));
        if (this.plugin.running) {
            PluginManager.liveHud(this.plugin, true);
        }
    }

    @Override
    public void registerCommand(Command command) {
        Objects.requireNonNull(command, "command");
        PluginManager.addCommand(this.plugin, command);
    }

    @Override
    public void registerSpotlightAction(String key, String title, String subtitle, Runnable action) {
        PluginManager.addSpotlightAction(this.plugin, Objects.requireNonNull(key, "key"), Objects.requireNonNull(title, "title"),
                subtitle == null ? "" : subtitle, Objects.requireNonNull(action, "action"));
    }

    @Override
    public <T extends Setting<?>> T registerSetting(T setting) {
        Objects.requireNonNull(setting, "setting");
        this.plugin.settings.add(setting);
        PluginManager.loadSetting(this.plugin, setting);
        setting.addObserver(changed -> PluginManager.saveSettings(this.plugin));
        return setting;
    }

    @Override
    public void subscribe(Object listener) {
        Objects.requireNonNull(listener, "listener");
        if (!this.plugin.listeners.contains(listener)) {
            this.plugin.listeners.add(listener);
        }
        if (this.plugin.running) {
            EventBus.register(listener);
        }
    }

    @Override
    public void unsubscribe(Object listener) {
        this.plugin.listeners.remove(listener);
        EventBus.unregister(listener);
    }

    @Override
    public Path dataDir() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("jello").resolve("plugins").resolve(this.plugin.info.id());
        try {
            Files.createDirectories(dir);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return dir;
    }
}

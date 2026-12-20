package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.plugin.api.PluginContext;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.plugin.api.PluginModule;
import com.mentalfrostbyte.jello.plugin.api.PluginScreen;
import com.mentalfrostbyte.jello.plugin.api.PluginSecrets;
import com.mentalfrostbyte.jello.plugin.api.PluginTasks;
import com.mentalfrostbyte.jello.plugin.api.SeedOffer;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.vault.TokenVault;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Supplier;

/** The {@link PluginContext} handed to one plugin. Registrations are recorded on its {@link LoadedPlugin}. */
final class PluginContextImpl implements PluginContext {
    private final LoadedPlugin plugin;
    private final Logger logger;
    final PluginTasksImpl tasks;
    private final PluginTexts texts;
    private PluginSecrets secrets;

    PluginContextImpl(LoadedPlugin plugin) {
        this.plugin = plugin;
        this.logger = LoggerFactory.getLogger("Jello/Plugin/" + plugin.info.id());
        this.tasks = new PluginTasksImpl(plugin.info.id(), PluginManager::onClientThread,
                (what, exception) -> PluginManager.fail(plugin, "running " + what, exception));
        this.texts = new PluginTexts(plugin.info.id(), plugin.entrypoint.getProvider()::findPath);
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
        Path dir = JelloFolder.home().resolve("plugins").resolve(this.plugin.info.id());
        try {
            Files.createDirectories(dir);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return dir;
    }

    @Override
    public void registerScreen(String key, String title, String subtitle, Supplier<? extends PluginScreen> factory) {
        PluginManager.addScreen(this.plugin, Objects.requireNonNull(key, "key"), Objects.requireNonNull(title, "title"),
                subtitle == null ? "" : subtitle, Objects.requireNonNull(factory, "factory"));
    }

    @Override
    public void openScreen(String key) {
        PluginManager.openScreen(this.plugin, Objects.requireNonNull(key, "key"));
    }

    @Override
    public void openScreen(PluginScreen screen) {
        PluginManager.openScreen(this.plugin, Objects.requireNonNull(screen, "screen"));
    }

    @Override
    public void toast(Ui6Toast toast) {
        Objects.requireNonNull(toast, "toast");
        PluginManager.onClientThread(PluginManager.guarded(this.plugin, "showing a notification", () -> {
            toast.wrapCallbacks(body -> PluginManager.guarded(this.plugin, "a notification", body));
            Ui6Toasts.show(toast);
        }));
    }

    @Override
    public PluginTasks tasks() {
        return this.tasks;
    }

    @Override
    public synchronized PluginSecrets secrets() {
        if (this.secrets == null) {
            String name = this.plugin.info.name();
            this.secrets = new PluginSecretsImpl(this.plugin.info.id(), TokenVault.open("Jello plugin " + name, "Jello plugin: " + name));
        }
        return this.secrets;
    }

    @Override
    public String text(String key, String english, Object... args) {
        return JelloText.showKeys() ? key : this.texts.text(JelloText.language(), key, english, args);
    }

    @Override
    public SeedOffer offerWorldSeed(long seed) {
        boolean onServer = !SeedStore.isSingleplayer() && SeedStore.serverKey() != null;
        SeedOffer outcome = offer(onServer, Client.getInstance().clientMode == ClientMode.LEGIT,
                onServer ? SeedStore.current() : OptionalLong.empty(), seed);
        if (outcome == SeedOffer.SAVED) {
            SeedStore.set(seed);
            SeedWorld.preload();
        }
        this.logger.info("Offered a world seed: {}", outcome);
        return outcome;
    }

    static SeedOffer offer(boolean onServer, boolean legit, OptionalLong known, long seed) {
        if (!onServer) {
            return SeedOffer.NO_SERVER;
        }
        if (legit) {
            return SeedOffer.LEGIT;
        }
        if (known.isEmpty()) {
            return SeedOffer.SAVED;
        }
        return known.getAsLong() == seed ? SeedOffer.SAME : SeedOffer.KEPT;
    }
}

package com.mentalfrostbyte;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mentalfrostbyte.jello.managers.AccountManager;
import com.mentalfrostbyte.jello.managers.BotManager;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.managers.SoundManager;
import com.mentalfrostbyte.jello.managers.WaypointsManager;
import com.mentalfrostbyte.jello.managers.dev.StartupProbe;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.player.tracker.MinerTracker;
import com.mentalfrostbyte.jello.util.game.player.tracker.PlayerStateTracker;
import com.mentalfrostbyte.jello.util.game.player.tracker.SlotChangeTracker;
import com.mentalfrostbyte.jello.util.game.render.BlurEngine;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.newdawn.slick.opengl.Texture;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The client singleton: managers, the client mode and {@code jello/config.json}.
 * <p>
 * Lifecycle: {@link #start()} runs from {@link SigmaMod#onInitializeClient()} (inside {@code Minecraft.<init>}, before
 * the window exists), {@link #setupClient(ClientMode)} runs when the mode is picked on the mode-select screen, and
 * {@link #shutdown()} runs on {@code CLIENT_STOPPING}. {@link #moduleManager} is null until a mode is picked: hooks
 * should use the null-safe {@link #getModule(Class)} / {@link #isModuleEnabled(Class)}.
 */
public class Client {
    public static final Logger logger = LogManager.getLogger("Jello");

    /** The version every menu shows ("Jello 6.0.0"); keep it equal to {@code version} in gradle.properties. */
    public static final String RELEASE_TARGET = "6.0.0";
    public static final int BETA_ITERATION = 0;
    public static final String FULL_VERSION = RELEASE_TARGET + (BETA_ITERATION > 0 ? "b" + BETA_ITERATION : "");
    public static final String CONFIG_FILE = "config.json";

    private static Client instance;

    /**
     * Slick textures waiting to be freed on the render thread. Widgets hand them over from {@code finalize()} (the
     * GC thread), so this is a concurrent queue; the old {@code ArrayList} could throw a CME and leak.
     */
    private static final Queue<Texture> textureList = new ConcurrentLinkedQueue<>();

    /** Jello's folder in the game directory ({@link JelloFolder#dir()}, set in {@link #start()}). */
    public File file = new File(JelloFolder.NAME);
    public ClientMode clientMode = ClientMode.INDETERMINATE;
    public JsonObject config = new JsonObject();
    /** True when there was no readable {@code config.json} at startup. */
    public boolean freshConfig;

    /** Null until a mode is picked ({@link #setupClient(ClientMode)}). */
    public ModuleManager moduleManager;
    // The managers below are created in start() and are never null afterwards.
    public GuiManager guiManager;
    public BotManager botManager;
    public CommandManager commandManager;
    public FriendManager friendManager;
    public MusicManager musicManager;
    public SoundManager soundManager;
    public NotificationManager notificationManager;
    public AccountManager accountManager;
    public PlayerStateTracker playerTracker;
    /** The old client declared it but never created it, so its listener never ran. */
    public SlotChangeTracker slotChangeTracker;
    public WaypointsManager waypointsManager;
    public BlurEngine blurEngine;
    public MinerTracker minerTracker;

    public static boolean dontRenderHand = false;
    public boolean loading = true;

    public static Client getInstance() {
        Client client = instance;
        if (client == null) {
            synchronized (Client.class) {
                client = instance;
                if (client == null) {
                    instance = client = new Client();
                }
            }
        }
        return client;
    }

    /**
     * Reads {@code jello/config.json} and creates the managers, in the old client's order. Window-dependent work
     * (cursors, title, blur) belongs to the managers' own post-window hooks.
     */
    public void start() {
        logger.info("Initializing...");

        Path dir = JelloFolder.dir();
        this.file = dir.toFile();
        try {
            Files.createDirectories(dir);
            JsonObject loaded = ConfigIO.read(dir.resolve(CONFIG_FILE));
            this.freshConfig = loaded == null;
            this.config = loaded != null ? loaded : new JsonObject();
        } catch (IOException exception) {
            logger.error("Could not read {}", CONFIG_FILE, exception);
            this.freshConfig = true;
            this.config = new JsonObject();
        }

        StartupProbe.mark("start: config.json");
        // The old order (ViaManager and JelloAI are dropped: ViaFabricPlus and later work).
        this.guiManager = new GuiManager();
        this.botManager = new BotManager();
        this.botManager.init();
        StartupProbe.mark("start: botManager");
        this.commandManager = new CommandManager();
        this.commandManager.init();
        StartupProbe.mark("start: commandManager");
        this.friendManager = new FriendManager();
        this.friendManager.init();
        StartupProbe.mark("start: friendManager");
        this.musicManager = new MusicManager();
        this.musicManager.init();
        StartupProbe.mark("start: musicManager");
        this.soundManager = new SoundManager();
        this.soundManager.init();
        StartupProbe.mark("start: soundManager");
        this.notificationManager = new NotificationManager();
        this.notificationManager.init();
        StartupProbe.mark("start: notificationManager");
        this.accountManager = new AccountManager();
        this.accountManager.init();
        StartupProbe.mark("start: accountManager");
        this.playerTracker = new PlayerStateTracker();
        this.playerTracker.init();
        StartupProbe.mark("start: playerTracker");
        this.slotChangeTracker = new SlotChangeTracker();
        this.slotChangeTracker.init();
        StartupProbe.mark("start: slotChangeTracker");
        this.waypointsManager = new WaypointsManager();
        this.waypointsManager.init();
        StartupProbe.mark("start: waypointsManager");
        this.blurEngine = new BlurEngine();
        this.blurEngine.init();
        StartupProbe.mark("start: blurEngine");
        this.minerTracker = new MinerTracker();
        this.minerTracker.init();
        StartupProbe.mark("start: minerTracker");
        logger.info("Initialized.");
    }

    /**
     * Applies the picked mode: builds the module list for it and loads module state and keybinds from the config.
     * Calling it again (a runtime mode switch) first takes the previous modules off the event bus.
     */
    public void setupClient(ClientMode mode) {
        if (this.moduleManager != null) {
            this.moduleManager.reset();
        }

        this.clientMode = mode;
        this.moduleManager = new ModuleManager();

        // The old client called guiManager.useClassic()/useJello() here; GuiManager now follows clientMode itself.

        StartupProbe.mark("setupClient: begin");
        this.moduleManager.register(mode);
        StartupProbe.mark("setupClient: register");
        this.moduleManager.loadProfileFromJSON(this.config, this.freshConfig);
        StartupProbe.mark("setupClient: loadProfileFromJSON");
    }

    /**
     * Saves UI layout, module state and keybinds, then writes {@code config.json}.
     */
    public void shutdown() {
        logger.info("Shutting down...");
        this.saveClientData();
        logger.info("Done.");
    }

    /**
     * Collects the current state into {@link #config} and writes {@code config.json} atomically.
     */
    public void saveClientData() {
        try {
            if (this.guiManager != null) {
                this.guiManager.getUIConfig(this.config);
            }
            if (this.moduleManager != null) {
                this.moduleManager.saveAll(this.config);
            }

            ConfigIO.write(this.file.toPath().resolve(CONFIG_FILE), this.config);
        } catch (IOException | RuntimeException exception) {
            logger.error("Unable to save {}", CONFIG_FILE, exception);
        }
    }

    /**
     * Queues a Slick texture to be freed on the render thread (old signature). Safe to call from any thread,
     * including {@code finalize()}.
     */
    public void addTexture(Texture texture) {
        if (texture != null) {
            textureList.add(texture);
        }
    }

    /**
     * Frees the textures queued by {@link #addTexture(Texture)}. Render thread only: called once per frame by the
     * core frame hook. A failing release is logged and does not stop the others.
     */
    public static void releaseTextures() {
        Texture texture;
        while ((texture = textureList.poll()) != null) {
            try {
                texture.release();
            } catch (RuntimeException exception) {
                logger.error("Could not release texture {}", texture.getTextureRef(), exception);
            }
        }
    }

    /** The notification manager; null only before {@link #start()}. */
    public NotificationManager getNotificationManager() {
        return this.notificationManager;
    }

    /**
     * Null-safe module lookup for hooks: null before a mode is picked or when the module is not registered.
     */
    public <T extends Module> T getModule(Class<T> type) {
        ModuleManager manager = this.moduleManager;
        return manager != null ? manager.getModuleByClass(type) : null;
    }

    /**
     * Null-safe enabled check for hooks.
     */
    public boolean isModuleEnabled(Class<? extends Module> type) {
        Module module = this.getModule(type);
        return module != null && module.isEnabled();
    }
}

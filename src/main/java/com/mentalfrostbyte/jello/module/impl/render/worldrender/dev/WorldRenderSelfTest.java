package com.mentalfrostbyte.jello.module.impl.render.worldrender.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.Chams;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EntityOwner;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.ItemESP;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.SkeletonESP;
import com.mentalfrostbyte.jello.module.impl.world.NewChunks;
import com.mentalfrostbyte.jello.module.impl.render.BlockSelection;
import com.mentalfrostbyte.jello.module.impl.render.BreakIndicators;
import com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs;
import com.mentalfrostbyte.jello.module.impl.render.TunnelESP;
import com.mentalfrostbyte.jello.module.impl.render.HoleESP;
import com.mentalfrostbyte.jello.module.impl.render.VoidESP;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.module.impl.render.LightOverlay;
import com.mentalfrostbyte.jello.module.impl.render.LogoutSpots;
import com.mentalfrostbyte.jello.module.impl.render.Projectiles;
import com.mentalfrostbyte.jello.module.impl.render.Search;
import com.mentalfrostbyte.jello.module.impl.render.Tracers;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.render.XRay;
import com.mentalfrostbyte.jello.module.impl.render.jello.ESP;
import com.mentalfrostbyte.jello.module.impl.render.jello.NameTags;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.tags.BlockTags;
import com.mentalfrostbyte.jello.module.impl.render.TrailFinder;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import com.mentalfrostbyte.jello.module.impl.render.jello.nametags.FurnaceTracker;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.phys.BlockHitResult;
import java.util.function.Predicate;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.io.File;
import java.io.IOException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Dev-only check of lane M4's modules. Run with {@code SIGMA_M4_TEST_OUT=<folder>} (and {@code SIGMA_M4_TEST_WORLD}, default
 * m4-test) and {@code ./gradlew runClient}, without quick play: on the title screen it toggles every M4 module and mode
 * and holds them on for a while (no listener may throw), then opens the world. In the world it builds a small arena in front
 * of the player (a creeper, a cow, a client-side fake player, a husk behind a stone wall with a diamond ore in it,
 * storage blocks), toggles each module through the normal {@code setState} path, saves a screenshot per step, writes
 * PASS/FAIL lines to {@code results.txt} and closes the game. Without the variable, or outside a development
 * environment, it does nothing.
 */
public final class WorldRenderSelfTest {
    private static final @Nullable String OUT = System.getenv("SIGMA_M4_TEST_OUT");
    public static final boolean ENABLED = OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WARMUP_TICKS = 100;
    private static final UUID FAKE_ID = UUID.fromString("5191a5e0-0000-4000-8000-00000000a4a4");

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static int inWorldTicks;
    /** The world the self-test opens after the title-screen phase ({@code SIGMA_M4_TEST_WORLD}, default m4-test). */
    private static final String WORLD = System.getenv().getOrDefault("SIGMA_M4_TEST_WORLD", "m4-test");
    private static final int NO_WORLD_HOLD_TICKS = 20;
    private static final List<Class<? extends Module>> M4_MODULES = List.of(Breadcrumbs.class, ChestESP.class,
            LightOverlay.class, LogoutSpots.class, Projectiles.class, Search.class, Tracers.class, XRay.class, ESP.class,
            NameTags.class, NewChunks.class, HoleESP.class, VoidESP.class, BreakIndicators.class, BlockSelection.class,
            TunnelESP.class, TrailFinder.class, ItemESP.class, Chams.class, SkeletonESP.class, EntityOwner.class);
    /** Helpers M4 modules put on the event bus, and their mode modules, by package. */
    private static final List<String> M4_PACKAGES = List.of("com.mentalfrostbyte.jello.module.impl.render.classic.esp.",
            "com.mentalfrostbyte.jello.module.impl.render.jello.esp.", "com.mentalfrostbyte.jello.module.impl.render.chestesp.",
            "com.mentalfrostbyte.jello.module.impl.render.worldrender.", "com.mentalfrostbyte.jello.module.impl.render.entityesp.",
            "com.mentalfrostbyte.jello.module.impl.render.jello.nametags.", "com.mentalfrostbyte.jello.module.impl.render.projectiles.");

    private enum NoWorld { WAITING, HOLDING, DONE }

    private static NoWorld noWorld = NoWorld.WAITING;
    private static final List<Module> noWorldModules = new ArrayList<>();
    private static final List<String> noWorldMissing = new ArrayList<>();
    private static final List<String> holdFailures = new ArrayList<>();
    private static final Map<String, Integer> LISTENER_ERRORS = new LinkedHashMap<>();
    private static @Nullable AbstractAppender listenerWatch;
    private static int holdVariant;
    private static int holdVariants;
    private static int holdTicks;
    private static int stepIndex;
    private static int waited;
    private static boolean backupSkipped;
    private static @Nullable RemotePlayer fake;
    private static @Nullable BlockPos furnace;
    private static @Nullable BlockPos voidGap;
    private static @Nullable BlockPos breakPos;
    private static BlockPos trailStart = BlockPos.ZERO;
    private static final BlockEventProbe PROBE = new BlockEventProbe();

    /** Counts EventRenderBlocks (chunk-build threads) and how many of them XRay cancelled. */
    public static final class BlockEventProbe {
        final AtomicInteger seen = new AtomicInteger();
        final AtomicInteger hidden = new AtomicInteger();

        @EventTarget
        @LowestPriority
        public void onRenderBlocks(EventRenderBlocks event) {
            this.seen.incrementAndGet();
            if (event.isCancelled()) {
                this.hidden.incrementAndGet();
            }
        }
    }

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private WorldRenderSelfTest() {
    }

    static {
        if (ENABLED) {
            buildSteps();
        }
    }

    /** End of every client tick. */
    public static void tick(Minecraft mc) {
        if (mc.gui.screen() instanceof BackupConfirmScreen backup) {
            skipBackup(backup);
            return;
        }
        if (noWorld != NoWorld.DONE) {
            noWorldTick(mc);
            if (noWorld != NoWorld.DONE) {
                return;
            }
        }
        if (mc.player == null || mc.level == null || stepIndex >= STEPS.size() || ++inWorldTicks < WARMUP_TICKS) {
            return;
        }
        Step step = STEPS.get(stepIndex);
        if (waited++ < step.delay()) {
            return;
        }
        waited = 0;
        stepIndex++;
        try {
            step.action().accept(mc);
        } catch (RuntimeException exception) {
            record(false, "step " + stepIndex + " threw " + exception);
            LOGGER.error("[M4 self-test] step {} failed", stepIndex, exception);
        }
    }

    /**
     * The title-screen phase, before the world: {@link #noWorldToggles} once, then every M4 module held on for
     * {@link #NO_WORLD_HOLD_TICKS} ticks per mode pass, then the test world is opened. The event bus logs and swallows a
     * listener's exception, so the phase watches its log for them: none of an M4 listener may throw.
     */
    private static void noWorldTick(Minecraft mc) {
        if (noWorld == NoWorld.WAITING) {
            if (mc.level != null || mc.player != null) {
                record(false, "no world: the title-screen phase did not run (a world was already loading; launch without"
                        + " --quickPlaySingleplayer)");
                noWorld = NoWorld.DONE;
                return;
            }
            if (mc.gui.overlay() != null || mc.gui.screen() == null) {
                return;
            }
            if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                Client.getInstance().setupClient(ClientMode.JELLO);
            }
            mc.options.pauseOnLostFocus = false;
            noWorldModules.clear();
            for (Class<? extends Module> type : M4_MODULES) {
                Module module = Client.getInstance().getModule(type);
                if (module == null) {
                    noWorldMissing.add(type.getSimpleName());
                } else {
                    noWorldModules.add(module);
                }
            }
            // Classic mode's ESP (its 2D and Vanilla modes exist only there), unregistered, as the Classic client has it.
            noWorldModules.add(new com.mentalfrostbyte.jello.module.impl.render.classic.ESP());
            watchListenerErrors(true);
            // Positive control: the watch must see a listener exception the event bus swallows.
            WatchControl control = new WatchControl();
            EventBus.register(control);
            EventBus.call(new WatchControlEvent());
            EventBus.unregister(control);
            noWorldToggles();
            holdVariants = 1;
            for (Module module : noWorldModules) {
                if (module instanceof ModuleWithModuleSettings container) {
                    holdVariants = Math.max(holdVariants, container.modeSetting.getAvailableModes().size());
                }
            }
            holdVariant = 0;
            holdTicks = 0;
            holdNoWorld(0);
            noWorld = NoWorld.HOLDING;
            return;
        }
        if (++holdTicks < NO_WORLD_HOLD_TICKS) {
            return;
        }
        setAllNoWorld(false, "off");
        if (++holdVariant < holdVariants) {
            holdNoWorld(holdVariant);
            holdTicks = 0;
            return;
        }
        finishNoWorld();
        noWorld = NoWorld.DONE;
        LOGGER.info("[M4 self-test] opening world {}", WORLD);
        mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
    }

    /** Each M4 module on and off, each mode of a mode container too, as the ClickGUI can on the title screen. */
    private static void noWorldToggles() {
        List<String> failures = new ArrayList<>();
        int toggles = 0;
        for (Module module : noWorldModules) {
            if (module instanceof ModuleWithModuleSettings container) {
                int original = container.modeSetting.getModeIndex();
                for (int i = 0; i < container.modeSetting.getAvailableModes().size(); i++) {
                    container.modeSetting.setModeByIndex(i);
                    toggleWithoutWorld(module, module.getName() + " " + container.modeSetting.getCurrentValue(), failures);
                    toggles++;
                }
                container.modeSetting.setModeByIndex(original);
            } else {
                toggleWithoutWorld(module, module.getName(), failures);
                toggles++;
            }
        }
        record(failures.isEmpty() && noWorldMissing.isEmpty(), "no world: every M4 module and mode toggles before a world"
                + " loads (" + toggles + " toggles, Classic ESP included" + (failures.isEmpty() ? "" : ", threw: "
                + String.join("; ", failures)) + (noWorldMissing.isEmpty() ? "" : ", not registered: "
                + String.join(", ", noWorldMissing)) + ")");
    }

    private static void toggleWithoutWorld(Module module, String name, List<String> failures) {
        try {
            module.setEnabled(true);
            module.setEnabled(false);
        } catch (Throwable throwable) {
            failures.add(name + " " + throwable.getClass().getSimpleName());
            LOGGER.error("[M4 self-test] {} threw with no world", name, throwable);
            try {
                module.setEnabled(false);
            } catch (Throwable ignored) {
                // Already reported.
            }
        }
    }

    /** Containers to mode {@code variant} (or their last), then every M4 module on, kept on while the title screen ticks. */
    private static void holdNoWorld(int variant) {
        for (Module module : noWorldModules) {
            if (module instanceof ModuleWithModuleSettings container) {
                container.modeSetting.setModeByIndex(Math.min(variant, container.modeSetting.getAvailableModes().size() - 1));
            }
        }
        setAllNoWorld(true, "on");
    }

    private static void setAllNoWorld(boolean enabled, String what) {
        for (Module module : noWorldModules) {
            try {
                module.setEnabled(enabled);
            } catch (Throwable throwable) {
                holdFailures.add(module.getName() + " " + what + " " + throwable.getClass().getSimpleName());
                LOGGER.error("[M4 self-test] {} {} threw with no world", module.getName(), what, throwable);
            }
        }
    }

    private static void finishNoWorld() {
        watchListenerErrors(false);
        for (Module module : noWorldModules) {
            if (module instanceof ModuleWithModuleSettings container) {
                container.modeSetting.setModeByIndex(0);
            }
        }
        List<String> ours = new ArrayList<>();
        List<String> others = new ArrayList<>();
        boolean controlSeen = false;
        synchronized (LISTENER_ERRORS) {
            for (Map.Entry<String, Integer> entry : LISTENER_ERRORS.entrySet()) {
                if (entry.getKey().startsWith(WatchControl.class.getName() + "#")) {
                    controlSeen = true;
                } else {
                    (isM4Listener(entry.getKey()) ? ours : others).add(entry.getKey() + " x" + entry.getValue());
                }
            }
        }
        if (!controlSeen) {
            ours.add("listener watch control not seen (the check is blind)");
        }
        if (!others.isEmpty()) {
            LOGGER.info("[M4 self-test] INFO no world: other lanes' listeners threw on the title screen: {}",
                    String.join("; ", others));
        }
        List<String> failures = new ArrayList<>(holdFailures);
        failures.addAll(ours);
        record(failures.isEmpty(), "no world: every M4 module and mode stays on " + NO_WORLD_HOLD_TICKS
                + " title-screen ticks (" + holdVariants + " mode passes, " + noWorldModules.size() + " modules"
                + (failures.isEmpty() ? ", 0 listener errors; watch control seen)" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** Counts the event bus's "Exception from listener" errors (it logs and swallows them) while on. */
    private static void watchListenerErrors(boolean on) {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        LoggerConfig root = context.getConfiguration().getRootLogger();
        if (on) {
            listenerWatch = new AbstractAppender("M4NoWorldWatch", null, null, true, Property.EMPTY_ARRAY) {
                @Override
                public void append(LogEvent event) {
                    String message = event.getMessage().getFormattedMessage();
                    if (message.startsWith("Exception from listener: ")) {
                        Throwable thrown = event.getThrown();
                        String what = message.substring("Exception from listener: ".length())
                                + (thrown == null ? "" : " " + thrown.getClass().getSimpleName());
                        synchronized (LISTENER_ERRORS) {
                            LISTENER_ERRORS.merge(what, 1, Integer::sum);
                        }
                    }
                }
            };
            listenerWatch.start();
            root.addAppender(listenerWatch, Level.ERROR, null);
        } else if (listenerWatch != null) {
            root.removeAppender(listenerWatch.getName());
            listenerWatch.stop();
            listenerWatch = null;
        }
        context.updateLoggers();
    }

    /** A listener of an M4 module, of one of its modes or of an M4 helper, by its owner class name. */
    private static boolean isM4Listener(String what) {
        String owner = what.substring(0, Math.max(0, what.indexOf('#')));
        for (String pkg : M4_PACKAGES) {
            if (owner.startsWith(pkg)) {
                return true;
            }
        }
        for (Module module : noWorldModules) {
            String type = module.getClass().getName();
            if (owner.equals(type) || owner.startsWith(type + "$")) {
                return true;
            }
        }
        return false;
    }

    /** Fired only by the no-world check's control. */
    public static final class WatchControlEvent extends team.sdhq.eventBus.Event {
    }

    /** Throws from a listener once, so the no-world check proves it sees what the event bus logs and swallows. */
    public static final class WatchControl {
        @EventTarget
        public void onControl(WatchControlEvent event) {
            throw new IllegalStateException("M4 no-world check: listener-watch control (expected)");
        }
    }

    /** A world copied from another worktree opens on the backup prompt; answer it once ("skip and join"). */
    private static void skipBackup(BackupConfirmScreen backup) {
        if (backupSkipped) {
            return;
        }
        backupSkipped = true;
        try {
            Field listener = BackupConfirmScreen.class.getDeclaredField("onProceed");
            listener.setAccessible(true);
            ((BackupConfirmScreen.Listener) listener.get(backup)).proceed(false, false);
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("[M4 self-test] could not skip the backup prompt", exception);
        }
    }

    private static void buildSteps() {
        then(0, mc -> {
            if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                Client.getInstance().setupClient(ClientMode.JELLO);
            }
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            command(mc, "gamerule send_command_feedback false");
            command(mc, "gamemode creative @a");
            command(mc, "time set noon");
            command(mc, "weather clear");
            command(mc, "kill @e[type=!player]");
            command(mc, "tp @a ~ ~ ~ 0 0");
        });
        then(10, mc -> {
            command(mc, "execute as @p at @p run fill ^-6 ^-1 ^1 ^6 ^-1 ^12 grass_block");
            command(mc, "execute as @p at @p run fill ^-6 ^ ^1 ^6 ^5 ^12 air");
            command(mc, "execute as @p at @p run fill ^-1 ^ ^8 ^1 ^2 ^8 stone");
            command(mc, "execute as @p at @p run setblock ^ ^1 ^8 diamond_ore");
            command(mc, "execute as @p at @p run summon creeper ^2.5 ^ ^5 {NoAI:1b,Silent:1b}");
            command(mc, "execute as @p at @p run summon cow ^-2.5 ^ ^5 {NoAI:1b,Silent:1b}");
            command(mc, "execute as @p at @p run summon husk ^ ^ ^10 {NoAI:1b,Silent:1b}");
            command(mc, "execute as @p at @p run setblock ^4 ^ ^3 chest");
            command(mc, "execute as @p at @p run setblock ^-4 ^ ^3 trapped_chest");
            command(mc, "execute as @p at @p run setblock ^5 ^ ^7 ender_chest");
            command(mc, "execute as @p at @p run setblock ^-5 ^ ^7 barrel");
        });
        then(20, mc -> {
            Vec3 at = mc.player.position().add(0.0, 0.0, 4.0);
            RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(FAKE_ID, "SigmaTester"));
            player.setId(-4242);
            player.snapTo(at.x, at.y, at.z, 180.0F, 0.0F);
            player.setYHeadRot(180.0F);
            player.setYBodyRot(180.0F);
            mc.level.addEntity(player);
            fake = player;
            mc.player.setXRot(12.0F);
        });
        then(40, mc -> {
            mc.gui.toastManager().clear();
            check(find(mc, EntityTypes.CREEPER) != null && find(mc, EntityTypes.COW) != null && find(mc, EntityTypes.HUSK) != null,
                    "mob targets spawned");
            check(fake != null && fake.isAlive() && fake.tickCount > 30, "fake player present and ticking");
            shot("01-baseline");
        });

        // ESP (Jello): Vanilla, Shadow, Sims, Box Outline.
        then(1, mc -> {
            setValue(ESP.class, "Show Mobs", true);
            setValue(ESP.class, "Show Passives", true);
            setValue(ESP.class, "Type", "Vanilla");
            module(ESP.class).setState(true);
        });
        then(20, mc -> {
            check(EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "vanilla: creeper glows (Show Mobs)");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.COW), false), "vanilla: cow glows (Show Passives)");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.HUSK), false), "vanilla: husk behind the wall glows");
            check(EntityGlow.isGlowing(fake, false), "vanilla: fake player glows");
            check(!EntityGlow.isGlowing(mc.player, false), "vanilla: own player does not glow");
            shot("02-esp-vanilla");
        });
        then(1, mc -> setValue(ESP.class, "Type", "Shadow"));
        then(20, mc -> {
            check(EntityGlow.isGlowing(fake, false), "shadow: fake player glows (outline + mask)");
            check(!EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "shadow: players only");
            shot("03-esp-shadow");
        });
        then(1, mc -> setValue(ESP.class, "Type", "Sims"));
        then(20, mc -> {
            check(!EntityGlow.isGlowing(fake, false), "sims: glow cleared after switching away from Shadow");
            shot("04-esp-sims");
        });
        then(1, mc -> setValue(ESP.class, "Type", "Box Outline"));
        then(20, mc -> shot("05-esp-box-outline"));
        then(1, mc -> module(ESP.class).setState(false));

        // ChestESP: Outline, then Box with barrels.
        then(5, mc -> {
            setValue(ChestESP.class, "Show Barrels", false);
            setValue(ChestESP.class, "Type", "Outline");
            module(ChestESP.class).setState(true);
            ChestESP storage = (ChestESP) module(ChestESP.class);
            long shown = BlockEntityTracker.loaded().stream().filter(be -> storage.colorFor(be) != 0).count();
            check(shown >= 3, "chestesp: " + shown + " storage blocks to draw (chest, trapped chest, ender chest)");
        });
        then(20, mc -> shot("06-chestesp-outline"));
        then(1, mc -> {
            setValue(ChestESP.class, "Show Barrels", true);
            setValue(ChestESP.class, "Type", "Box");
        });
        then(20, mc -> shot("07-chestesp-box-barrels"));
        then(1, mc -> module(ChestESP.class).setState(false));

        // NameTags on the fake player (with the item row) and on a furnace the player opened.
        then(5, mc -> {
            setValue(NameTags.class, "Items", true);
            module(NameTags.class).setState(true);
            fake.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
            fake.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            fake.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            fake.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.GOLDEN_BOOTS));
            fake.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            command(mc, "execute as @p at @p rotated ~ 0 run setblock ^2 ^ ^3 furnace[facing=north]{Items:[{Slot:2b,id:\"minecraft:iron_ingot\",count:5}]}");
        });
        then(10, mc -> {
            furnace = nearest(mc, pos -> mc.level.getBlockState(pos).getBlock() instanceof AbstractFurnaceBlock);
            check(furnace != null, "nametags: furnace placed");
            if (furnace != null) {
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(furnace), Direction.NORTH, furnace, false));
            }
        });
        then(10, mc -> {
            check(mc.player.containerMenu instanceof AbstractFurnaceMenu, "nametags: furnace opened");
            mc.player.closeContainer();
        });
        then(10, mc -> {
            NameTags tags = (NameTags) module(NameTags.class);
            FurnaceTracker tracker = furnace == null ? null : tags.furnaceTrackers.get(furnace);
            ItemStack output = tracker == null ? null : tracker.refreshOutput();
            check(output != null && output.is(Items.IRON_INGOT) && output.getCount() == 5,
                    "nametags: furnace panel tracks its output (" + output + ")");
            shot("08-nametags");
        });
        then(1, mc -> {
            if (furnace != null) {
                command(mc, "setblock " + furnace.getX() + " " + furnace.getY() + " " + furnace.getZ() + " air");
            }
            setValue(NameTags.class, "Items", false);
            module(NameTags.class).setState(false);
            mc.player.setYRot(-35.0F);
            module(Tracers.class).setState(true);
        });
        then(20, mc -> shot("09-tracers"));
        then(1, mc -> {
            module(Tracers.class).setState(false);
            mc.player.setYRot(0.0F);
        });

        // Search on the diamond ore inside the wall.
        then(5, mc -> {
            setValue(Search.class, "Blocks", new ArrayList<>(List.of(Blocks.DIAMOND_ORE, Blocks.CHEST)));
            module(Search.class).setState(true);
        });
        then(60, mc -> shot("10-search"));
        then(1, mc -> module(Search.class).setState(false));

        // XRay: first the chunk-build hook it needs (lane A), then the module itself unless still @InDevelopment.
        then(5, mc -> {
            if (XRay.class.isAnnotationPresent(InDevelopment.class)) {
                skip("xray: @InDevelopment, checking only the EventRenderBlocks hook");
            } else {
                module(XRay.class).setState(true);
            }
            EventBus.register(PROBE);
            BlockPos p = mc.player.blockPosition();
            mc.levelExtractor.setBlocksDirty(p.getX() - 32, p.getY() - 32, p.getZ() - 32, p.getX() + 32, p.getY() + 32, p.getZ() + 32);
        });
        then(100, mc -> {
            check(PROBE.seen.get() > 0, "xray: EventRenderBlocks fired " + PROBE.seen.get() + " times during chunk builds");
            if (module(XRay.class).isEnabled()) {
                check(PROBE.hidden.get() > 0, "xray: XRay hid " + PROBE.hidden.get() + " non-listed faces");
                shot("11-xray");
            }
        });
        then(1, mc -> {
            EventBus.unregister(PROBE);
            module(XRay.class).setState(false);
        });

        // Projectiles with a snowball, aiming a little up.
        then(40, mc -> {
            command(mc, "item replace entity @a weapon.mainhand with snowball");
            mc.player.setXRot(-8.0F);
            module(Projectiles.class).setState(true);
        });
        then(20, mc -> shot("12-projectiles"));
        then(1, mc -> {
            module(Projectiles.class).setState(false);
            command(mc, "item replace entity @a weapon.mainhand with air");
            mc.player.setXRot(12.0F);
        });

        // LightOverlay at noon in the open: every grass top is night-spawnable (yellow).
        then(5, mc -> {
            setValue(LightOverlay.class, "Mode", "Cross");
            module(LightOverlay.class).setState(true);
        });
        then(30, mc -> shot("13-lightoverlay-cross"));
        then(1, mc -> setValue(LightOverlay.class, "Mode", "Box"));
        then(20, mc -> shot("14-lightoverlay-box"));
        then(1, mc -> module(LightOverlay.class).setState(false));

        // LogoutSpots: the fake player leaves the tab list and is removed.
        then(5, mc -> module(LogoutSpots.class).setState(true));
        then(10, mc -> {
            EventBus.call(new EventReceivePacket(new ClientboundPlayerInfoRemovePacket(List.of(FAKE_ID))));
            mc.level.removeEntity(fake.getId(), Entity.RemovalReason.DISCARDED);
        });
        then(20, mc -> {
            boolean waypoint = WaypointStore.current().all().stream()
                    .anyMatch(w -> w.type() == Waypoint.Type.LOGOUT && w.name().equals("SigmaTester logout"));
            check(waypoint, "logoutspots: LOGOUT waypoint added");
            shot("15-logoutspots");
        });
        then(1, mc -> module(LogoutSpots.class).setState(false));

        // HoleESP: a bedrock hole on the right, an obsidian hole on the left, in the floor four blocks ahead.
        then(1, mc -> {
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^-2 ^3 ^-2 ^-1 ^5 bedrock");
            command(mc, "execute as @p at @p rotated ~ 0 run setblock ^-3 ^-1 ^4 air");
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^2 ^-2 ^3 ^4 ^-1 ^5 obsidian");
            command(mc, "execute as @p at @p rotated ~ 0 run setblock ^3 ^-1 ^4 air");
            module(HoleESP.class).setState(true);
            mc.player.setXRot(35.0F);
        });
        then(25, mc -> {
            HoleESP holes = (HoleESP) module(HoleESP.class);
            long bedrock = holes.holes().stream().filter(HoleESP.Hole::bedrock).count();
            long obsidian = holes.holes().size() - bedrock;
            check(bedrock >= 1 && obsidian >= 1, "holeesp: " + bedrock + " bedrock and " + obsidian + " obsidian holes");
            shot("17-holeesp");
        });
        then(1, mc -> {
            module(HoleESP.class).setState(false);
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^-2 ^3 ^4 ^-2 ^5 dirt");
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^-1 ^3 ^4 ^-1 ^5 grass_block");
        });

        // VoidESP: break the bedrock floor 6 blocks ahead, look straight down.
        then(1, mc -> {
            voidGap = new BlockPos(mc.player.getBlockX(), mc.level.getMinY(), mc.player.getBlockZ() + 6);
            command(mc, "setblock " + voidGap.getX() + " " + voidGap.getY() + " " + voidGap.getZ() + " air");
            module(VoidESP.class).setState(true);
            mc.player.setXRot(80.0F);
        });
        then(30, mc -> {
            check(((VoidESP) module(VoidESP.class)).gaps().contains(voidGap), "voidesp: gap in the bedrock floor at " + voidGap.toShortString());
            shot("18-voidesp");
        });
        then(1, mc -> {
            module(VoidESP.class).setState(false);
            command(mc, "setblock " + voidGap.getX() + " " + voidGap.getY() + " " + voidGap.getZ() + " bedrock");
            mc.player.setXRot(12.0F);
        });

        // BreakIndicators: another player (id 4242) at stage 6 on the wall's diamond ore, then stopping.
        then(1, mc -> {
            breakPos = nearest(mc, pos -> mc.level.getBlockState(pos).is(Blocks.DIAMOND_ORE));
            module(BreakIndicators.class).setState(true);
            if (breakPos != null) {
                EventBus.call(new EventReceivePacket(new ClientboundBlockDestructionPacket(4242, breakPos, 6)));
            }
        });
        then(10, mc -> {
            BreakIndicators indicators = (BreakIndicators) module(BreakIndicators.class);
            BreakIndicators.Break shown = indicators.breaks().get(4242);
            check(shown != null && shown.stage() == 6, "breakindicators: stage 6 shown on " + breakPos);
            shot("19-breakindicators");
            if (breakPos != null) {
                EventBus.call(new EventReceivePacket(new ClientboundBlockDestructionPacket(4242, breakPos, -1)));
            }
            check(indicators.breaks().isEmpty(), "breakindicators: cleared when the break stops");
        });
        then(1, mc -> module(BreakIndicators.class).setState(false));

        // BlockSelection: look down at the floor.
        then(1, mc -> {
            module(BlockSelection.class).setState(true);
            mc.player.setXRot(60.0F);
        });
        then(10, mc -> {
            check(BlockSelection.targetBounds() != null && BlockSelection.hidesVanillaOutline(),
                    "blockselection: target outlined, vanilla outline hidden");
            shot("20-blockselection");
        });
        then(1, mc -> {
            module(BlockSelection.class).setState(false);
            mc.player.setXRot(12.0F);
        });

        // TunnelESP: a stone mass behind the wall with a 1x2 and a 2x1 tunnel, 8 long.
        then(1, mc -> {
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^-1 ^14 ^4 ^3 ^22 stone");
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-2 ^ ^14 ^-2 ^1 ^21 air");
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^1 ^1 ^14 ^2 ^1 ^21 air");
            module(TunnelESP.class).setState(true);
        });
        then(60, mc -> {
            List<AABB> runs = ((TunnelESP) module(TunnelESP.class)).allTunnels();
            long walking = runs.stream().filter(box -> box.getYsize() == 2 && Math.min(box.getXsize(), box.getZsize()) == 1
                    && Math.max(box.getXsize(), box.getZsize()) >= 8).count();
            long wide = runs.stream().filter(box -> box.getYsize() == 1 && Math.min(box.getXsize(), box.getZsize()) == 2
                    && Math.max(box.getXsize(), box.getZsize()) >= 8).count();
            check(walking >= 1 && wide >= 1, "tunnelesp: " + walking + " 1x2 and " + wide + " 2x1 tunnels (" + runs.size() + " runs in range)");
            shot("21-tunnelesp");
        });
        then(1, mc -> {
            module(TunnelESP.class).setState(false);
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^ ^14 ^4 ^3 ^22 air");
            command(mc, "execute as @p at @p rotated ~ 0 run fill ^-4 ^-1 ^14 ^4 ^-1 ^22 sand");
        });

        // Breadcrumbs: walk backwards so the trail is in view.
        then(5, mc -> {
            module(Breadcrumbs.class).setState(true);
            mc.options.keyDown.setDown(true);
        });
        then(25, mc -> mc.options.keyDown.setDown(false));
        then(10, mc -> shot("16-breadcrumbs"));
        then(1, mc -> module(Breadcrumbs.class).setState(false));

        // TrailFinder: 8 torches in each of the 5 chunks north of you (traces; Min Traces 8), then the 2 chunks after
        // them as old chunks between new ones (synthetic chunk and flowing-water packets). North: this world has
        // desert villages east and west of the test spot.
        then(1, mc -> {
            trailStart = mc.player.blockPosition();
            ChunkPos here = mc.player.chunkPosition();
            int y = trailStart.getY();
            int x = here.getMiddleBlockX();
            command(mc, "fill " + x + " " + y + " " + (here.z() - 5) * 16 + " " + x + " " + y + " " + (here.z() * 16 - 1) + " air");
            for (int cz = 1; cz <= 5; cz++) {
                for (int i = 0; i < 8; i++) {
                    command(mc, "setblock " + x + " " + y + " " + ((here.z() - cz) * 16 + 1 + 2 * i) + " torch");
                }
            }
            // What the natural "trace" chunks next to the test spot hold (they made earlier runs fail).
            for (int[] d : new int[][]{{2, -5}, {3, -3}, {3, -2}, {-7, 3}, {7, 6}}) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(here.x() + d[0], here.z() + d[1], ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                Map<String, Integer> kinds = new TreeMap<>();
                for (LevelChunkSection section : chunk.getSections()) {
                    for (int i = 0; i < 4096 && !section.hasOnlyAir(); i++) {
                        BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                        if (state.is(BlockTags.RAILS) || state.is(BlockTags.BEDS) || state.is(BlockTags.ALL_SIGNS)
                                || state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.CRAFTING_TABLE)
                                || state.is(Blocks.FURNACE) || state.is(Blocks.BELL)) {
                            kinds.merge(state.getBlock().getName().getString(), 1, Integer::sum);
                        }
                    }
                }
                LOGGER.info("[M4 self-test] trailfinder: chunk {}/{} holds {}", d[0], d[1], kinds);
            }
            setValue(TrailFinder.class, "Min Traces", 8.0F);
            module(TrailFinder.class).setState(true);
            BlockState flowing = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 2);
            for (int cz = 6; cz <= 7; cz++) {
                for (int cx = -1; cx <= 1; cx++) {
                    LevelChunk chunk = mc.level.getChunkSource().getChunk(here.x() + cx, here.z() - cz, ChunkStatus.FULL, false);
                    if (chunk == null) {
                        continue;
                    }
                    EventBus.call(new EventReceivePacket(new ClientboundLevelChunkWithLightPacket(chunk, mc.level.getLightEngine(), null, null)));
                    if (cx != 0) {
                        BlockPos water = new BlockPos(chunk.getPos().getMiddleBlockX(), y, chunk.getPos().getMiddleBlockZ());
                        EventBus.call(new EventReceivePacket(new ClientboundBlockUpdatePacket(water, flowing)));
                    }
                }
            }
        });
        // NewChunks' 10 s window has to pass before the middle chunks count as old.
        then(230, mc -> {
            TrailFinder finder = (TrailFinder) module(TrailFinder.class);
            ChunkPos here = new ChunkPos(trailStart.getX() >> 4, trailStart.getZ() >> 4);
            List<ChunkPos> trail = finder.trail();
            long traced = trail.stream().filter(c -> c.x() == here.x() && here.z() - c.z() >= 1 && here.z() - c.z() <= 5).count();
            check(traced == 5, "trailfinder: " + traced + " of 5 torch chunks on the trail");
            check(trail.contains(new ChunkPos(here.x(), here.z() - 6)) && trail.contains(new ChunkPos(here.x(), here.z() - 7)),
                    "trailfinder: old chunks between new chunks on the trail");
            Double bearing = finder.bearing();
            String others = trail.stream().filter(c -> c.x() != here.x())
                    .map(c -> (c.x() - here.x()) + "/" + (c.z() - here.z()) + (finder.line().contains(c) ? " in trail" : "")
                            + " traces " + finder.traceCount(c)).collect(Collectors.joining(", "));
            check(finder.line().size() == 7 && bearing != null && Math.min(bearing, 360.0 - bearing) < 10.0,
                    "trailfinder: trail of " + finder.line().size() + " chunks, bearing " + bearing + ", suffix \""
                            + finder.getSuffix() + "\", " + finder.villageChunks() + " village chunks skipped"
                            + (others.isEmpty() ? "" : " (off the row, dx/dz: " + others + ")"));
            mc.player.setYRot(180.0F);
            mc.player.setXRot(25.0F);
        });
        then(5, mc -> shot("22-trailfinder"));
        then(1, mc -> {
            if (PathingService.get().isAvailable()) {
                setValue(TrailFinder.class, "Auto Follow", true);
            } else {
                skip("trailfinder: Baritone not available, Auto Follow not checked");
            }
        });
        then(110, mc -> {
            if (PathingService.get().isAvailable()) {
                GotoHandle handle = ((TrailFinder) module(TrailFinder.class)).followHandle();
                check(handle != null && handle.accepted(), "trailfinder: Auto Follow sent Baritone along the trail");
            }
            setValue(TrailFinder.class, "Auto Follow", false);
        });
        then(5, mc -> {
            PathingService.get().forceStop();
            module(TrailFinder.class).setState(false);
            setValue(TrailFinder.class, "Min Traces", 3.0F);
            ChunkPos here = new ChunkPos(trailStart.getX() >> 4, trailStart.getZ() >> 4);
            int x = here.getMiddleBlockX();
            int y = trailStart.getY();
            command(mc, "fill " + x + " " + y + " " + (here.z() - 5) * 16 + " " + x + " " + y + " " + (here.z() * 16 - 1) + " air");
            command(mc, "tp @p " + (trailStart.getX() + 0.5) + " " + y + " " + (trailStart.getZ() + 0.5) + " 0 12");
        });

        then(20, mc -> {
            long failed = RESULTS.stream().filter(line -> line.startsWith("FAIL")).count();
            RESULTS.add((failed == 0 ? "ALL PASSED" : failed + " FAILED") + " (" + RESULTS.size() + " checks)");
            try {
                Files.write(new File(OUT, "results.txt").toPath(), RESULTS);
            } catch (IOException exception) {
                LOGGER.error("[M4 self-test] could not write results", exception);
            }
            LOGGER.info("[M4 self-test] done: {}", RESULTS.getLast());
            mc.stop();
        });
    }

    private static void then(int delay, Consumer<Minecraft> action) {
        STEPS.add(new Step(delay, action));
    }

    private static @Nullable Entity find(Minecraft mc, EntityType<?> type) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getType() == type) {
                return entity;
            }
        }
        return null;
    }

    private static Module module(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered");
        }
        return module;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setValue(Class<? extends Module> type, String setting, Object value) {
        Setting raw = module(type).getSettingMap().get(setting);
        if (raw == null) {
            throw new IllegalStateException(type.getSimpleName() + " has no setting " + setting);
        }
        raw.setCurrentValue(value);
    }

    private static void command(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
        }
    }

    /** The nearest block within 10 (3 vertically) of the player that matches, or null. */
    private static @Nullable BlockPos nearest(Minecraft mc, Predicate<BlockPos> test) {
        BlockPos center = mc.player.blockPosition();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-10, -3, -10), center.offset(10, 3, 10))) {
            if (test.test(pos) && (best == null || pos.distSqr(center) < best.distSqr(center))) {
                best = pos.immutable();
            }
        }
        return best;
    }

    private static void skip(String what) {
        RESULTS.add("SKIP " + what);
        LOGGER.info("[M4 self-test] SKIP {}", what);
    }

    private static void check(boolean passed, String what) {
        record(passed, what);
    }

    private static void record(boolean passed, String what) {
        String line = (passed ? "PASS " : "FAIL ") + what;
        RESULTS.add(line);
        LOGGER.info("[M4 self-test] {}", line);
    }

    private static void shot(String name) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(name, image));
    }

    private static void save(String name, NativeImage image) {
        try (image) {
            File file = new File(OUT, name + ".png");
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
            LOGGER.info("[M4 self-test] saved {}", file.getAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("[M4 self-test] could not save {}", name, exception);
        }
    }
}

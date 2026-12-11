package com.mentalfrostbyte.jello.module.impl.render.worldrender.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs;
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
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Dev-only in-world check of lane M4's modules. Run with {@code SIGMA_M4_TEST_OUT=<folder>} and
 * {@code ./gradlew runClient --args="--quickPlaySingleplayer <world>"}. In the world it builds a small arena in front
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
    private static int stepIndex;
    private static int waited;
    private static boolean backupSkipped;
    private static @Nullable RemotePlayer fake;
    private static @Nullable BlockPos furnace;
    private static final BlockEventProbe PROBE = new BlockEventProbe();

    /** Counts EventRenderBlocks (chunk-build threads) and how many of them XRay cancelled. */
    public static final class BlockEventProbe {
        final AtomicInteger seen = new AtomicInteger();
        final AtomicInteger hidden = new AtomicInteger();

        @EventTarget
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

        // StorageESP: Outline, then Box with barrels.
        then(5, mc -> {
            setValue(ChestESP.class, "Show Barrels", false);
            setValue(ChestESP.class, "Type", "Outline");
            module(ChestESP.class).setState(true);
            ChestESP storage = (ChestESP) module(ChestESP.class);
            long shown = BlockEntityTracker.loaded().stream().filter(be -> storage.colorFor(be) != 0).count();
            check(shown >= 3, "storageesp: " + shown + " storage blocks to draw (chest, trapped chest, ender chest)");
        });
        then(20, mc -> shot("06-storageesp-outline"));
        then(1, mc -> {
            setValue(ChestESP.class, "Show Barrels", true);
            setValue(ChestESP.class, "Type", "Box");
        });
        then(20, mc -> shot("07-storageesp-box-barrels"));
        then(1, mc -> module(ChestESP.class).setState(false));

        // Nametags on the fake player (with the item row) and on a furnace the player opened.
        then(5, mc -> {
            setValue(NameTags.class, "Items", true);
            module(NameTags.class).setState(true);
            fake.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
            fake.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            fake.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            fake.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.GOLDEN_BOOTS));
            fake.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            command(mc, "execute as @p at @p run setblock ^2 ^ ^3 furnace[facing=north]{Items:[{Slot:2b,id:\"minecraft:iron_ingot\",count:5}]}");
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

        // BlockESP on the diamond ore inside the wall.
        then(5, mc -> {
            setValue(Search.class, "Blocks", new ArrayList<>(List.of(Blocks.DIAMOND_ORE, Blocks.CHEST)));
            module(Search.class).setState(true);
        });
        then(60, mc -> shot("10-blockesp"));
        then(1, mc -> module(Search.class).setState(false));

        // XRay: first the chunk-build hook it needs (lane A), then the module itself unless still @InDevelopment.
        then(5, mc -> {
            EventBus.register(PROBE);
            if (XRay.class.isAnnotationPresent(InDevelopment.class)) {
                skip("xray: @InDevelopment, checking only the EventRenderBlocks hook");
            } else {
                module(XRay.class).setState(true);
            }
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

        // Trajectories with a snowball, aiming a little up.
        then(40, mc -> {
            command(mc, "item replace entity @a weapon.mainhand with snowball");
            mc.player.setXRot(-8.0F);
            module(Projectiles.class).setState(true);
        });
        then(20, mc -> shot("12-trajectories"));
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

        // Breadcrumbs: walk backwards so the trail is in view.
        then(5, mc -> {
            module(Breadcrumbs.class).setState(true);
            mc.options.keyDown.setDown(true);
        });
        then(25, mc -> mc.options.keyDown.setDown(false));
        then(10, mc -> shot("16-breadcrumbs"));
        then(1, mc -> module(Breadcrumbs.class).setState(false));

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

    /** The nearest block within 6 of the player that matches, or null. */
    private static @Nullable BlockPos nearest(Minecraft mc, Predicate<BlockPos> test) {
        BlockPos center = mc.player.blockPosition();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-6, -3, -6), center.offset(6, 3, 6))) {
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

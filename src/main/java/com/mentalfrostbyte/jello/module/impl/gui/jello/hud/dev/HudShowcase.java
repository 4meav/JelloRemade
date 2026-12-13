package com.mentalfrostbyte.jello.module.impl.gui.jello.hud.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DangerRadar;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DurabilityHalo;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.TargetCard;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * DEV ONLY. With {@code SIGMA_M4_HUD_OUT=<folder>} in a dev launch (without quick play), opens the m4-test world
 * ({@code SIGMA_M4_TEST_WORLD}), stages a scene for each Jello HUD element of {@code docs/HUD_ELEMENTS.md}, saves one
 * screenshot per element plus the HUD editor with all of them placed, and quits. Does nothing otherwise.
 */
public final class HudShowcase {
    private static final @Nullable String OUT = System.getenv("SIGMA_M4_HUD_OUT");
    public static final boolean ENABLED = OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String WORLD = System.getenv().getOrDefault("SIGMA_M4_TEST_WORLD", "m4-test");
    private static final int WARMUP_TICKS = 100;

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<RemotePlayer> PLAYERS = new ArrayList<>();
    private static final String HELMET = "{id:\"minecraft:leather_helmet\"}";
    private static int playersMade;
    private static boolean opened;
    private static boolean backupSkipped;
    private static int inWorldTicks;
    private static int stepIndex;
    private static int waited;
    /** Where the arena is (the player's block when the scene starts). */
    private static net.minecraft.core.BlockPos arena = net.minecraft.core.BlockPos.ZERO;

    static {
        if (ENABLED) {
            buildSteps();
        }
    }

    private HudShowcase() {
    }

    /** End of every client tick. */
    public static void tick(Minecraft mc) {
        if (mc.gui.screen() instanceof BackupConfirmScreen backup) {
            skipBackup(backup);
            return;
        }
        if (!opened) {
            if (mc.level == null && mc.gui.overlay() == null && mc.gui.screen() != null) {
                if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                    Client.getInstance().setupClient(ClientMode.JELLO);
                }
                mc.options.pauseOnLostFocus = false;
                opened = true;
                mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
            }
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
            LOGGER.error("[M4 HUD showcase] step {} failed", stepIndex, exception);
        }
    }

    private static void buildSteps() {
        // the arena: survival, noon, a grass floor, facing south
        then(0, mc -> {
            arena = mc.player.blockPosition();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            command(mc, "gamerule send_command_feedback false");
            command(mc, "gamerule spawn_mobs false");
            command(mc, "gamemode survival @a");
            command(mc, "time set noon");
            command(mc, "weather clear");
            command(mc, "kill @e[type=!player]");
            command(mc, "clear @a");
            command(mc, "effect clear @a");
            command(mc, "tp @a ~ ~ ~ 0 8");
        });
        then(10, mc -> {
            command(mc, "execute as @p at @p run fill ~-14 ~-1 ~-14 ~14 ~-1 ~14 grass_block");
            command(mc, "execute as @p at @p run fill ~-14 ~ ~-14 ~14 ~6 ~14 air");
            command(mc, "attribute @p minecraft:max_health base set 8");
            command(mc, "effect give @p saturation 5 10 true");
        });

        // Danger Radar: a fusing creeper ahead left, a zombie behind right, a skeleton ahead, lava ahead right, a player
        // off to the side, an arrow coming from behind, and 4 hearts for the low-health glow
        then(20, mc -> {
            command(mc, "execute as @p at @p rotated ~ 0 run summon creeper ^2 ^ ^3 {NoAI:1b,Silent:1b,ignited:1b,Fuse:32767s}");
            // helmets: it is noon and they would burn
            command(mc, "execute as @p at @p rotated ~ 0 run summon zombie ^-4 ^ ^-9 {NoAI:1b,Silent:1b,equipment:{head:" + HELMET + "}}");
            command(mc, "execute as @p at @p rotated ~ 0 run summon skeleton ^3 ^ ^12 {NoAI:1b,Silent:1b,equipment:{head:" + HELMET + "}}");
            command(mc, "execute as @p at @p rotated ~ 0 run setblock ^-1 ^-1 ^2 lava");
            addPlayer(mc, "Alex", arena.getX() - 11.5, arena.getY(), arena.getZ() + 9.5, 120.0F);
            enable(DangerRadar.class);
        });
        then(30, mc -> command(mc, "execute as @p at @p run summon arrow ~ ~1.2 ~-13 {Motion:[0.0,0.0,0.4],NoGravity:1b}"));
        then(10, mc -> shot("01-danger-radar"));
        then(1, mc -> {
            disable(DangerRadar.class);
            removePlayers(mc);
            command(mc, "kill @e[type=!player]");
            command(mc, "execute as @p at @p run fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 grass_block");
            command(mc, "attribute @p minecraft:max_health base set 20");
            command(mc, "effect give @p instant_health 1 5 true");
        });

        // Target card on a mob: a hurt zombie with a sword and a chestplate, 4 blocks ahead, facing you
        then(20, mc -> {
            command(mc, "execute as @p at @p rotated ~ 0 run summon zombie ^ ^ ^4 {NoAI:1b,Silent:1b,Health:12f,Rotation:[180f,0f],"
                    + "equipment:{mainhand:{id:\"minecraft:iron_sword\"},head:{id:\"minecraft:iron_helmet\"},chest:{id:\"minecraft:iron_chestplate\"}}}");
            enable(TargetCard.class);
        });
        then(30, mc -> shot("02-target-card-mob"));

        // Target card on a player, once the zombie is gone and its card has faded
        then(1, mc -> command(mc, "kill @e[type=!player]"));
        then(70, mc -> {
            // in line with your eyes, so the crosshair is on him
            LivingEntity alex = addPlayer(mc, "Alex", mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4.0, 180.0F);
            alex.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
            alex.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            alex.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            alex.setHealth(14.0F);
        });
        then(30, mc -> shot("03-target-card-player"));
        then(1, mc -> {
            removePlayers(mc);
            disable(TargetCard.class);
        });

        // Durability halo: an almost broken helmet, a worn pickaxe, the rest fine
        then(45, mc -> {
            command(mc, "item replace entity @p armor.head with diamond_helmet[damage=330]");
            command(mc, "item replace entity @p armor.chest with iron_chestplate[damage=60]");
            command(mc, "item replace entity @p armor.legs with iron_leggings[damage=40]");
            command(mc, "item replace entity @p armor.feet with diamond_boots[damage=100]");
            command(mc, "item replace entity @p hotbar.0 with diamond_pickaxe[damage=1260]");
            enable(DurabilityHalo.class);
        });
        then(30, mc -> shot("04-durability-halo"));

        // The HUD editor with all three on and placed
        then(1, mc -> {
            enable(DangerRadar.class);
            enable(TargetCard.class);
            HudEditorScreen.open();
        });
        then(30, mc -> shot("05-hud-editor"));
        then(20, mc -> {
            mc.gui.setScreen(null);
            for (Class<? extends Module> type : List.of(DangerRadar.class, TargetCard.class, DurabilityHalo.class)) {
                disable(type);
            }
            command(mc, "clear @p");
            LOGGER.info("[M4 HUD showcase] done");
            mc.stop();
        });
    }

    /** A client-side player for the scenes (the game has no other players offline). */
    private static LivingEntity addPlayer(Minecraft mc, String name, double x, double y, double z, float yaw) {
        int n = playersMade++;
        RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(new UUID(0x4D34L, n), name));
        player.setId(-4300 - n);
        player.snapTo(x, y, z, yaw, 0.0F);
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.setYBodyRot(yaw);
        player.yBodyRotO = yaw;
        mc.level.addEntity(player);
        PLAYERS.add(player);
        return player;
    }

    private static void removePlayers(Minecraft mc) {
        for (RemotePlayer player : PLAYERS) {
            mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED);
        }
        PLAYERS.clear();
    }

    private static void then(int delay, Consumer<Minecraft> action) {
        STEPS.add(new Step(delay, action));
    }

    private static Module module(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered");
        }
        return module;
    }

    private static void enable(Class<? extends Module> type) {
        module(type).setState(true);
    }

    private static void disable(Class<? extends Module> type) {
        module(type).setState(false);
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
            LOGGER.error("[M4 HUD showcase] could not skip the backup prompt", exception);
        }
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
            LOGGER.info("[M4 HUD showcase] saved {}", file.getAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("[M4 HUD showcase] could not save {}", name, exception);
        }
    }
}

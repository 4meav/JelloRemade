package com.mentalfrostbyte.jello.module.impl.gui.jello.hud.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DangerRadar;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DurabilityHalo;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.SpawnProofing;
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
import net.minecraft.world.level.LightLayer;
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
 * {@code SIGMA_M4_HUD_SCENES} picks the scenes: {@code trio} (radar, card, halo, editor), {@code spawn} (spawn-proofing
 * on a field at night and a cave floor) or {@code all} (the default). Fullbright (on in the dev profile) is off for the
 * whole run and restored at the end, so the scenes show the world's real light.
 */
public final class HudShowcase {
    private static final @Nullable String OUT = System.getenv("SIGMA_M4_HUD_OUT");
    public static final boolean ENABLED = OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String WORLD = System.getenv().getOrDefault("SIGMA_M4_TEST_WORLD", "m4-test");
    private static final int WARMUP_TICKS = 100;
    private static final String SCENES = System.getenv().getOrDefault("SIGMA_M4_HUD_SCENES", "all");

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<RemotePlayer> PLAYERS = new ArrayList<>();
    private static final String HELMET = "{id:\"minecraft:leather_helmet\"}";
    private static int playersMade;
    private static @Nullable Module fullbright;
    private static boolean fullbrightWasOn;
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
        // the arena: survival, noon, a grass floor, facing south, on fresh ground 48 blocks east of where the last run
        // left you (which may be inside its cave)
        then(0, mc -> {
            fullbright = Client.getInstance().moduleManager.getModuleByName("Fullbright");
            fullbrightWasOn = fullbright != null && fullbright.isEnabled();
            if (fullbrightWasOn) {
                fullbright.setState(false);
            }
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
            command(mc, "execute at @p run spreadplayers ~48 ~ 0 1 false @p");
        });
        then(60, mc -> {
            arena = mc.player.blockPosition();
            command(mc, "tp @a ~ ~ ~ 0 8");
        });
        then(10, mc -> {
            command(mc, "execute as @p at @p run fill ~-16 ~-1 ~-16 ~16 ~-1 ~16 grass_block");
            command(mc, "execute as @p at @p run fill ~-16 ~ ~-16 ~16 ~8 ~16 air");
            command(mc, "effect give @p saturation 5 10 true");
        });
        if (!SCENES.equals("spawn")) {
            trio();
        }
        if (!SCENES.equals("trio")) {
            spawnProofing();
        }
        then(20, mc -> {
            mc.gui.setScreen(null);
            for (Class<? extends Module> type : List.of(DangerRadar.class, TargetCard.class, DurabilityHalo.class, SpawnProofing.class)) {
                disable(type);
            }
            command(mc, "clear @p");
            if (fullbrightWasOn) {
                fullbright.setState(true);
            }
            LOGGER.info("[M4 HUD showcase] done");
            mc.stop();
        });
    }

    private static void trio() {
        then(1, mc -> command(mc, "attribute @p minecraft:max_health base set 8"));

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

        // Control for the dark squares in the integrator's target-card shot: the radar's mobs give vanilla's death puffs
        // 20 ticks after the kill. Nothing of M4's is on in this shot. The log has the light where the creeper stood.
        then(26, mc -> {
            logLight(mc, "the creeper's spot", arena.offset(2, 1, 3));
            shot("02a-death-puffs-no-m4-module");
        });

        // Target card on a mob: a hurt zombie with a sword and a chestplate, 4 blocks ahead, facing you
        then(4, mc -> {
            command(mc, "execute as @p at @p rotated ~ 0 run summon zombie ^ ^ ^4 {NoAI:1b,Silent:1b,Health:12f,Rotation:[180f,0f],"
                    + "equipment:{mainhand:{id:\"minecraft:iron_sword\"},head:{id:\"minecraft:iron_helmet\"},chest:{id:\"minecraft:iron_chestplate\"}}}");
            enable(TargetCard.class);
        });
        then(26, mc -> shot("02-target-card-mob"));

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
            Ui6HudEditorScreen.open();
        });
        then(30, mc -> shot("05-hud-editor"));
        then(20, mc -> {
            mc.gui.setScreen(null);
            for (Class<? extends Module> type : List.of(DangerRadar.class, TargetCard.class, DurabilityHalo.class)) {
                disable(type);
            }
            command(mc, "clear @p");
        });
    }

    /** Absolute block coordinates "x y z" at an offset from the arena. */
    private static String at(int dx, int dy, int dz) {
        return (arena.getX() + dx) + " " + (arena.getY() + dy) + " " + (arena.getZ() + dz);
    }

    private static void spawnProofing() {
        // A field at night: grass with two steps, a tree, a slab patch and a glass strip (no spawns), carpet (none
        // either), and a torch already lit in the far right corner. The floor behind you is glass, so the suggested lights are
        // ahead. You hold a torch and look at the ground ahead.
        then(1, mc -> {
            command(mc, "time set midnight");
            command(mc, "fill " + at(-16, -1, 0) + " " + at(16, -1, 16) + " grass_block");
            command(mc, "fill " + at(-16, -1, -16) + " " + at(16, -1, -1) + " glass");
            command(mc, "fill " + at(-16, 0, -16) + " " + at(16, 10, 16) + " air");
            command(mc, "fill " + at(3, 0, 5) + " " + at(9, 0, 11) + " grass_block");
            command(mc, "fill " + at(5, 1, 7) + " " + at(9, 1, 11) + " grass_block");
            command(mc, "fill " + at(-3, 0, 3) + " " + at(-1, 0, 5) + " oak_slab");
            command(mc, "fill " + at(0, -1, 7) + " " + at(2, -1, 9) + " glass");
            command(mc, "fill " + at(-2, 0, 10) + " " + at(-1, 0, 11) + " white_carpet");
            command(mc, "place feature minecraft:oak " + at(-6, 0, 8));
            command(mc, "setblock " + at(-13, 0, 15) + " torch");
            command(mc, "item replace entity @p hotbar.0 with torch");
            command(mc, "tp @p " + (arena.getX() + 0.5) + " " + arena.getY() + " " + (arena.getZ() + 0.5) + " 0 32");
        });
        then(40, mc -> {
            mc.player.getInventory().setSelectedSlot(0);
            mc.player.snapTo(arena.getX() + 0.5, arena.getY(), arena.getZ() + 0.5, 0.0F, 32.0F);
            enable(SpawnProofing.class);
        });
        then(80, mc -> shot("06-spawn-field-night"));

        // A cave floor: a closed stone room above the field (no sky light), an uneven floor with two steps, a cobblestone
        // patch, a slab ledge and a pillar, and a torch on the floor in the far corner. You stand by the north wall.
        then(1, mc -> {
            disable(SpawnProofing.class);
            command(mc, "fill " + at(-12, 29, -12) + " " + at(12, 38, 12) + " stone hollow");
            command(mc, "fill " + at(2, 30, 3) + " " + at(8, 30, 10) + " stone");
            command(mc, "fill " + at(4, 31, 5) + " " + at(8, 31, 10) + " stone");
            command(mc, "fill " + at(-1, 29, 4) + " " + at(1, 29, 7) + " cobblestone");
            command(mc, "fill " + at(-7, 30, 3) + " " + at(-4, 30, 5) + " cobblestone_slab");
            command(mc, "fill " + at(-2, 30, 9) + " " + at(-2, 37, 9) + " stone");
            command(mc, "setblock " + at(-9, 30, 10) + " torch");
        });
        then(10, mc -> mc.player.snapTo(arena.getX() + 0.5, arena.getY() + 30, arena.getZ() - 9.5, 0.0F, 28.0F));
        then(2, mc -> command(mc, "tp @p " + (arena.getX() + 0.5) + " " + (arena.getY() + 30) + " " + (arena.getZ() - 9.5) + " 0 28"));
        then(60, mc -> enable(SpawnProofing.class));
        then(80, mc -> shot("07-spawn-cave"));
    }

    private static void logLight(Minecraft mc, String what, net.minecraft.core.BlockPos pos) {
        LOGGER.info("[M4 HUD showcase] light at {} ({}): sky {}, block {}, sky darken {}, gamma {}", what, pos.toShortString(),
                mc.level.getBrightness(LightLayer.SKY, pos), mc.level.getBrightness(LightLayer.BLOCK, pos), mc.level.getSkyDarken(),
                mc.options.gamma().get());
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

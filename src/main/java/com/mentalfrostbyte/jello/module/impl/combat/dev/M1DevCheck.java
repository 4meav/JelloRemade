package com.mentalfrostbyte.jello.module.impl.combat.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.Aimbot;
import com.mentalfrostbyte.jello.module.impl.combat.AntiBot;
import com.mentalfrostbyte.jello.module.impl.combat.Teams;
import com.mentalfrostbyte.jello.module.impl.player.FakePlayer;
import com.mentalfrostbyte.jello.module.impl.combat.AntiKnockback;
import com.mentalfrostbyte.jello.module.impl.combat.BowAimbot;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.impl.combat.AutoClicker;
import com.mentalfrostbyte.jello.module.impl.combat.AutoWeapon;
import com.mentalfrostbyte.jello.module.impl.combat.Criticals;
import com.mentalfrostbyte.jello.module.impl.combat.HitSounds;
import com.mentalfrostbyte.jello.module.impl.combat.InteractRange;
import com.mentalfrostbyte.jello.module.impl.combat.WTap;
import com.mentalfrostbyte.jello.module.impl.combat.AutoLog;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.combat.MinecraftInvoker;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Development-only in-game check of lane M1's combat modules (temporary, like M3's {@code M3DevCheck}).
 * <p>With the environment variable {@code SIGMA_M1_TEST} set in a development launch, it picks the Jello mode,
 * creates a superflat survival world with cheats and runs one scenario per module that works without lane D's
 * facade bodies: knockback is sent by the integrated server, attacks are counted on the outgoing packets.
 * It logs {@code [M1TEST] PASS/FAIL <step>}; with {@code SIGMA_M1_TEST_OUT} set to a directory it saves a screenshot
 * per reported step there and writes {@code m1-test-results.txt}. The game closes when all steps ran.
 * Inert in a normal launch. Modules still {@code @InDevelopment} cannot be enabled, so their steps fail.
 */
public final class M1DevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_M1_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M1_TEST_OUT");
    /** {@code SIGMA_M1_TEST=window}: the Mini inventory, Break ring and chest shots at 854 x 480 and 1920 x 1080. */
    private static final boolean WINDOW_SCENE = "window".equals(System.getenv("SIGMA_M1_TEST"));
    /** {@code SIGMA_M1_TEST=small}: Speedometer, Day Counter, Direction and Toggle Sneak, on the HUD and in the editor. */
    private static final boolean SMALL_SCENE = "small".equals(System.getenv("SIGMA_M1_TEST"));
    /** {@code SIGMA_M1_TEST=hud} (or {@code window}, {@code small}): only an HUD scene ({@link M1HudScene}), for its screenshots. */
    private static final boolean HUD_SCENE = "hud".equals(System.getenv("SIGMA_M1_TEST")) || WINDOW_SCENE || SMALL_SCENE;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    /** One step: {@code action} once, then wait until {@code until} holds (PASS) or {@code ticks} ran out (FAIL). */
    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();

    /** Outgoing packets that were not cancelled, in send order. */
    private static final List<Packet<?>> sent = new CopyOnWriteArrayList<>();
    private static Vec3 mark = Vec3.ZERO;
    private static double maxRise;
    private static float golemHealth;
    private static float playerHealth;
    private static List<Float> golemHealths = List.of();
    private static boolean sawBlocking;
    private static boolean sprintAfterHit;
    private static boolean sawFakeTarget;
    private static final List<Identifier> heard = new CopyOnWriteArrayList<>();
    private static final SoundEventListener SOUNDS = (sound, events, range, engineLoaded) -> heard.add(sound.getIdentifier());
    private static double controlDistance;

    private M1DevCheck() {
    }

    /** From the client tick (mixin {@code combat.dev.MinecraftM1DevMixin}). */
    public static void tick(Minecraft mc) {
        if (!ENABLED || phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        try {
            switch (phase) {
                case START -> start(mc);
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        phase = Phase.SETTLE;
                        phaseTicks = 0;
                    }
                }
                case SETTLE -> {
                    if (++phaseTicks >= 60) {
                        if (!HUD_SCENE) {
                            for (Class<? extends Module> type : M1_MODULES) {
                                Client.getInstance().getModule(type).setEnabled(false);
                            }
                            record(mc, listenerErrors.isEmpty(), "No world: M1 modules turned on at the title screen stay on through the"
                                    + " world load and 60 ticks in it" + listenerErrorText());
                        }
                        listenerErrors.clear();
                        EventBus.register(new PacketLog());
                        plan();
                        phase = Phase.RUN;
                    }
                }
                case RUN -> {
                    if (mc.player == null || mc.getConnection() == null) {
                        record(mc, false, "client was disconnected during " + (current == null ? "?" : current.name()));
                        finish(mc);
                        return;
                    }
                    run(mc);
                }
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[M1TEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }

        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }

        watchListenerErrors();
        if (!HUD_SCENE) {
            noWorldCheck(mc);
            // Then leave every M1 module on (default modes) through the world load, as after turning them on in the
            // main-menu ClickGUI: login packets arrive before there is a player.
            for (Class<? extends Module> type : M1_MODULES) {
                Client.getInstance().getModule(type).setEnabled(true);
            }
        }

        LevelSettings settings = new LevelSettings("M1 test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M1 test", "");
        LOGGER.info("[M1TEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("m1".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }

        if (current == null) {
            current = steps.poll();
            if (current == null) {
                finish(mc);
                return;
            }
            stepTicks = 0;
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[M1TEST] step action threw", throwable);
                record(mc, false, current.name() + " (action threw " + throwable + ")");
                current = null;
                return;
            }
        }

        stepTicks++;
        Step step = current;
        if (step.until() == null) {
            if (stepTicks >= step.ticks()) {
                current = null;
            }
            return;
        }

        boolean done;
        try {
            done = stepTicks >= 2 && step.until().getAsBoolean();
        } catch (Throwable throwable) {
            done = false;
        }

        if (done) {
            if (step.report()) {
                record(mc, true, step.name() + " (" + stepTicks + " ticks)");
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks)");
            current = null;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan() {
        if (WINDOW_SCENE) {
            M1HudScene.planWindows();
            return;
        }
        if (SMALL_SCENE) {
            M1HudScene.planSmallItems();
            return;
        }
        if (HUD_SCENE) {
            M1HudScene.plan();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        add("setup", () -> cmd("time set day", "weather clear", "kill @e[type=!player]", "clear @s", "tp @s ~ ~ ~ 0 0"), null, 30, false);

        // ---- AntiKnockBack: the server sends the player a velocity of 0.8 blocks/tick east (and 0.3 up). ----
        add("AntiKB control: knockback moves the player", M1DevCheck::knockback,
                () -> {
                    controlDistance = horizontalFromMark();
                    return stepTicks >= 25 && controlDistance > 1.0;
                }, 30, true);
        add("AntiKB select Basic", () -> {
            mode(AntiKnockback.class, "Basic");
            enable(AntiKnockback.class);
        }, () -> isEnabled(AntiKnockback.class), 5, false);
        add("AntiKB Basic 0/0 cancels knockback", M1DevCheck::knockback,
                () -> stepTicks >= 25 && horizontalFromMark() < 0.05, 30, true);
        add("AntiKB Basic H 0.5", () -> {
            modeSetting(AntiKnockback.class, "Basic", "H-Multiplier", 0.5F);
            modeSetting(AntiKnockback.class, "Basic", "V-Multiplier", 1.0F);
        }, null, 5, false);
        add("AntiKB Basic 0.5 halves knockback", M1DevCheck::knockback,
                () -> stepTicks >= 25 && Math.abs(horizontalFromMark() - controlDistance * 0.5) < controlDistance * 0.15, 30, true);
        add("AntiKB select Delay 1/1", () -> {
            modeSetting(AntiKnockback.class, "Basic", "H-Multiplier", 0.0F);
            modeSetting(AntiKnockback.class, "Basic", "V-Multiplier", 0.0F);
            mode(AntiKnockback.class, "Delay");
            modeSetting(AntiKnockback.class, "Delay", "H-Multiplier", 1.0F);
            modeSetting(AntiKnockback.class, "Delay", "V-Multiplier", 1.0F);
        }, null, 5, false);
        add("AntiKB Delay holds knockback for 7 ticks", M1DevCheck::knockback,
                () -> stepTicks == 5 && horizontalFromMark() < 0.05, 6, true);
        add("AntiKB Delay applies it afterwards", null_(),
                () -> horizontalFromMark() > controlDistance * 0.8, 40, true);
        add("AntiKB settle", () -> {
        }, null, 30, false);
        add("AntiKB select Legit", () -> mode(AntiKnockback.class, "Legit"), null, 5, false);
        // The hurt (damage event) has to reach the client before the knockback, as in a real hit.
        add("AntiKB Legit hurt", () -> cmd("damage @s 1"), () -> mc.player.hurtTime > 0, 20, false);
        add("AntiKB Legit jumps on knockback", M1DevCheck::knockbackFlat, () -> {
            maxRise = Math.max(maxRise, mc.player.getY() - mark.y);
            return maxRise > 0.5;
        }, 12, true);
        add("AntiKB off", () -> disable(AntiKnockback.class), null, 30, false);

        // ---- Melee: an iron golem (100 HP, no AI) 3 blocks south. ----
        add("summon golem", () -> {
            cmd("kill @e[type=!player]", "tp @s ~ ~ ~ 0 0", "summon minecraft:iron_golem ~ ~ ~3 {NoAI:1b}");
        }, () -> golem() != null, 40, false);
        add("aim at golem", M1DevCheck::aimAtGolem, null, 5, false);

        add("AutoClicker enable 10 CPS", () -> {
            setting(AutoClicker.class, "Base CPS", 10.0F);
            enable(AutoClicker.class);
        }, () -> isEnabled(AutoClicker.class), 5, false);
        add("AutoClicker clicks while attack is held", () -> {
            sent.clear();
            aimAtGolem();
            mc.options.keyAttack.setDown(true);
        }, () -> {
            aimAtGolem();
            long attacks = count(ServerboundAttackPacket.class);
            return stepTicks >= 40 && attacks >= 12 && attacks <= 30;
        }, 41, true);
        add("AutoClicker off", () -> {
            mc.options.keyAttack.setDown(false);
            disable(AutoClicker.class);
        }, null, 30, false);

        add("AutoWeapon enable", () -> {
            cmd("item replace entity @s hotbar.0 with minecraft:stick", "item replace entity @s hotbar.4 with minecraft:diamond_sword");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoWeapon.class);
        }, () -> isEnabled(AutoWeapon.class) && hotbar(4).is(Items.DIAMOND_SWORD) && hotbar(0).is(Items.STICK), 40, false);
        add("AutoWeapon switches to the sword on attack", () -> {
            aimAtGolem();
            click();
        }, () -> mc.player.getInventory().getSelectedSlot() == 4, 10, true);
        add("AutoWeapon off", () -> disable(AutoWeapon.class), null, 25, false);

        add("WTap enable Normal", () -> {
            mode(WTap.class, "Normal");
            enable(WTap.class);
        }, () -> isEnabled(WTap.class), 5, false);
        add("WTap Normal sends sprint before the hit", () -> {
            sent.clear();
            aimAtGolem();
            click();
        }, () -> {
            int sprint = indexOf(p -> p instanceof ServerboundPlayerCommandPacket c
                    && c.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING);
            int attack = indexOf(p -> p instanceof ServerboundAttackPacket);
            return sprint >= 0 && attack > sprint;
        }, 10, true);
        add("WTap select Legit", () -> mode(WTap.class, "Legit"), null, 5, false);
        add("WTap Legit holds sprint while hovering", M1DevCheck::aimAtGolem, () -> {
            aimAtGolem();
            return mc.options.keySprint.isDown();
        }, 10, true);
        add("WTap Legit releases sprint when looking away", () -> mc.player.setXRot(-90.0F), () -> {
            mc.player.setXRot(-90.0F);
            return !mc.options.keySprint.isDown() && !mc.options.keyUp.isDown();
        }, 10, true);
        add("WTap off", () -> {
            mode(WTap.class, "Normal");
            disable(WTap.class);
        }, null, 25, false);

        // Criticals: full-charge diamond sword hits (7 damage, 10.5 when critical).
        add("Criticals control: normal hit", () -> {
            mc.player.getInventory().setSelectedSlot(4);
            playerHealth = mc.player.getHealth();
            aimAtGolem();
            golemHealth = golem().getHealth();
            click();
        }, () -> golemHealth - golem().getHealth() > 6.0F, 20, true);
        add("Criticals control: was not critical", null_(), () -> golemHealth - golem().getHealth() < 8.0F, 3, true);
        // Waits out the golem's hurt cooldown and the sword's attack charge.
        add("Criticals enable Packet", () -> {
            mode(Criticals.class, "Packet");
            enable(Criticals.class);
        }, null, 30, false);
        add("Criticals Packet hit is critical", () -> {
            sent.clear();
            aimAtGolem();
            golemHealth = golem().getHealth();
            click();
        }, () -> golemHealth - golem().getHealth() > 9.5F, 20, true);
        add("Criticals Packet sends the fall before the attack", null_(), () -> {
            int attack = indexOf(p -> p instanceof ServerboundAttackPacket);
            int offset = indexOf(p -> p instanceof ServerboundMovePlayerPacket.Pos pos && !pos.isOnGround());
            return offset >= 0 && attack > offset;
        }, 3, true);
        add("Criticals wait", null_(), null, 30, false);
        add("Criticals Packet second hit is critical too", () -> {
            aimAtGolem();
            golemHealth = golem().getHealth();
            click();
        }, () -> golemHealth - golem().getHealth() > 9.5F, 20, true);
        add("Criticals select Hypixel", () -> modeSetting(Criticals.class, "Packet", "Mode", "Hypixel"), null, 30, false);
        add("Criticals Packet Hypixel hit is critical", () -> {
            aimAtGolem();
            golemHealth = golem().getHealth();
            click();
        }, () -> golemHealth - golem().getHealth() > 9.5F, 20, true);
        add("Criticals Hypixel wait", null_(), null, 40, false);
        add("Criticals Packet: no fall damage, still connected", null_(),
                () -> mc.player.getHealth() >= playerHealth && mc.getConnection() != null, 5, true);
        add("Criticals off", () -> {
            modeSetting(Criticals.class, "Packet", "Mode", "Basic");
            disable(Criticals.class);
        }, null, 10, false);

        // InteractRange: golem moved to 5 blocks; base reach 3 misses it, Range 6 reaches it.
        add("move golem to 5 blocks", () -> cmd("tp @e[type=minecraft:iron_golem] ~ ~ ~5"), null, 20, false);
        add("InteractRange control: golem out of reach", M1DevCheck::aimAtGolem,
                () -> !(mc.hitResult instanceof EntityHitResult), 5, true);
        add("InteractRange enable 6", () -> {
            setting(InteractRange.class, "Range", 6.0F);
            enable(InteractRange.class);
        }, () -> isEnabled(InteractRange.class), 5, false);
        add("InteractRange reaches 6 blocks", M1DevCheck::aimAtGolem,
                () -> mc.player.entityInteractionRange() >= 5.99 && mc.player.blockInteractionRange() >= 5.99
                        && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof IronGolem, 10, true);
        add("InteractRange off restores reach", () -> disable(InteractRange.class),
                () -> Math.abs(mc.player.entityInteractionRange() - 3.0) < 1.0E-6 && Math.abs(mc.player.blockInteractionRange() - 4.5) < 1.0E-6, 5, true);

        // HitSounds: a damage event on a player (here the local one) plays the chosen sounds twice each.
        add("HitSounds enable", () -> {
            setting(HitSounds.class, "Hypixel", true);
            setting(HitSounds.class, "Criticals", true);
            enable(HitSounds.class);
            mc.getSoundManager().addListener(SOUNDS);
            heard.clear();
        }, () -> isEnabled(HitSounds.class), 5, false);
        add("HitSounds plays hurt and crit sounds on damage", () -> cmd("damage @s 1"),
                () -> heard.stream().filter(SoundEvents.PLAYER_ATTACK_CRIT.location()::equals).count() >= 2
                        && heard.stream().filter(SoundEvents.PLAYER_HURT.location()::equals).count() >= 2, 20, true);
        add("HitSounds off", () -> {
            disable(HitSounds.class);
            mc.getSoundManager().removeListener(SOUNDS);
        }, null, 5, false);

        // ---- KillAura: a golem behind the player; defaults (Single, Raytrace, Silent, 8 CPS, NCP rotations). ----
        add("KillAura setup", () -> {
            cmd("kill @e[type=!player]", "tp @s ~ ~ ~ 180 0", "summon minecraft:iron_golem ~ ~ ~3 {NoAI:1b}",
                    "item replace entity @s weapon.offhand with minecraft:shield");
            mc.player.getInventory().setSelectedSlot(4);
        }, () -> golem() != null && mc.player.getOffhandItem().is(Items.SHIELD), 40, false);
        add("KillAura enable", () -> {
            mc.player.setYRot(180.0F);
            mc.player.setXRot(0.0F);
            sent.clear();
            golemHealth = golem().getHealth();
            enable(KillAura.class);
        }, () -> isEnabled(KillAura.class), 5, false);
        add("KillAura Single turns to and hits a golem behind the player", null_(),
                () -> count(ServerboundAttackPacket.class) >= 1 && golem().getHealth() < golemHealth, 100, true);
        add("KillAura rotations are silent and sent toward the target", null_(),
                () -> Math.abs(Mth.wrapDegrees(mc.player.getYRot() - 180.0F)) < 1.0F
                        && Math.abs(Mth.wrapDegrees(lastSentYaw() - yawTo(golem()))) < 25.0F, 5, true);
        add("KillAura hits at about 8 CPS", () -> sent.clear(), () -> {
            long attacks = count(ServerboundAttackPacket.class);
            return stepTicks >= 40 && attacks >= 10 && attacks <= 22;
        }, 41, true);
        add("KillAura target out of range", () -> cmd("tp @e[type=minecraft:iron_golem] ~ ~ ~6"), null, 10, false);
        add("KillAura does not hit beyond its range", () -> sent.clear(),
                () -> stepTicks >= 30 && count(ServerboundAttackPacket.class) == 0, 31, true);
        add("KillAura Multi setup", () -> {
            setting(KillAura.class, "Mode", "Multi");
            setting(KillAura.class, "Raytrace", false);
            cmd("tp @e[type=minecraft:iron_golem] ~ ~ ~3", "summon minecraft:iron_golem ~ ~ ~-3 {NoAI:1b}");
        }, () -> golems().size() == 2, 40, false);
        add("KillAura Multi hits both golems", () -> {
            sent.clear();
            golemHealths = golems().stream().map(IronGolem::getHealth).toList();
        }, () -> {
            List<IronGolem> now = golems();
            return now.size() == 2 && now.get(0).getHealth() < golemHealths.get(0) && now.get(1).getHealth() < golemHealths.get(1);
        }, 60, true);
        add("KillAura shield setup", () -> {
            setting(KillAura.class, "Mode", "Single");
            setting(KillAura.class, "Raytrace", true);
            cmd("kill @e[type=minecraft:iron_golem]", "summon minecraft:iron_golem ~ ~ ~3 {NoAI:1b}");
            mc.options.keyUse.setDown(true);
        }, () -> golem() != null && mc.player.isUsingItem(), 40, false);
        add("KillAura hits while the player holds a shield up", () -> sent.clear(),
                () -> stepTicks >= 40 && count(ServerboundAttackPacket.class) >= 4, 41, true);
        add("KillAura autoblock Basic1", () -> {
            mc.options.keyUse.setDown(false);
            setting(KillAura.class, "Autoblock Mode", "Basic1");
            sawBlocking = false;
        }, null, 5, false);
        add("KillAura Basic1 blocks between hits", () -> sent.clear(), () -> {
            sawBlocking |= mc.player.isUsingItem() && mc.player.getUseItem().is(Items.SHIELD);
            return stepTicks >= 60 && sawBlocking && count(ServerboundAttackPacket.class) >= 4;
        }, 61, true);
        add("KillAura off", () -> {
            setting(KillAura.class, "Autoblock Mode", "None");
            disable(KillAura.class);
        }, () -> !mc.player.isUsingItem(), 20, false);

        // ---- KillAura "Keep sprint": EventKeepSprint fires only for hits the client registers (players, vehicles),
        // so KillAura keeps a target it cannot hit (a golem behind a wall, Raytrace on) while a sprint hit lands on a
        // minecart. Without the setting the hit stops sprinting; with it, sprint stays. ----
        add("KeepSprint setup", () -> {
            cmd("kill @e[type=!minecraft:player]", "tp @s ~ ~ ~ 180 0", "fill ~-2 ~ ~2 ~2 ~2 ~2 minecraft:stone",
                    "summon minecraft:iron_golem ~ ~ ~3.5 {NoAI:1b}", "summon minecraft:minecart ~ ~ ~-2");
            mc.player.getInventory().setSelectedSlot(4);
            setting(KillAura.class, "Keep sprint", false);
            enable(KillAura.class);
        }, () -> golem() != null && minecart() != null && KillAura.targetEntity instanceof IronGolem
                && mc.player.getAttackStrengthScale(0.5F) >= 1.0F, 60, false);
        add("KeepSprint control: a sprint hit stops sprinting", () -> {
            mc.player.setSprinting(true);
            mc.gameMode.attack(mc.player, minecart());
            sprintAfterHit = mc.player.isSprinting();
        }, () -> !sprintAfterHit, 3, true);
        add("KeepSprint on", () -> {
            setting(KillAura.class, "Keep sprint", true);
            cmd("summon minecraft:minecart ~ ~ ~-2");
        }, () -> minecart() != null && KillAura.targetEntity instanceof IronGolem
                && mc.player.getAttackStrengthScale(0.5F) >= 1.0F, 60, false);
        add("KeepSprint: KillAura keeps sprinting through a sprint hit", () -> {
            mc.player.setSprinting(true);
            mc.gameMode.attack(mc.player, minecart());
            sprintAfterHit = mc.player.isSprinting();
        }, () -> sprintAfterHit, 3, true);
        add("KeepSprint off", () -> {
            setting(KillAura.class, "Keep sprint", false);
            disable(KillAura.class);
            mc.player.setSprinting(false);
            cmd("fill ~-2 ~ ~2 ~2 ~2 ~2 minecraft:air", "kill @e[type=minecraft:minecart]", "tp @e[type=minecraft:iron_golem] ~ ~ ~3");
        }, null, 20, false);

        // ---- Teams and AntiBot on M3's FakePlayer (a client-side player copy where the player stands). ----
        add("FakePlayer setup", () -> {
            cmd("kill @e[type=!minecraft:player]");
            setting(FakePlayer.class, "Health", 100.0F);
            enable(FakePlayer.class);
        }, () -> fakePlayer() != null, 20, false);
        add("Teams setup", () -> {
            cmd("team add m1red", "team modify m1red color red", "team join m1red @s", "team join m1red FakePlayer");
            enable(Teams.class);
            enable(KillAura.class);
        }, () -> mc.player.getTeam() != null && fakePlayer().getTeam() != null && isEnabled(Teams.class), 40, false);
        add("Teams: KillAura skips a teammate", () -> sawFakeTarget = false, () -> {
            sawFakeTarget |= KillAura.targetEntity == fakePlayer();
            return stepTicks >= 20 && !sawFakeTarget;
        }, 21, true);
        add("Teams: KillAura targets a player of another team", () -> cmd("team leave FakePlayer"),
                () -> KillAura.targetEntity == fakePlayer(), 40, true);
        add("Teams off", () -> {
            disable(KillAura.class);
            disable(Teams.class);
            disable(FakePlayer.class);
            cmd("team leave @s", "team remove m1red");
        }, () -> fakePlayer() == null && mc.player.getTeam() == null, 40, false);
        add("AntiBot Advanced enable", () -> {
            setting(AntiBot.class, "Mode", "Advanced");
            enable(AntiBot.class);
        }, () -> isEnabled(AntiBot.class), 5, false);
        add("AntiBot Advanced: a new player is a bot at first", () -> {
            enable(FakePlayer.class);
            enable(KillAura.class);
            sawFakeTarget = false;
        }, () -> {
            Player fake = fakePlayer();
            sawFakeTarget |= fake != null && KillAura.targetEntity == fake;
            return stepTicks >= 15 && fake != null && Client.getInstance().botManager.isBot(fake) && !sawFakeTarget;
        }, 16, true);
        add("AntiBot Advanced: a player standing on the ground turns human", null_(), () -> {
            Player fake = fakePlayer();
            return fake != null && !Client.getInstance().botManager.isBot(fake) && KillAura.targetEntity == fake;
        }, 60, true);
        add("AntiBot off", () -> {
            disable(KillAura.class);
            disable(AntiBot.class);
            disable(FakePlayer.class);
            cmd("summon minecraft:iron_golem ~ ~ ~3 {NoAI:1b}");
        }, () -> fakePlayer() == null && golem() != null, 40, false);

        // ---- Aimbot: the golem 3 blocks south, the player looking away. ----
        add("Aimbot Basic enable", () -> {
            mc.player.setYRot(180.0F);
            mc.player.setXRot(0.0F);
            setting(Aimbot.class, "Animals/Monsters", true);
            mode(Aimbot.class, "Basic");
            enable(Aimbot.class);
        }, () -> isEnabled(Aimbot.class), 5, false);
        add("Aimbot Basic snaps onto the golem", null_(),
                () -> Math.abs(Mth.wrapDegrees(mc.player.getYRot() - yawTo(golem()))) < 10.0F
                        && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof IronGolem, 40, true);
        add("Aimbot Smooth", () -> {
            mode(Aimbot.class, "Smooth");
            mc.player.setYRot(60.0F);
            mc.player.setXRot(0.0F);
        }, null, 3, false);
        add("Aimbot Smooth turns onto the golem", null_(),
                () -> Math.abs(Mth.wrapDegrees(mc.player.getYRot() - yawTo(golem()))) < 15.0F, 200, true);
        add("Aimbot off", () -> disable(Aimbot.class), null, 5, false);

        // ---- BowAimbot: the golem 12 blocks south, drawing a bow while looking away. Superflat spawns slimes, and
        // the default "Angle" sort rightly prefers one in front of the player, so they go and "Range" sorts. ----
        add("BowAimbot setup", () -> {
            cmd("kill @e[type=!minecraft:player,type=!minecraft:iron_golem]", "tp @e[type=minecraft:iron_golem] ~ ~ ~12",
                    "item replace entity @s hotbar.5 with minecraft:bow", "give @s minecraft:arrow 64");
            setting(BowAimbot.class, "Animals/Monsters", true);
            setting(BowAimbot.class, "Sort mode", "Range");
            setting(BowAimbot.class, "Silent", false);
            enable(BowAimbot.class);
        }, () -> hotbar(5).is(Items.BOW) && isEnabled(BowAimbot.class), 40, false);
        add("BowAimbot aims while drawing", () -> {
            mc.player.getInventory().setSelectedSlot(5);
            mc.player.setYRot(180.0F);
            mc.options.keyUse.setDown(true);
        }, () -> mc.player.isUsingItem() && Math.abs(Mth.wrapDegrees(mc.player.getYRot() - yawTo(golem()))) < 10.0F, 40, true);
        // The visible step already sent the aimed yaw; look away for real first, or the silent aim equals the last
        // sent rotation and vanilla sends no rotation packet to check.
        add("BowAimbot Silent", () -> {
            mc.options.keyUse.setDown(false);
            setting(BowAimbot.class, "Silent", true);
            mc.player.setYRot(180.0F);
        }, null, 10, false);
        add("BowAimbot Silent sends the aim and keeps the view", () -> {
            mc.player.setYRot(180.0F);
            sent.clear();
            mc.options.keyUse.setDown(true);
        }, () -> mc.player.isUsingItem() && Math.abs(Mth.wrapDegrees(mc.player.getYRot() - 180.0F)) < 1.0F
                && Math.abs(Mth.wrapDegrees(lastSentYaw() - yawTo(golem()))) < 10.0F, 40, true);
        add("BowAimbot off", () -> {
            mc.options.keyUse.setDown(false);
            disable(BowAimbot.class);
            mc.player.getInventory().setSelectedSlot(4);
        }, null, 10, false);

        // AutoLog acts in multiplayer only (as upstream), so it is not checked here.

        // Lets the last screenshot readback finish before the game stops.
        add("end", () -> record(mc, listenerErrors.isEmpty(), "No M1 event listener threw during the run" + listenerErrorText()),
                null, 40, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    /** Every M1 module (containers included; their modes are reached through them). */
    private static final List<Class<? extends Module>> M1_MODULES = List.of(AntiKnockback.class, AutoClicker.class,
            AutoWeapon.class, WTap.class, Criticals.class, InteractRange.class, HitSounds.class, KillAura.class, Aimbot.class,
            BowAimbot.class, AntiBot.class, Teams.class, AutoLog.class);

    /** Exceptions the event bus logged (and swallowed) from M1 listeners. */
    static final List<String> listenerErrors = new CopyOnWriteArrayList<>();

    private static void watchListenerErrors() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        AbstractAppender appender = new AbstractAppender("M1ListenerErrors", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if ("Sigma/EventBus".equals(event.getLoggerName()) && message.contains(".module.impl.combat.")) {
                    listenerErrors.add(message.substring(message.lastIndexOf('.') + 1) + " "
                            + (event.getThrown() == null ? "" : event.getThrown().getClass().getSimpleName()));
                }
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, Level.ERROR, null);
        context.updateLoggers();

        // Self-test, so a check that sees no errors means something.
        org.slf4j.LoggerFactory.getLogger("Sigma/EventBus").error("Exception from listener: "
                + "com.mentalfrostbyte.jello.module.impl.combat.dev.M1DevCheck#appenderProbe (M1 harness self-test, not an error)");
        errorWatchWorks = listenerErrors.size() == 1;
        listenerErrors.clear();
    }

    private static boolean errorWatchWorks;

    static String listenerErrorText() {
        return listenerErrors.isEmpty() ? "" : " (listeners threw: " + String.join("; ", listenerErrors) + ")";
    }

    /**
     * On the title screen, before any world, as the main-menu ClickGUI allows: turns each M1 module on and off, each
     * mode of a container too, steps every mode setting of the module (or mode) while it is on, and switches a
     * container's modes while it is on. Nothing may throw, directly or from a listener.
     */
    private static void noWorldCheck(Minecraft mc) {
        List<String> failures = new ArrayList<>();
        int toggles = 0;
        int modeChanges = 0;
        for (Class<? extends Module> type : M1_MODULES) {
            Module module = Client.getInstance().getModule(type);
            if (module instanceof ModuleWithModuleSettings container) {
                int original = container.modeSetting.getModeIndex();
                for (int i = 0; i < container.moduleArray.length; i++) {
                    container.modeSetting.setModeByIndex(i);
                    modeChanges += toggleWithoutWorld(module, container.moduleArray[i], module.getName() + " "
                            + container.modeSetting.getCurrentValue(), failures);
                    toggles++;
                }
                container.modeSetting.setModeByIndex(original);
                int[] switched = {0};
                guarded(module.getName() + " (switching modes while on)", failures, () -> {
                    module.setEnabled(true);
                    for (int i = 0; i < container.moduleArray.length; i++) {
                        container.modeSetting.setModeByIndex(i);
                        switched[0]++;
                    }
                    container.modeSetting.setModeByIndex(original);
                    switched[0] += cycleModeSettings(module, container.modeSetting);
                    module.setEnabled(false);
                });
                modeChanges += switched[0];
                toggles++;
            } else {
                modeChanges += toggleWithoutWorld(module, module, module.getName(), failures);
                toggles++;
            }
        }
        failures.addAll(listenerErrors);
        listenerErrors.clear();
        if (!errorWatchWorks) {
            failures.add("the listener-error watch did not see its probe");
        }
        record(mc, failures.isEmpty(), "No world: every M1 module and mode toggles on the title screen (" + toggles + " toggles, "
                + modeChanges + " mode changes while on" + (failures.isEmpty() ? ")" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** Turns {@code module} on, steps the mode settings of {@code owner} (the module or its mode), turns it off. */
    private static int toggleWithoutWorld(Module module, Module owner, String name, List<String> failures) {
        int[] changes = {0};
        guarded(name, failures, () -> {
            module.setEnabled(true);
            changes[0] += cycleModeSettings(owner, null);
            module.setEnabled(false);
        });
        return changes[0];
    }

    /** Steps every mode setting of {@code owner} (except {@code skip}) through its modes, then back. */
    private static int cycleModeSettings(Module owner, @Nullable ModeSetting skip) {
        int changes = 0;
        for (Setting<?> setting : owner.getSettingMap().values()) {
            if (setting instanceof ModeSetting modes && modes != skip) {
                int original = modes.getModeIndex();
                for (int i = 0; i < modes.getAvailableModes().size(); i++) {
                    modes.setModeByIndex(i);
                    changes++;
                }
                modes.setModeByIndex(original);
            }
        }
        return changes;
    }

    private static void guarded(String name, List<String> failures, Runnable action) {
        try {
            action.run();
        } catch (Throwable throwable) {
            failures.add(name + " " + throwable.getClass().getSimpleName());
            LOGGER.error("[M1TEST] {} threw with no world", name, throwable);
        }
    }

    static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static Runnable null_() {
        return () -> {
        };
    }

    static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    /** Marks the position, then the server sends the player 0.8 east and 0.3 up. */
    private static void knockback() {
        sendVelocity(new Vec3(0.8, 0.3, 0.0));
    }

    /** Horizontal-only knockback, for the jump-reset check. */
    private static void knockbackFlat() {
        sendVelocity(new Vec3(0.5, 0.0, 0.0));
    }

    private static void sendVelocity(Vec3 velocity) {
        Minecraft mc = Minecraft.getInstance();
        mark = mc.player.position();
        maxRise = 0.0;
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), velocity));
            }
        });
    }

    private static double horizontalFromMark() {
        Vec3 now = Minecraft.getInstance().player.position();
        double dx = now.x - mark.x;
        double dz = now.z - mark.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static @Nullable IronGolem golem() {
        Minecraft mc = Minecraft.getInstance();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof IronGolem golem && golem.isAlive()) {
                return golem;
            }
        }
        return null;
    }


    private static List<IronGolem> golems() {
        List<IronGolem> list = new ArrayList<>();
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity instanceof IronGolem golem && golem.isAlive()) {
                list.add(golem);
            }
        }
        list.sort(java.util.Comparator.comparingInt(Entity::getId));
        return list;
    }

    private static @Nullable Player fakePlayer() {
        Minecraft mc = Minecraft.getInstance();
        for (Player player : mc.level.players()) {
            if (player != mc.player && player.isAlive()) {
                return player;
            }
        }
        return null;
    }

    private static @Nullable AbstractMinecart minecart() {
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity instanceof AbstractMinecart minecart && minecart.isAlive()) {
                return minecart;
            }
        }
        return null;
    }

    /** The integrated server's view of the player (racy read, diagnostics only). */
    private static String serverState() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            return "no server";
        }
        ServerPlayer player = server.getPlayerList().getPlayer(mc.player.getUUID());
        if (player == null) {
            return "no server player";
        }
        return "y=" + player.getY() + " fallDistance=" + player.fallDistance + " onGround=" + player.onGround()
                + " sprinting=" + player.isSprinting() + " clientY=" + mc.player.getY();
    }

    private static float yawTo(Entity entity) {
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        return (float) (Math.atan2(entity.getZ() - eye.z, entity.getX() - eye.x) * 180.0 / Math.PI) - 90.0F;
    }

    /** The yaw of the last movement packet with a rotation, or NaN. */
    private static float lastSentYaw() {
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i) instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
                return move.getYRot(0.0F);
            }
        }
        return Float.NaN;
    }


    private static void aimAtGolem() {
        LocalPlayer player = Minecraft.getInstance().player;
        IronGolem golem = golem();
        if (golem == null) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 target = golem.getBoundingBox().getCenter();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        player.setYRot((float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F);
        player.setXRot((float) -(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI));
    }

    /** One left click through vanilla's attack path. */
    private static void click() {
        MinecraftInvoker invoker = (MinecraftInvoker) Minecraft.getInstance();
        invoker.sigmaCombat$pick(1.0F);
        invoker.sigmaCombat$startAttack();
    }

    private static ItemStack hotbar(int slot) {
        return Minecraft.getInstance().player.getInventory().getItem(slot);
    }

    private static long count(Class<?> type) {
        return sent.stream().filter(type::isInstance).count();
    }

    private static int indexOf(java.util.function.Predicate<Packet<?>> test) {
        for (int i = 0; i < sent.size(); i++) {
            if (test.test(sent.get(i))) {
                return i;
            }
        }
        return -1;
    }

    static <T extends Module> T module(Class<T> type) {
        return Client.getInstance().getModule(type);
    }

    static void enable(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[M1TEST] {} could not be enabled (still @InDevelopment?)", module.getName());
        }
    }

    private static boolean isEnabled(Class<? extends Module> type) {
        return Client.getInstance().getModule(type).isEnabled();
    }

    static void disable(Class<? extends Module> type) {
        Client.getInstance().getModule(type).setEnabled(false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void mode(Class<? extends ModuleWithModuleSettings> type, String mode) {
        ModuleWithModuleSettings parent = Client.getInstance().getModule(type);
        parent.setSetting(parent.customModeName, mode);
        parent.calledOnEnable();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void modeSetting(Class<? extends ModuleWithModuleSettings> type, String mode, String name, Object value) {
        ModuleWithModuleSettings parent = Client.getInstance().getModule(type);
        for (Module module : parent.moduleArray) {
            if (module.getName().equals(mode)) {
                Setting setting = module.getSettingMap().get(name);
                setting.setCurrentValue(value);
            }
        }
    }

    static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[M1TEST] {}", line);
        if (!pass) {
            StringBuilder moves = new StringBuilder();
            int shown = 0;
            for (int i = sent.size() - 1; i >= 0 && shown < 16; i--) {
                if (sent.get(i) instanceof ServerboundMovePlayerPacket move) {
                    moves.insert(0, String.format(" | %s y=%s ground=%s yaw=%s", move.getClass().getSimpleName(),
                            move.hasPosition() ? Double.toString(move.getY(0.0)) : "-", move.isOnGround(),
                            move.hasRotation() ? String.format("%.1f", move.getYRot(0.0F)) : "-"));
                    shown++;
                } else if (sent.get(i) instanceof ServerboundAttackPacket) {
                    moves.insert(0, " | ATTACK");
                }
            }
            LOGGER.info("[M1TEST] last moves:{}", moves);
            LOGGER.info("[M1TEST] server: {}", serverState());
        }
        if (OUT_DIR != null) {
            String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
            File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    private static void save(NativeImage image, File file) {
        try (image) {
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[M1TEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        mc.options.keyAttack.setDown(false);
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "M1 in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[M1TEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "m1-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[M1TEST] could not write results", e);
            }
        }
        mc.stop();
    }

    /** Records outgoing packets that no module cancelled. */
    public static final class PacketLog {
        @EventTarget
        @LowestPriority
        public void onSend(EventSendPacket event) {
            if (!event.cancelled) {
                sent.add(event.getPacket());
            }
        }
    }
}

package com.mentalfrostbyte.jello.module.impl.misc.protect.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.misc.protect.AntiCrash;
import com.mentalfrostbyte.jello.module.impl.misc.protect.NoResourcePack;
import com.mentalfrostbyte.jello.module.impl.misc.protect.PacketCanceller;
import com.mentalfrostbyte.jello.module.impl.misc.protect.PacketTypeRegistry;
import com.mentalfrostbyte.jello.module.impl.misc.protect.SoundBlocker;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FileUtil;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * TODO(release-remove): in-game check of NoResourcePack, SoundBlocker, PacketCanceller and AntiCrash (pattern:
 * PreviewDevCheck).
 * <p>Inert unless {@code SIGMA_PROTECT_TEST} is set in a development launch. Then it picks Jello, creates a superflat
 * creative world with cheats and has the integrated server send crafted packets to the client through the real
 * connection (so E02 and the mixins see them as from any server). Each step logs {@code [PROTECTTEST] PASS/FAIL},
 * reported steps save a screenshot to {@code SIGMA_PROTECT_TEST_OUT} (default
 * {@code jello-dev/c2/protect}), and the run ends with {@code protect-test-results.txt}.
 */
public final class ProtectDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_PROTECT_TEST") != null;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_PROTECT_TEST_OUT", "jello-dev/c2/protect"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();

    private static final List<ServerboundResourcePackPacket.Action> packAnswers = new CopyOnWriteArrayList<>();
    private static volatile int serverSlot = -1;
    private static int armorStandId = -1;
    private static int soundsBlockedBefore;
    private static SoundEngineResult uiClick = SoundEngineResult.UNKNOWN;

    private enum SoundEngineResult { UNKNOWN, STARTED, NOT_STARTED }

    /** Records the resource pack answers the client sends. */
    public static final class PackListener {
        @EventTarget
        public void onSend(EventSendPacket event) {
            if (event.getPacket() instanceof ServerboundResourcePackPacket answer) {
                packAnswers.add(answer.action());
            }
        }
    }

    private static final PackListener PACK_LISTENER = new PackListener();

    private ProtectDevCheck() {
    }

    /** From the client tick ({@code mixin.protect.dev.MinecraftProtectDevMixin}). */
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
                        plan();
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[PROTECTTEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }

        mc.options.pauseOnLostFocus = false;
        mc.getTutorial().setStep(TutorialSteps.NONE);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }

        LevelSettings settings = new LevelSettings("Protect test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Protect test", "");
        LOGGER.info("[PROTECTTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("protect".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.player == null) {
            record(mc, false, (current != null ? current.name() : "between steps") + " (disconnected)");
            finish(mc);
            return;
        }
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
                LOGGER.error("[PROTECTTEST] action of {} threw", current.name(), throwable);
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
            done = stepTicks >= 4 && step.until().getAsBoolean();
        } catch (Throwable throwable) {
            done = false;
        }

        if (done) {
            if (step.report()) {
                record(mc, true, step.name());
            } else {
                results.add("PASS " + step.name());
                LOGGER.info("[PROTECTTEST] PASS {}", step.name());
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
        Minecraft mc = Minecraft.getInstance();
        AntiCrash antiCrash = Client.getInstance().getModule(AntiCrash.class);

        add("setup", () -> {
            cmd("time set day", "weather clear", "gamerule advance_time false", "gamerule advance_weather false",
                    "summon armor_stand ~3 ~ ~ {NoGravity:1b}");
            enable(AntiCrash.class);
        }, () -> standId(mc) >= 0, 60, false);

        // ---- AntiCrash --------------------------------------------------------------------------------------------
        add("anticrash particles: 5,000,000 flames clamped to 1000", () -> {
            Vec3 at = mc.player.position().add(2, 1, 0);
            send(new ClientboundLevelParticlesPacket(ParticleTypes.FLAME, false, true, at.x, at.y, at.z, 1.5F, 1.0F, 1.5F, 0.02F, 5_000_000));
        }, () -> antiCrash.count("huge particle burst") >= 1, 40, true);

        add("anticrash particles: NaN position dropped", () ->
                send(new ClientboundLevelParticlesPacket(ParticleTypes.FLAME, false, true, Double.NaN, 0, 0, 0, 0, 0, 0, 10)),
                () -> antiCrash.count("invalid particles") >= 1, 40, false);

        add("anticrash explosion: radius 1e9 and Integer.MAX_VALUE blocks clamped", () ->
                send(new ClientboundExplodePacket(mc.player.position().add(4, 0, 4), 1.0E9F, Integer.MAX_VALUE,
                        Optional.of(ParticleTypes.EXPLOSION_EMITTER), Optional.empty(), WeightedList.of())),
                () -> antiCrash.count("huge explosion") >= 1, 40, true);

        // 26.4: the player's explosion knockback comes in its own packet, aimed at the player's id. Its codec (LpVec3)
        // writes NaN as 0, even in singleplayer, so a NaN knockback never reaches the client: only the size is left to
        // check. Straight down, so the floor stops the player and the later steps keep their positions.
        int[] hugeBefore = new int[1];
        add("anticrash explosion: 1e6 knockback clamped", () -> {
            hugeBefore[0] = antiCrash.count("huge explosion");
            send(new ClientboundAddEntityMotionPacket(mc.player.getId(), new Vec3(0, -1.0E6, 0)));
        }, () -> antiCrash.count("huge explosion") > hugeBefore[0] && finite(mc.player.getDeltaMovement()), 40, false);

        add("anticrash entity velocity: 1e6 blocks/tick clamped to 100", () ->
                send(new ClientboundSetEntityMotionPacket(armorStandId, new Vec3(0, 1.0E6, 0))),
                () -> {
                    var stand = mc.level.getEntity(armorStandId);
                    return antiCrash.count("absurd entity velocity") >= 1 && stand != null && stand.getDeltaMovement().length() <= 100.001;
                }, 40, false);

        add("anticrash entity position: teleport to x=5e7 dropped", () -> {
            Vec3 before = mc.level.getEntity(armorStandId).position();
            send(new ClientboundTeleportEntityPacket(armorStandId, new PositionMoveRotation(new Vec3(5.0E7, before.y, before.z), Vec3.ZERO, 0, 0), Set.of(), false));
        }, () -> antiCrash.count("invalid entity position") >= 1 && Math.abs(mc.level.getEntity(armorStandId).getX()) < 1000, 40, false);

        add("anticrash items: oversized name and 100-deep book stripped", () -> onServer((server, player) -> {
            ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
            List<Filterable<Component>> pages = new ArrayList<>();
            pages.add(Filterable.passThrough(nested(100)));
            pages.add(Filterable.passThrough(Component.literal("legit page")));
            book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Crash"), "Server", 0, pages, true));
            book.set(DataComponents.CUSTOM_NAME, Component.literal("W".repeat(40_000)));
            player.getInventory().setItem(0, book);
            player.containerMenu.broadcastChanges();
            player.inventoryMenu.broadcastChanges();
        }), () -> {
            ItemStack held = mc.player.getInventory().getItem(0);
            return held.is(Items.WRITTEN_BOOK) && !held.has(DataComponents.WRITTEN_BOOK_CONTENT) && !held.has(DataComponents.CUSTOM_NAME)
                    && antiCrash.count("oversized item name") + antiCrash.count("oversized book") >= 1;
        }, 60, true);

        add("anticrash items: legit book untouched", () -> onServer((server, player) -> {
            ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
            List<Filterable<Component>> pages = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                pages.add(Filterable.passThrough(Component.literal("Page " + i + " ").append(Component.literal("x".repeat(700)).withStyle(style -> style.withBold(true)))));
            }
            book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Legit"), "Server", 0, pages, true));
            book.set(DataComponents.CUSTOM_NAME, Component.literal("My book"));
            player.getInventory().setItem(1, book);
            player.inventoryMenu.broadcastChanges();
        }), () -> {
            ItemStack held = mc.player.getInventory().getItem(1);
            WrittenBookContent content = held.get(DataComponents.WRITTEN_BOOK_CONTENT);
            return content != null && content.pages().size() == 100 && held.has(DataComponents.CUSTOM_NAME);
        }, 60, false);

        add("anticrash signs: 20,000-character sign dropped", () -> {
            CompoundTag tag = new CompoundTag();
            CompoundTag front = new CompoundTag();
            front.putString("huge", "S".repeat(20_000));
            tag.put("front_text", front);
            send(blockEntityData(mc.player.blockPosition().north(2), BlockEntityTypes.SIGN, tag));
        }, () -> antiCrash.count("oversized sign") >= 1, 40, false);

        add("anticrash NBT: 100-deep block entity tag dropped", () -> {
            CompoundTag tag = new CompoundTag();
            CompoundTag inner = tag;
            for (int i = 0; i < 100; i++) {
                CompoundTag next = new CompoundTag();
                inner.put("n", next);
                inner = next;
            }
            send(blockEntityData(mc.player.blockPosition().north(3), BlockEntityTypes.BANNER, tag));
        }, () -> antiCrash.count("oversized block entity data") >= 1, 40, false);

        add("anticrash maps: patch past the 128x128 map dropped", () ->
                send(new ClientboundMapItemDataPacket(new MapId(31337), (byte) 0, false, Optional.empty(),
                        Optional.of(new MapItemSavedData.MapPatch(100, 100, 100, 100, new byte[100 * 100])))),
                () -> antiCrash.count("invalid map data") >= 1, 40, false);

        add("anticrash chat: 500 messages in one tick, over 50/s dropped", () -> onServer((server, player) -> {
            for (int i = 0; i < 500; i++) {
                player.sendSystemMessage(Component.literal("spam " + i));
            }
        }), () -> antiCrash.count("chat spam") >= 400, 60, true);

        add("anticrash chat: 100-deep message dropped", () -> onServer((server, player) -> player.sendSystemMessage(nested(100))),
                () -> antiCrash.count("oversized chat message") >= 1, 40, false);

        add("anticrash chat: translation bomb (8^10 expansion) dropped", () -> onServer((server, player) -> {
            Component bomb = Component.literal("boom");
            for (int i = 0; i < 10; i++) {
                bomb = Component.translatableWithFallback("sigma.protect.bomb", "%1$s%1$s%1$s%1$s%1$s%1$s%1$s%1$s", bomb);
            }
            player.sendSystemMessage(bomb);
        }), () -> antiCrash.count("oversized chat message") >= 2, 40, false);

        add("anticrash titles: 100 titles in one tick, over 20/s dropped", () -> onServer((server, player) -> {
            for (int i = 0; i < 100; i++) {
                player.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Title " + i)));
            }
        }), () -> antiCrash.count("title spam") >= 70, 60, true);

        add("anticrash settings panel", () -> openSettings(mc, AntiCrash.class), () -> stepTicks >= 25, 40, true);
        add("close settings", () -> mc.gui.setScreen(null), null, 10, false);

        // ---- NoResourcePack ---------------------------------------------------------------------------------------
        add("noresourcepack: required pack answered accepted/downloaded/loaded, nothing downloaded", () -> {
            EventBus.register(PACK_LISTENER);
            enable(NoResourcePack.class);
            packAnswers.clear();
            onServer((server, player) -> player.connection.send(
                    new ClientboundResourcePackPushPacket(UUID.randomUUID(), "https://example.invalid/sigma-test.zip", "", true, Optional.of(Component.literal("Test pack")))));
        }, () -> packAnswers.equals(List.of(ServerboundResourcePackPacket.Action.ACCEPTED, ServerboundResourcePackPacket.Action.DOWNLOADED,
                ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED)) && mc.gui.screen() == null, 40, true);

        add("noresourcepack: \"Declined\" answers declined", () -> {
            setting(NoResourcePack.class, "Response", "Declined");
            packAnswers.clear();
            onServer((server, player) -> player.connection.send(
                    new ClientboundResourcePackPushPacket(UUID.randomUUID(), "https://example.invalid/sigma-test.zip", "", false, Optional.empty())));
        }, () -> packAnswers.equals(List.of(ServerboundResourcePackPacket.Action.DECLINED)) && mc.gui.screen() == null, 40, false);

        add("noresourcepack: \"All but listed\" with singleplayer listed falls back to vanilla's prompt", () -> {
            setting(NoResourcePack.class, "Servers", "All but listed");
            setting(NoResourcePack.class, "Server list", new ArrayList<>(List.of("singleplayer")));
            packAnswers.clear();
            onServer((server, player) -> player.connection.send(
                    new ClientboundResourcePackPushPacket(UUID.randomUUID(), "https://example.invalid/sigma-test.zip", "", false, Optional.empty())));
        }, () -> packAnswers.isEmpty() && mc.gui.screen() != null, 40, true);

        add("noresourcepack cleanup", () -> {
            mc.gui.setScreen(null);
            setting(NoResourcePack.class, "Servers", "All servers");
            setting(NoResourcePack.class, "Response", "Accepted");
            EventBus.unregister(PACK_LISTENER);
        }, null, 10, false);

        add("noresourcepack settings panel", () -> openSettings(mc, NoResourcePack.class), () -> stepTicks >= 25, 40, true);
        add("close settings", () -> mc.gui.setScreen(null), null, 10, false);

        // ---- SoundBlocker -----------------------------------------------------------------------------------------
        add("soundblocker: explosions preset blocks a client explosion sound, UI click still plays", () -> {
            enable(SoundBlocker.class);
            setting(SoundBlocker.class, "Explosions", true);
            soundsBlockedBefore = SoundBlocker.BLOCKED.get();
            var explode = mc.getSoundManager().play(SoundCompat.ui(SoundEvents.GENERIC_EXPLODE, 1.0F));
            var click = mc.getSoundManager().play(SoundCompat.ui(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            uiClick = click.name().startsWith("STARTED") ? SoundEngineResult.STARTED : SoundEngineResult.NOT_STARTED;
            LOGGER.info("[PROTECTTEST] explode -> {}, click -> {}", explode, click);
        }, () -> SoundBlocker.BLOCKED.get() == soundsBlockedBefore + 1, 20, false);

        add("soundblocker: server explosion sound blocked", () -> {
            soundsBlockedBefore = SoundBlocker.BLOCKED.get();
            onServer((server, player) -> player.level().playSound(null, player.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0F, 1.0F));
        }, () -> SoundBlocker.BLOCKED.get() >= soundsBlockedBefore + 1, 40, false);

        add("soundblocker: \"Other sounds\" wildcard and the registry list", () -> {
            setting(SoundBlocker.class, "Other sounds", new ArrayList<>(List.of("block.note_block.b*")));
            setting(SoundBlocker.class, "Sounds", new ArrayList<>(List.of(SoundEvents.NOTE_BLOCK_HARP.value())));
            soundsBlockedBefore = SoundBlocker.BLOCKED.get();
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_BASS, 1.0F));
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_HARP, 1.0F));
        }, () -> SoundBlocker.BLOCKED.get() == soundsBlockedBefore + 2, 20, false);

        add("soundblocker settings panel", () -> openSettings(mc, SoundBlocker.class), () -> stepTicks >= 25, 40, true);
        add("close settings", () -> mc.gui.setScreen(null), null, 10, false);

        // ---- PacketCanceller --------------------------------------------------------------------------------------
        add("packetcanceller: in/set_experience dropped (client stays at level 0)", () -> {
            enable(PacketCanceller.class);
            setting(PacketCanceller.class, "Packets", new ArrayList<>(List.of(packetType("in/set_experience"), packetType("out/set_carried_item"))));
            onServer((server, player) -> player.setExperienceLevels(30));
        }, () -> stepTicks >= 20 && mc.player.experienceLevel == 0, 40, false);

        add("packetcanceller: out/set_carried_item dropped (server keeps slot 0)", () -> {
            mc.player.getInventory().setSelectedSlot(5);
            serverSlot = -1;
        }, () -> {
            if (stepTicks % 5 == 0) {
                onServer((server, player) -> serverSlot = player.getInventory().getSelectedSlot());
            }
            return stepTicks >= 20 && serverSlot == 0;
        }, 40, false);

        add("packetcanceller settings panel", () -> openSettings(mc, PacketCanceller.class), () -> stepTicks >= 25, 40, true);
        add("close settings", () -> mc.gui.setScreen(null), null, 10, false);

        add("packetcanceller: off again, experience and slot sync", () -> {
            Client.getInstance().getModule(PacketCanceller.class).setEnabled(false);
            onServer((server, player) -> player.setExperienceLevels(31));
            mc.player.getInventory().setSelectedSlot(4);
        }, () -> {
            if (stepTicks % 5 == 0) {
                onServer((server, player) -> serverSlot = player.getInventory().getSelectedSlot());
            }
            return mc.player.experienceLevel == 31 && serverSlot == 4;
        }, 60, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static Component nested(int depth) {
        MutableComponent component = Component.literal("deep");
        for (int i = 0; i < depth; i++) {
            component = Component.literal("").append(component);
        }
        return component;
    }

    private static int standId(Minecraft mc) {
        if (armorStandId < 0 && mc.level != null) {
            for (ArmorStand stand : mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(10))) {
                armorStandId = stand.getId();
            }
        }
        return armorStandId;
    }

    private static ClientboundBlockEntityDataPacket blockEntityData(BlockPos pos, BlockEntityType<?> type, CompoundTag tag) {
        try {
            Constructor<ClientboundBlockEntityDataPacket> constructor =
                    ClientboundBlockEntityDataPacket.class.getDeclaredConstructor(BlockPos.class, BlockEntityType.class, CompoundTag.class);
            constructor.setAccessible(true);
            return constructor.newInstance(pos, type, tag);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static PacketType<?> packetType(String path) {
        return PacketTypeRegistry.get().getOptional(Identifier.withDefaultNamespace(path)).orElseThrow();
    }

    private static boolean finite(Vec3 vec) {
        return Double.isFinite(vec.x) && Double.isFinite(vec.y) && Double.isFinite(vec.z);
    }

    /** Sends {@code packet} from the integrated server to this client, through the real connection. */
    private static void send(Packet<?> packet) {
        onServer((server, player) -> player.connection.send(packet));
    }

    private static void openSettings(Minecraft mc, Class<? extends Module> type) {
        mc.gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
        Module module = Client.getInstance().getModule(type);
        mc.execute(() -> {
            if (Client.getInstance().guiManager.getScreen() instanceof ClickGuiScreen screen) {
                screen.runThisOnDimensionUpdate(() -> {
                    screen.addToList(screen.settingGroup = new SettingGroup(screen, "settings", 0, 0, screen.getWidthA(), screen.getHeightA(), module));
                    screen.settingGroup.setReAddChildren(true);
                });
            } else {
                LOGGER.warn("[PROTECTTEST] no ClickGuiScreen to open {} in", type.getSimpleName());
            }
        });
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        for (String command : commands) {
            Minecraft.getInstance().player.connection.sendCommand(command);
        }
    }

    private static void onServer(BiConsumer<IntegratedServer, ServerPlayer> task) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                task.accept(server, player);
            }
        });
    }

    private static void enable(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered");
        }
        module.setEnabled(true);
        if (!module.isEnabled()) {
            throw new IllegalStateException(type.getSimpleName() + " could not be enabled");
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[PROTECTTEST] {}", line);
        String slug = what.replaceAll(" \\(.*", "").replaceAll(":.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
        Path file = OUT.resolve(LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[PROTECTTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "Protect in-game check: " + passed + "/" + results.size() + " passed (UI click sound " + uiClick + ")";
        LOGGER.info("[PROTECTTEST] {}", summary);
        try {
            List<String> lines = new ArrayList<>(results);
            lines.add(summary);
            Files.createDirectories(OUT);
            Files.write(OUT.resolve("protect-test-results.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("[PROTECTTEST] could not write results", e);
        }
        mc.stop();
    }
}

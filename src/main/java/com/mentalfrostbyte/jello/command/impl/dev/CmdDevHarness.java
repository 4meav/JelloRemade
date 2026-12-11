package com.mentalfrostbyte.jello.command.impl.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.impl.EquipmentScreen;
import com.mentalfrostbyte.jello.command.impl.Spectate;
import com.mentalfrostbyte.jello.macro.Macro;
import com.mentalfrostbyte.jello.macro.MacroManager;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * TODO(release-remove): lane CMD's in-game check of {@code .server}, {@code .spectate}, {@code .dismount},
 * {@code .inventory}, {@code .save-map} and {@code .macro} (pattern: lane PREVIEW's {@code PreviewDevCheck}).
 * <p>Inert unless {@code SIGMA_CMD_TEST} is set in a development launch; installed from {@code MacroCommand}'s
 * constructor (so it needs the commands registered). It picks Jello, creates a creative superflat world, adds a
 * client-only dummy player ("CmdDummy") in armour, a painted map in the hotbar and one in an item frame, then runs each
 * command through {@link CommandManager#handleChatMessage} (as if typed) and real key presses through
 * {@code KeyboardHandler.keyPress}, checking chat output and game state. Logs {@code [CMDTEST] PASS/FAIL <step>};
 * reported steps save a screenshot to {@code SIGMA_CMD_TEST_OUT} (default {@code D:/Projects/SigmaRemade-progress/cmd})
 * as {@code HHmm-<step>.png}; the run ends with {@code cmd-test-results.txt} and closes the game.
 */
public final class CmdDevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_CMD_TEST_OUT", "D:/Projects/SigmaRemade-progress/cmd"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final String DUMMY = "CmdDummy";
    private static final int DUMMY_ID = -424242;

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static boolean installed;
    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static @Nullable RemotePlayer dummy;
    private static @Nullable BlockPos framePos;
    private static Set<Path> mapsBefore = Set.of();
    private static @Nullable Path savedMap;

    private CmdDevHarness() {
    }

    /** Called once from {@code MacroCommand}'s constructor; does nothing outside an env-gated dev launch. */
    public static void install() {
        if (installed || System.getenv("SIGMA_CMD_TEST") == null || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        installed = true;
        ClientTickEvents.END_CLIENT_TICK.register(CmdDevHarness::tick);
    }

    private static void tick(Minecraft mc) {
        if (phase == Phase.DONE) {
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
            LOGGER.error("[CMDTEST] harness error", throwable);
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
        LevelSettings settings = new LevelSettings("Cmd test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Cmd test", "");
        LOGGER.info("[CMDTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("cmd".hashCode(), false, false),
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
            mc.gui.hud.getChat().clearMessages(false);
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[CMDTEST] action of {} threw", current.name(), throwable);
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
        } catch (IllegalStateException violated) {
            record(mc, false, step.name() + " (" + violated.getMessage() + "; chat: " + chat() + ")");
            current = null;
            return;
        } catch (Throwable throwable) {
            done = false;
        }
        if (done) {
            if (step.report()) {
                record(mc, true, step.name());
            } else {
                results.add("PASS " + step.name() + " (no screenshot)");
                LOGGER.info("[CMDTEST] PASS {}", step.name());
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks; chat: " + chat() + ")");
            current = null;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan() {
        Minecraft mc = Minecraft.getInstance();
        add("setup", () -> {
            cmd("time set day", "weather clear", "gamerule advance_time false", "clear @s");
            spawnDummy(mc);
        }, null, 20, false);
        // Separate step: the commands above arrive as packets, so "clear @s" could otherwise run after the map is given.
        add("setup maps", () -> {
            onServer((server, player) -> {
                ServerLevel level = server.overworld();
                player.getInventory().setItem(1, paintedMap(level, player, 0));
                framePos = player.blockPosition().north(3).above();
                level.setBlockAndUpdate(framePos.north(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                ItemFrame frame = new ItemFrame(level, framePos, Direction.SOUTH);
                frame.setItem(paintedMap(level, player, 1));
                level.addFreshEntity(frame);
            });
        }, () -> mc.player.getInventory().getItem(1).is(Items.FILLED_MAP), 40, false);

        // .server
        add("server info", () -> type(".server"),
                () -> chatHas("Server: Singleplayer") && chatHas("Brand:") && chatHas("Version:") && chatHas("Ping:") && chatHas("Players: 1 online"), 40, true);
        add("server copy refused in singleplayer", () -> type(".server copy"), () -> chatHas("no server address in singleplayer"), 40, true);

        // Tab completion through the chat box's dispatcher.
        add("completion", () -> {
        }, () -> suggests(".macro ", "add") && suggests(".macro ", "delline") && suggests(".spectate Cm", DUMMY)
                && suggests(".inventory c", DUMMY) && suggests(".save-map ", "4") && suggests(".server ", "copy")
                && suggests(".macro add x ", "right_shift"), 20, false);
        add("completion popup", () -> openChatWithSuggestions(mc, ".spectate "), () -> mc.gui.screen() instanceof ChatScreen && stepTicks > 6, 30, true);
        add("close chat", () -> mc.gui.setScreen(null), null, 4, false);

        // .inventory
        add("inventory screen", () -> type(".inventory cmddummy"), () -> mc.gui.screen() instanceof EquipmentScreen screen
                && screen.shown().stream().map(stack -> stack.getItem()).toList().equals(List.of(Items.DIAMOND_HELMET,
                Items.IRON_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.LEATHER_BOOTS, Items.DIAMOND_SWORD, Items.SHIELD)), 40, true);
        add("inventory closes on esc", () -> mc.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)),
                () -> mc.gui.screen() == null, 20, false);
        add("inventory unknown player", () -> type(".inventory nobody"), () -> chatHas("Player nobody is not loaded"), 20, true);

        // .spectate
        add("spectate", () -> type(".spectate cmddummy"), () -> mc.getCameraEntity() == dummy && Spectate.isSpectating(), 40, true);
        add("spectate stops on esc", () -> mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)),
                () -> mc.getCameraEntity() == mc.player && !Spectate.isSpectating() && mc.gui.screen() == null && chatHas("Stopped spectating"), 20, true);
        add("spectate again", () -> type(".spectate CmdDummy"), () -> mc.getCameraEntity() == dummy, 20, false);
        add("spectate toggles off", () -> type(".spectate"), () -> mc.getCameraEntity() == mc.player && !Spectate.isSpectating(), 20, false);
        add("spectate stops when target unloads", () -> {
            type(".spectate CmdDummy");
            CommandManager.runRunnable(() -> mc.level.removeEntity(DUMMY_ID, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
        }, () -> mc.getCameraEntity() == mc.player && !Spectate.isSpectating() && chatHas("no longer loaded"), 40, false);
        add("respawn dummy", () -> spawnDummy(mc), null, 4, false);

        // .save-map
        add("save-map held", () -> {
            mapsBefore = maps();
            mc.player.getInventory().setSelectedSlot(1);
            type(".save-map 2");
        }, () -> checkNewMap(256, "map-held"), 40, true);
        add("look at frame", () -> {
            mapsBefore = maps();
            mc.player.getInventory().setSelectedSlot(5);
            lookAt(Vec3.atCenterOf(framePos));
        }, null, 10, false);
        add("save-map item frame", () -> type(".save-map"), () -> checkNewMap(128, "map-frame"), 40, true);
        add("save-map bad scale", () -> type(".save-map 99"), () -> chatHas("Scale must be a whole number from 1 to 8"), 20, false);
        add("look at floor", () -> {
            // Straight down, away from the item frame; the crosshair target updates on the next frames.
            mc.player.setXRot(90.0F);
            mc.player.xRotO = 90.0F;
        }, null, 10, false);
        add("save-map nothing", () -> type(".save-map"), () -> chatHas("Hold a filled map"), 20, false);

        // .dismount
        add("mount pig", () -> cmd("summon pig ~ ~ ~2 {NoAI:1b,Tags:[\"cmdpig\"]}", "ride @s mount @e[type=pig,tag=cmdpig,limit=1]"),
                () -> mc.player.isPassenger(), 40, false);
        add("dismount", () -> type(".dismount"), () -> !mc.player.isPassenger() && chatHas("Dismounting from") && stepTicks > 10
                && serverPlayer(player -> !player.isShiftKeyDown() && !player.isPassenger()), 60, true);
        add("dismount when not riding", () -> type(".dismount"), () -> chatHas("You are not riding anything"), 20, false);

        // .macro
        add("macro create", () -> {
            MacroManager.get().remove("cmdtest");
            type(".macro add cmdtest g");
            type(".macro line cmdtest /say macro slash line");
            type(".macro line cmdtest wait 400");
            type(".macro line cmdtest .server");
            type(".macro line cmdtest hello  from a macro");
            type(".macro line cmdtest wait soon");
        }, () -> chatHas("Created macro cmdtest to g") && chatHas("\"wait\" needs a delay") && macroLines("cmdtest") == 4
                && savedFileHas("\"/say macro slash line\""), 20, true);
        add("macro list", () -> type(".macro list cmdtest"), () -> chatHas("cmdtest [g] 4 lines") && chatHas("4. hello  from a macro"), 20, true);
        add("macro key press", () -> mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, new KeyEvent(InputConstants.KEY_G, 0, 0)),
                () -> chatHas("macro slash line") && chatHas("Brand:") && chatHas("hello from a macro") && !MacroManager.get().isRunning("cmdtest"), 80, true);
        add("macro waits", () -> {
            mc.keyboardHandler.keyPress(mc.getWindow().handle(), 0, new KeyEvent(InputConstants.KEY_G, 0, 0));
            type(".macro run cmdtest");
        }, () -> {
            // Before 400 ms only the /say line has run; after it, the rest.
            if (stepTicks == 5 && (chatHas("Brand:") || !chatHas("macro slash line"))) {
                throw new IllegalStateException("wait not honoured");
            }
            return stepTicks > 5 && chatHas("hello from a macro");
        }, 60, false);
        add("macro stop", () -> {
            type(".macro run cmdtest");
            CommandManager.runRunnable(() -> type(".macro stop"));
        }, () -> chatHas("Stopped 1 macro") && !MacroManager.get().isRunning("cmdtest"), 40, false);
        add("macro delline", () -> type(".macro delline cmdtest 3"), () -> macroLines("cmdtest") == 3, 20, false);
        add("macro remove", () -> type(".macro remove cmdtest"), () -> MacroManager.get().find("cmdtest") == null
                && !savedFileHas("cmdtest") && chatHas("Removed macro cmdtest"), 20, true);
        add("end", () -> {
        }, null, 20, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    /** As if typed in chat. */
    private static void type(String line) {
        Client.getInstance().commandManager.handleChatMessage(line);
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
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

    private static boolean serverPlayer(java.util.function.Predicate<ServerPlayer> test) {
        Minecraft mc = Minecraft.getInstance();
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        return player != null && test.test(player);
    }

    private static ItemStack paintedMap(ServerLevel level, ServerPlayer player, int pattern) {
        ItemStack map = MapItem.create(level, player.getBlockX() + pattern * 4096, player.getBlockZ(), (byte) 0, true, true);
        MapItemSavedData data = MapItem.getSavedData(map, level);
        for (int x = 0; x < 128; x++) {
            for (int z = 0; z < 128; z++) {
                int dx = x - 64;
                int dz = z - 64;
                MapColor color = pattern == 0
                        ? (dx * dx + dz * dz < 30 * 30 ? MapColor.WATER : (x / 16 + z / 16) % 2 == 0 ? MapColor.GRASS : MapColor.SAND)
                        : (x < 8 || z < 8 ? MapColor.NONE : (x + z) / 12 % 2 == 0 ? MapColor.COLOR_RED : MapColor.SNOW);
                data.setColor(x, z, color.getPackedId(MapColor.Brightness.NORMAL));
            }
        }
        return map;
    }

    private static void spawnDummy(Minecraft mc) {
        LocalPlayer self = mc.player;
        RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(UUID.nameUUIDFromBytes(DUMMY.getBytes()), DUMMY));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.GOLDEN_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        // Four blocks east, facing west (back at us).
        player.snapTo(self.getX() + 4, self.getY(), self.getZ(), 90.0F, 10.0F);
        player.setYHeadRot(90.0F);
        player.yBodyRot = 90.0F;
        player.setId(DUMMY_ID);
        mc.level.addEntity(player);
        dummy = player;
        // Face the dummy so screenshots show it.
        lookAt(player.getEyePosition());
    }

    private static void lookAt(Vec3 target) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 eyes = player.getEyePosition();
        double dx = target.x - eyes.x;
        double dy = target.y - eyes.y;
        double dz = target.z - eyes.z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
    }

    private static boolean suggests(String line, String expected) {
        CommandManager commands = Client.getInstance().commandManager;
        List<String> found = commands.getSuggestions(commands.parse(line), line.length()).join().getList().stream()
                .map(Suggestion::getText).toList();
        if (!found.contains(expected)) {
            LOGGER.warn("[CMDTEST] \"{}\" suggests {} (expected {})", line, found, expected);
            return false;
        }
        return true;
    }

    private static void openChatWithSuggestions(Minecraft mc, String text) {
        ChatScreen chat = new ChatScreen(text, false);
        mc.gui.setScreen(chat);
        CommandManager.runRunnable(() -> {
            try {
                Field field = ChatScreen.class.getDeclaredField("commandSuggestions");
                field.setAccessible(true);
                CommandSuggestions suggestions = (CommandSuggestions) field.get(chat);
                suggestions.updateCommandInfo();
                CommandManager.runRunnable(() -> suggestions.showSuggestions(false));
            } catch (ReflectiveOperationException exception) {
                LOGGER.error("[CMDTEST] could not open suggestions", exception);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static String chat() {
        try {
            Field field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            List<GuiMessage> messages = (List<GuiMessage>) field.get(Minecraft.getInstance().gui.hud.getChat());
            return messages.stream().map(message -> message.content().getString()).collect(Collectors.joining(" | "))
                    .replaceAll("§.", "");
        } catch (ReflectiveOperationException exception) {
            return "";
        }
    }

    private static boolean chatHas(String text) {
        return chat().contains(text);
    }

    private static int macroLines(String name) {
        Macro macro = MacroManager.get().find(name);
        return macro == null ? -1 : macro.steps().size();
    }

    private static boolean savedFileHas(String text) {
        try {
            return Files.readString(FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("macros.json")).contains(text);
        } catch (IOException exception) {
            return false;
        }
    }

    private static Set<Path> maps() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("maps");
        if (!Files.isDirectory(dir)) {
            return Set.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.collect(Collectors.toSet());
        } catch (IOException exception) {
            return Set.of();
        }
    }

    /** A new PNG appeared in sigma5/maps with the expected size and both opaque and (frame map) drawn pixels. */
    private static boolean checkNewMap(int size, String copyName) {
        for (Path file : maps()) {
            if (mapsBefore.contains(file) || !file.getFileName().toString().matches("map_\\d+_\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d(_x\\d)?\\.png")) {
                continue;
            }
            try {
                BufferedImage image = ImageIO.read(file.toFile());
                if (image == null || image.getWidth() != size || image.getHeight() != size || image.getRGB(size / 2, size / 2) >>> 24 != 0xFF) {
                    return false;
                }
                savedMap = file;
                Files.createDirectories(OUT);
                Files.copy(file, OUT.resolve(LocalTime.now().format(TIME) + "-" + copyName + "-" + file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                LOGGER.info("[CMDTEST] saved map {}", file);
                return true;
            } catch (IOException exception) {
                return false;
            }
        }
        return false;
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[CMDTEST] {}", line);
        String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
        Path file = OUT.resolve(LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[CMDTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        long failed = results.size() - passed;
        String summary = "CMD in-game check: " + passed + "/" + results.size() + " steps passed" + (failed > 0 ? " (" + failed + " FAILED)" : "");
        LOGGER.info("[CMDTEST] {}", summary);
        try {
            List<String> lines = new ArrayList<>(results);
            lines.add(summary);
            Files.createDirectories(OUT);
            Files.write(OUT.resolve("cmd-test-results.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("[CMDTEST] could not write results", e);
        }
        mc.stop();
    }
}

package com.mentalfrostbyte.jello.preview.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import com.mentalfrostbyte.jello.module.impl.gui.ItemHighlight;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.preview.ContainerMemory;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mentalfrostbyte.jello.preview.ItemHighlightRenderer;
import com.mentalfrostbyte.jello.preview.PeekScreen;
import com.mentalfrostbyte.jello.preview.PreviewPanel;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.preview.dev.ContainerScreenPreviewAccessor;
import com.mentalfrostbyte.mixin.preview.dev.MouseHandlerPreviewAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import com.mentalfrostbyte.jello.command.impl.EquipmentScreen;
import com.mentalfrostbyte.jello.containersearch.ChestCard;
import com.mentalfrostbyte.jello.module.impl.gui.ChestContents;
import com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch;
import com.mentalfrostbyte.jello.module.impl.gui.jello.ShulkerInfo;

/**
 * TODO(release-remove): lane PREVIEW's in-game check of InventoryPreview and ItemHighlight (pattern: M3DevCheck).
 * <p>Inert unless {@code SIGMA_PREVIEW_TEST} is set in a development launch. Then it picks Jello, creates a superflat
 * survival world with cheats, gives itself a dyed and an undyed filled shulker box, a filled map and an ender chest
 * (contents set with {@code /item}), opens the ender chest and a chest once (so they are cached and remembered), and
 * runs the scenarios: it opens screens, moves the cursor over slots through {@code MouseHandler}, and logs
 * {@code [PREVIEWTEST] PASS/FAIL <step>}. Reported steps save a screenshot to {@code SIGMA_PREVIEW_TEST_OUT}
 * (default {@code D:/Projects/SigmaRemade-progress/preview}) as {@code HHmm-<step>.png}, and the run ends with
 * {@code preview-test-results.txt} and closes the game.
 */
public final class PreviewDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_PREVIEW_TEST") != null;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_PREVIEW_TEST_OUT", "D:/Projects/SigmaRemade-progress/preview"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final String SHULKER_CONTENTS = "[container=[{slot:0,item:{id:\"minecraft:diamond\",count:64}},"
            + "{slot:1,item:{id:\"minecraft:golden_apple\",count:12}},{slot:3,item:{id:\"minecraft:diamond_sword\",count:1}},"
            + "{slot:9,item:{id:\"minecraft:ender_pearl\",count:16}},{slot:13,item:{id:\"minecraft:totem_of_undying\",count:1}},"
            + "{slot:17,item:{id:\"minecraft:experience_bottle\",count:48}},{slot:20,item:{id:\"minecraft:cobblestone\",count:37}},"
            + "{slot:26,item:{id:\"minecraft:netherite_ingot\",count:3}}]]";

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static double hoverX = -1;
    private static double hoverY = -1;
    private static int panelsAtStart;
    private static int marksAtStart;
    private static @Nullable BlockPos enderPos;
    private static @Nullable BlockPos chestPos;
    private static @Nullable BlockPos framePos;

    private PreviewDevCheck() {
    }

    /** From the client tick ({@code mixin.preview.dev.MinecraftPreviewDevMixin}). */
    public static void tick(Minecraft mc) {
        if (!ENABLED || phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        try {
            if (hoverX >= 0) {
                ((MouseHandlerPreviewAccessor) mc.mouseHandler).sigmaPreview$setXpos(hoverX);
                ((MouseHandlerPreviewAccessor) mc.mouseHandler).sigmaPreview$setYpos(hoverY);
            }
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
            LOGGER.error("[PREVIEWTEST] harness error", throwable);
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

        LevelSettings settings = new LevelSettings("Preview test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Preview test", "");
        LOGGER.info("[PREVIEWTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("preview".hashCode(), false, false),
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
            mc.gui.toastManager().clear();
            mc.gui.hud.getChat().clearMessages(false);
            panelsAtStart = PreviewPanel.panelsDrawn;
            marksAtStart = ItemHighlightRenderer.marksDrawn;
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[PREVIEWTEST] action of {} threw", current.name(), throwable);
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
        add("setup", () -> {
            mc.gui.toastManager().clear();
            enable(InventoryPreview.class);
            cmd("time set day", "weather clear", "gamerule doDaylightCycle false", "clear @s",
                    "item replace entity @s hotbar.0 with red_shulker_box" + SHULKER_CONTENTS,
                    "item replace entity @s hotbar.1 with shulker_box" + SHULKER_CONTENTS,
                    "item replace entity @s hotbar.2 with light_blue_shulker_box" + SHULKER_CONTENTS,
                    "item replace entity @s hotbar.3 with ender_chest",
                    "item replace entity @s inventory.0 with diamond 10",
                    "item replace entity @s hotbar.6 with totem_of_undying",
                    "item replace entity @s enderchest.0 with diamond 32",
                    "item replace entity @s enderchest.4 with emerald 20",
                    "item replace entity @s enderchest.10 with elytra",
                    "item replace entity @s enderchest.13 with shulker_box",
                    "item replace entity @s enderchest.22 with golden_carrot 50");
            BlockPos feet = mc.player.blockPosition();
            enderPos = feet.east(2);
            chestPos = feet.west(2);
            framePos = feet.north(2).above();
            cmd("setblock ~2 ~ ~ ender_chest",
                    "setblock ~-2 ~ ~ chest{Items:[{Slot:0b,id:\"minecraft:iron_ingot\",count:24},{Slot:4b,id:\"minecraft:bread\",count:9},"
                            + "{Slot:12b,id:\"minecraft:bow\",count:1},{Slot:20b,id:\"minecraft:arrow\",count:64}]}",
                    "setblock ~ ~1 ~-3 stone");
            onServer((server, player) -> {
                ServerLevel level = server.overworld();
                ItemStack map = MapItem.create(level, player.getBlockX(), player.getBlockZ(), (byte) 0, true, true);
                // A flat test world maps to nothing (all transparent), so paint a pattern: sand and grass checks, a lake.
                MapItemSavedData data = MapItem.getSavedData(map, level);
                for (int x = 0; x < 128; x++) {
                    for (int z = 0; z < 128; z++) {
                        int dx = x - 80;
                        int dz = z - 48;
                        MapColor color = dx * dx + dz * dz < 26 * 26 ? MapColor.WATER : (x / 16 + z / 16) % 2 == 0 ? MapColor.GRASS : MapColor.SAND;
                        data.setColor(x, z, color.getPackedId(MapColor.Brightness.NORMAL));
                    }
                }
                player.getInventory().setItem(4, map);
                BlockPos frameAt = player.blockPosition().north(2).above();
                ItemFrame frame = new ItemFrame(level, frameAt, Direction.SOUTH);
                frame.setItem(player.getInventory().getItem(0).copy());
                level.addFreshEntity(frame);
            });
        }, null, 30, false);

        // Ender chest: open it once so it is cached and saved.
        add("ender chest cached on open", () -> openBlock(enderPos), () -> mc.gui.screen() instanceof ContainerScreen, 60, false);
        add("ender chest saved on close", () -> {
        }, () -> {
            if (stepTicks == 10) {
                mc.player.closeContainer();
            }
            return stepTicks > 12 && mc.gui.screen() == null && EnderChestCache.current() != null
                    && Files.isRegularFile(EnderChestCache.directory().resolve(EnderChestCache.currentKey() + ".json"));
        }, 60, true);

        // A chest, for container memory.
        add("chest open", () -> openBlock(chestPos), () -> mc.gui.screen() instanceof ContainerScreen, 60, false);
        add("chest remembered", () -> {
        }, () -> {
            if (stepTicks == 10) {
                mc.player.closeContainer();
            }
            return stepTicks > 12 && mc.gui.screen() == null && ContainerMemory.size() > 0;
        }, 60, true);

        // Tooltips in the survival inventory.
        add("open inventory", () -> mc.gui.setScreen(new InventoryScreen(mc.player)), () -> mc.gui.screen() instanceof InventoryScreen, 20, false);
        hoverStep("shulker tooltip red", 0, true);
        hoverStep("shulker tooltip undyed", 1, true);
        hoverStep("shulker tooltip light blue", 2, true);
        hoverStep("ender chest tooltip", 3, true);
        hoverStep("map tooltip", 4, true);
        add("shift only on", () -> setting(InventoryPreview.class, InventoryPreview.SHIFT_ONLY, true), null, 2, false);
        hoverStep("shift only hides panel", 0, false);
        add("shift only off", () -> setting(InventoryPreview.class, InventoryPreview.SHIFT_ONLY, false), null, 2, false);

        // Middle-click peek, a tooltip inside it, then Esc back to the inventory.
        add("hover red shulker", () -> hoverInventorySlot(0), null, 4, false);
        add("middle-click opens peek", () -> {
            MouseButtonEvent event = new MouseButtonEvent(guiX(), guiY(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_MIDDLE, 0));
            mc.gui.screen().mouseClicked(event, false);
        }, () -> mc.gui.screen() instanceof PeekScreen, 20, true);
        add("peek tooltip", () -> {
            float[] at = ((PeekScreen) mc.gui.screen()).slotCenter(13);
            hoverGui(at[0], at[1]);
        },
                () -> mc.gui.screen() instanceof PeekScreen, 10, true);
        add("peek closes to inventory", () -> mc.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)),
                () -> mc.gui.screen() instanceof InventoryScreen, 20, true);

        // ItemHighlight.
        add("highlight background", () -> {
            enable(ItemHighlight.class);
            setting(ItemHighlight.class, ItemHighlight.ITEMS, new ArrayList<>(List.of(Items.DIAMOND, Items.TOTEM_OF_UNDYING, Items.ENDER_CHEST)));
            hoverGui(4, 4);
        }, PreviewDevCheck::marked, 10, true);
        add("highlight outline", () -> setting(ItemHighlight.class, ItemHighlight.STYLE, "Outline"), PreviewDevCheck::marked, 10, true);
        add("highlight hotbar", () -> {
            setting(ItemHighlight.class, ItemHighlight.STYLE, "Background");
            mc.gui.setScreen(null);
        }, () -> mc.gui.screen() == null && marked(), 10, true);
        add("highlight chest", () -> openBlock(chestPos), () -> mc.gui.screen() instanceof ContainerScreen && stepTicks > 8 && marked(), 30, true);
        add("close chest", () -> mc.player.closeContainer(), null, 10, false);

        // Held item preview above the hotbar.
        add("select away", () -> mc.player.getInventory().setSelectedSlot(7), null, 10, false);
        add("held item preview", () -> mc.player.getInventory().setSelectedSlot(0), () -> panelDrawn(), 20, true);

        // Container memory: look at the chest and the ender chest with the key "held".
        add("container memory chest", () -> {
            ContainerMemory.devForceKey = true;
            mc.player.getInventory().setSelectedSlot(7);
            lookAt(Vec3.atCenterOf(chestPos));
        }, () -> stepTicks > 30 && panelDrawn(), 60, true);
        add("container memory ender chest", () -> lookAt(Vec3.atCenterOf(enderPos)), () -> stepTicks > 6 && panelDrawn(), 30, true);
        add("memory key released", () -> ContainerMemory.devForceKey = false, null, 2, false);

        // .peek through lane D's command: the held shulker, then the item frame's.
        add("peek command held", () -> {
            mc.player.getInventory().setSelectedSlot(0);
            Client.getInstance().commandManager.handleChatMessage(".peek");
        }, () -> mc.gui.screen() instanceof PeekScreen || mc.gui.screen() instanceof ShulkerBoxScreen, 20, true);
        add("close peek", () -> mc.gui.setScreen(null), null, 4, false);
        add("look at item frame", () -> {
            mc.player.getInventory().setSelectedSlot(7);
            lookAt(Vec3.atCenterOf(framePos));
        }, null, 10, false);
        add("peek item frame target", () -> PeekScreen.open(PeekScreen.target()),
                () -> mc.gui.screen() instanceof PeekScreen peek && peek.stack().has(net.minecraft.core.component.DataComponents.CONTAINER), 20, true);
        add("close frame peek", () -> mc.gui.setScreen(null), null, 4, false);

        // Creative tabs: the hotbar row of the creative screen.
        add("creative", () -> cmd("gamemode creative"), null, 20, false);
        add("open creative", () -> mc.gui.setScreen(new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), false)),
                () -> mc.gui.screen() instanceof CreativeModeInventoryScreen, 20, false);
        hoverStep("creative shulker tooltip", 0, true);
        add("survival", () -> {
            mc.gui.setScreen(null);
            cmd("gamemode survival");
        }, null, 10, false);

        // The other container overlays: the chest card, the search field, the Jello shulker panel and .inventory's screen.
        // The chest is opened with both modules on, so that container memory records it for the card.
        add("search field", () -> {
            hoverX = -1;
            enable(ContainerSearch.class);
            enable(ChestContents.class);
            openBlock(chestPos);
        }, () -> mc.gui.screen() instanceof ContainerScreen && stepTicks > 12, 40, true);
        add("close search chest", () -> mc.player.closeContainer(), null, 10, false);
        add("chest card", () -> lookAt(Vec3.atCenterOf(chestPos)), () -> stepTicks > 30 && ChestCard.showingCard(), 80, true);
        add("shulker panel", () -> {
            Client.getInstance().getModule(InventoryPreview.class).setState(false);
            enable(ShulkerInfo.class);
            mc.gui.setScreen(new InventoryScreen(mc.player));
            hoverInventorySlot(0);
        }, () -> stepTicks > 12, 40, true);
        // as after one notch of the scroll wheel: the first item is picked and its tooltip shows
        add("shulker panel item", () -> Client.getInstance().getModule(ShulkerInfo.class).field23841 = 0,
                () -> stepTicks > 8, 20, true);
        add("close shulker panel", () -> mc.gui.setScreen(null), null, 4, false);
        add("equipment screen", () -> {
            cmd("item replace entity @s armor.head with diamond_helmet", "item replace entity @s armor.chest with elytra",
                    "item replace entity @s armor.legs with iron_leggings", "item replace entity @s armor.feet with golden_boots",
                    "item replace entity @s weapon.offhand with shield");
            mc.gui.setScreen(new EquipmentScreen(mc.player));
        }, () -> mc.gui.screen() instanceof EquipmentScreen && stepTicks > 15, 40, true);
        add("close equipment screen", () -> mc.gui.setScreen(null), null, 4, false);

        add("end", () -> {
            hoverX = -1;
        }, null, 40, false);
    }

    /** Hovers the hotbar slot {@code index} of the open inventory screen; expects a Jello panel or none. */
    private static void hoverStep(String name, int index, boolean expectPanel) {
        add(name, () -> hoverInventorySlot(index),
                () -> stepTicks > 6 && (expectPanel ? panelDrawn() : PreviewPanel.panelsDrawn == panelsAtStart), 30, true);
    }

    private static boolean marked() {
        return ItemHighlightRenderer.marksDrawn > marksAtStart;
    }

    private static boolean panelDrawn() {
        return PreviewPanel.panelsDrawn > panelsAtStart;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    private static void onServer(java.util.function.BiConsumer<IntegratedServer, ServerPlayer> task) {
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
            LOGGER.warn("[PREVIEWTEST] {} is not registered", type.getSimpleName());
            return;
        }
        module.setEnabled(true);
        if (!module.isEnabled()) {
            // Still @InDevelopment: force it on like HudCapture (these modules use no event bus).
            module.enabled = true;
            LOGGER.info("[PREVIEWTEST] {} is @InDevelopment, forced on", module.getName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void openBlock(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        lookAt(Vec3.atCenterOf(pos));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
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

    /** Puts the cursor on the centre of the open container screen's slot for player inventory index {@code index}. */
    private static void hoverInventorySlot(int index) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            throw new IllegalStateException("no container screen open");
        }
        ContainerScreenPreviewAccessor accessor = (ContainerScreenPreviewAccessor) screen;
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container instanceof Inventory && slot.getContainerSlot() == index && slot.isActive()) {
                hoverGui(accessor.sigmaPreview$getLeftPos() + slot.x + 8, accessor.sigmaPreview$getTopPos() + slot.y + 8);
                return;
            }
        }
        throw new IllegalStateException("no slot for inventory index " + index);
    }

    private static void hoverGui(double guiX, double guiY) {
        Window window = Minecraft.getInstance().getWindow();
        hoverX = guiX * window.getScreenWidth() / window.getGuiScaledWidth();
        hoverY = guiY * window.getScreenHeight() / window.getGuiScaledHeight();
        MouseHandlerPreviewAccessor mouse = (MouseHandlerPreviewAccessor) Minecraft.getInstance().mouseHandler;
        mouse.sigmaPreview$setXpos(hoverX);
        mouse.sigmaPreview$setYpos(hoverY);
    }

    private static double guiX() {
        Window window = Minecraft.getInstance().getWindow();
        return hoverX * window.getGuiScaledWidth() / window.getScreenWidth();
    }

    private static double guiY() {
        Window window = Minecraft.getInstance().getWindow();
        return hoverY * window.getGuiScaledHeight() / window.getScreenHeight();
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[PREVIEWTEST] {}", line);
        String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
        Path file = OUT.resolve(LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[PREVIEWTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        ContainerMemory.devForceKey = false;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "PREVIEW in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[PREVIEWTEST] {}", summary);
        try {
            List<String> lines = new ArrayList<>(results);
            lines.add(summary);
            Files.createDirectories(OUT);
            Files.write(OUT.resolve("preview-test-results.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("[PREVIEWTEST] could not write results", e);
        }
        mc.stop();
    }
}

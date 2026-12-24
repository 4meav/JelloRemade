package com.mentalfrostbyte.jello.debug.capture;

import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import com.mentalfrostbyte.jello.module.impl.render.LogoutSpots;
import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloUiPrefs;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.compat.via.ViaDevCheck;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.module.impl.render.BreakIndicators;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.BasicClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.ClickTP;
import com.mentalfrostbyte.jello.module.impl.misc.NoteblockPlayer;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.containersearch.ContainerFinder;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.hooks.BreakHold;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.util.List;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.Locale;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.ClassicAltScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.mine.MineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings.BaritoneSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.target.GotoScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DemoMusicSource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.EmptyStateDemo;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.hypixel.QuickplayScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen;
import com.mentalfrostbyte.jello.gui.host.PlaceholderScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinLibrary;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

/**
 * Capture commands for the UI 6 port's before/after shots ({@code tests/visual/scenarios/ui6port-*.txt}):
 * <ul>
 *   <li>{@code hud show|hide <element id>}, {@code hud reset}, {@code hud place <id> <anchor> <x> <y>},
 *       {@code hud editor}, {@code hud ids}</li>
 *   <li>{@code gamekey <glfw code|up|down|left|right|enter>}: a key press with no screen open (TabGUI, KeyStrokes)</li>
 *   <li>{@code gamehold playerlist|attack on|off}: that key held down or let go</li>
 *   <li>{@code pill <title>|<detail>}: a status pill popup</li>
 *   <li>{@code cosmetics wear|clear|others|camera|fov|fly ...}: dress the player and look at them (CosmeticsCapture)</li>
 *   <li>{@code mine <x> <y> <z>} and {@code mine stop}: keep breaking a block (break ring)</li>
 *   <li>{@code goto <x> <y> <z>} and {@code goto stop}: a pathing job (guide arrow, pill)</li>
 *   <li>{@code music fake <artist - title>} and {@code music stop}: the music HUD without a stream or a download</li>
 *   <li>{@code field <module>|<field>|<value>}: sets a module's private field (Murderer's finding, the DVD's place)</li>
 *   <li>{@code clickgui settings <module>}: the ClickGUI's settings popup for a module, wherever its row is scrolled to
 *       </li>
 *   <li>{@code clickgui dialog}: the music player's "Dependencies." dialog</li>
 *   <li>{@code profile duplicate}: a second profile, so the ClickGUI shows its profile switcher</li>
 *   <li>{@code screen hub|goto|mine|bsettings|chains|multiplayer|schematics|skins|settings|classicalt|nowplaying|
 *       emptystate|stats|screenshots|quickplay|wardrobe|emotes|placeholder}: a screen no other command opens</li>
 *   <li>{@code servers demo|via|clear}: the saved server list: three made-up loopback servers, two servers with rules on
 *   file (PvP Legacy bans ViaFabricPlus) and one loopback, or none</li>
 *   <li>{@code rules <address>|off}: Jello Legit as if on that server (its rules lock modules, the toast shows), no connection</li>
 *   <li>{@code fixture shots|schematics|skins}: made-up screenshots, schematic files and library skins</li>
 *   <li>{@code player demo|off}: Now Playing's stand-in player (a queue of songs, no stream)</li>
 * </ul>
 */
final class PortCommands {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Capture");

    private static BlockPos mining;
    private static boolean miningHooked;

    private PortCommands() {
    }

    /** @return false when {@code cmd} is not one of these */
    static boolean execute(String cmd, String arg) {
        switch (cmd) {
            case "hud" -> hud(arg.split("\\s+"));
            case "mine" -> mine(arg.split("\\s+"));
            case "goto" -> goTo(arg.split("\\s+"));
            case "music" -> music(arg.split("\\s+", 2));
            case "field" -> field(arg.split("\\s*\\|\\s*"));
            case "clickgui" -> clickGui(arg.split("\\s+", 2));
            case "profile" -> {
                ProfileManager profiles = ProfileManager.current();
                profiles.duplicateConfig(profiles.getCurrentConfig());
            }
            case "screen" -> {
                if (arg.equals("wardrobe")) {
                    WardrobeScreen.open();
                } else if (arg.equals("schematics")) {
                    com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens.schematics(null);
                } else {
                    SigmaScreenHost.open(screen(arg));
                }
            }
            case "servers" -> servers(arg);
            case "rules" -> com.mentalfrostbyte.jello.network.ServerLocks.devJoin(arg.equals("off") ? null : arg);
            case "serverrules" -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(
                    new com.mentalfrostbyte.jello.network.ui.ServerRulesScreen(arg.isBlank() ? null : arg,
                            net.minecraft.client.Minecraft.getInstance().gui.screen()));
            case "fixture" -> fixture(arg);
            case "proxy" -> com.mentalfrostbyte.jello.network.proxy.ProxyCapture.run(arg);
            case "esp" -> esp(arg.split("\\s+"));
            case "player" -> NowPlayingSource.install(arg.equals("demo") ? new DemoMusicSource() : null);
            case "spotify" -> SpotifyCaptures.run(arg); // b5-spotify: the demo Spotify account and its states
            case "computersound" -> com.mentalfrostbyte.jello.music.bars.ComputerSoundCapture.run(arg); // the music bars' "Computer sound"
            case "gamekey" -> EventBus.call(new EventKeyPress(key(arg), false, null));
            case "gamehold" -> {
                String[] p = arg.split("\\s+");
                net.minecraft.client.Options options = Minecraft.getInstance().options;
                net.minecraft.client.KeyMapping key = p[0].equals("attack") ? options.keyAttack : p[0].equals("use") ? options.keyUse : options.keyPlayerList;
                key.setDown(p[1].equals("on"));
                if (key.isDown()) {
                    net.minecraft.client.KeyMapping.click(key.getDefaultKey()); // a press counts as a click too
                }
            }
            case "cosmetics" -> com.mentalfrostbyte.jello.cosmetics.CosmeticsCapture.run(arg);
            case "pill" -> {
                String[] p = arg.split("\\s*\\|\\s*");
                StatusPill.post(p[0], p.length > 1 ? p[1] : null);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * {@code servers demo}: three local servers; {@code servers via}: two with rules on file, one banning ViaFabricPlus;
     * {@code servers viafabric}: one with a version pinned in its address, as ViaFabric pins them.
     */
    private static void servers(String preset) {
        ServerList list = new ServerList(Minecraft.getInstance());
        list.load();
        while (list.size() > 0) {
            list.remove(list.get(0));
        }
        String[][] made = switch (preset) {
            case "demo" -> new String[][]{{"Jello Test", "127.0.0.1:25601"}, {"Friends SMP", "127.0.0.1:25602"}, {"Creative", "127.0.0.1:9"}};
            case "via" -> new String[][]{{"PvP Legacy", "pvplegacy.net"}, {"Hypixel", "mc.hypixel.net"}, {"Jello Test", "127.0.0.1:25601"}};
            case "viafabric" -> new String[][]{{"Old Survival", "old.example.org._v1_12_2.viafabric"}, {"Jello Test", "127.0.0.1:25601"}};
            default -> new String[0][];
        };
        for (String[] server : made) {
            list.add(new ServerData(server[0], server[1], ServerData.Type.OTHER), false);
        }
        list.save();
    }

    /** Small made-up content for the screens that list files, under this checkout's run folder. */
    private static void fixture(String kind) {
        Path game = FabricLoader.getInstance().getGameDir();
        try {
            switch (kind) {
                case "shots" -> {
                    Path dir = Files.createDirectories(game.resolve("screenshots"));
                    String[] names = {"2026-12-01_18.30.00", "2026-12-01_12.05.10", "2026-11-28_21.14.40",
                            "2026-11-28_09.02.00", "2026-11-20_16.45.30", "2026-11-02_11.11.11"};
                    for (int i = 0; i < names.length; i++) {
                        ImageIO.write(scene(i), "png", dir.resolve(names[i] + ".png").toFile());
                    }
                }
                case "schematics" -> {
                    Path dir = Files.createDirectories(game.resolve("schematics"));
                    hut(dir.resolve("Starter house.nbt"), 7, 4, 7, "minecraft:oak_planks", 3);
                    hut(dir.resolve("Watch tower.nbt"), 5, 9, 5, "minecraft:stone_bricks", 2);
                    hut(dir.resolve("Bridge.nbt"), 3, 2, 12, "minecraft:cobblestone", 1);
                }
                case "skins" -> {
                    if (SkinLibrary.skins().isEmpty()) {
                        SkinLibrary.add(skin(0x2E7D5B), "Forest", false, "file", null);
                        SkinLibrary.add(skin(0x7A3FB0), "Violet", true, "file", null);
                        SkinLibrary.add(skin(0xC0562F), "Ember", false, "file", null);
                    }
                }
                case "via" -> {
                    // a stand-in ViaFabricPlus on vanilla's multiplayer screen, where the version slider lives
                    ViaDevCheck.installSimulated();
                    JelloUiPrefs.setCustomMultiplayer(false);
                    Minecraft.getInstance().gui.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
                }
                case "disconnect" -> Minecraft.getInstance().gui.setScreen(new DisconnectedScreen(new TitleScreen(),
                        Component.literal("Connection Lost"), Component.literal("Internal server error")));
                case "reconnect-target" -> AutoReconnect.onStartConnecting(ServerAddress.parseString("127.0.0.1:25601"),
                        new ServerData("Jello Test", "127.0.0.1:25601", ServerData.Type.OTHER));
                case "furnace" -> {
                    // open the furnace under the crosshair, so NameTags starts tracking it
                    Minecraft mc = Minecraft.getInstance();
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, (BlockHitResult) mc.hitResult);
                }
                case "logout" -> {
                    // every remote player leaves: LogoutSpots marks where it stood
                    Minecraft mc = Minecraft.getInstance();
                    for (Player player : List.copyOf(mc.level.players())) {
                        if (player instanceof RemotePlayer) {
                            Client.getInstance().moduleManager.getModuleByClass(LogoutSpots.class).onReceivePacket(
                                    new EventReceivePacket(new ClientboundPlayerInfoRemovePacket(List.of(player.getUUID()))));
                            mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED);
                        }
                    }
                }
                case "arm" -> {
                    // gear on the fake players, for NameTags' item row
                    for (Player player : Minecraft.getInstance().level.players()) {
                        if (player instanceof RemotePlayer) {
                            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
                            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
                        }
                    }
                }
                case "inventory" -> Minecraft.getInstance().gui.setScreen(new InventoryScreen(Minecraft.getInstance().player));
                case "pause" -> Minecraft.getInstance().gui.setScreen(new PauseScreen(true));
                case "close" -> Minecraft.getInstance().player.closeContainer();
                default -> throw new UnsupportedOperationException("fixture " + kind);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Stand-ins for what the world modules only learn from a live server: {@code esp break x y z stage},
     * {@code esp totem}, {@code esp found x y z}, {@code esp notes (x y z)...}, {@code esp clickpath (x y z)...},
     * {@code esp waypoint name x y z rrggbb}, {@code esp placement x y z file}.
     */
    private static void esp(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        ModuleManager modules = Client.getInstance().moduleManager;
        try {
            switch (a[0]) {
                case "break" -> modules.getModuleByClass(BreakIndicators.class).onReceivePacket(new EventReceivePacket(
                        new ClientboundBlockDestructionPacket(999, pos(a, 1), Integer.parseInt(a[4]))));
                case "totem" -> {
                    for (Player player : mc.level.players()) {
                        if (player instanceof RemotePlayer) {
                            TotemPops.onEntityEvent(player, (byte) 35);
                        }
                    }
                }
                case "found" -> {
                    BlockPos at = pos(a, 1);
                    ContainerCache.Entry entry = new ContainerCache.Entry(mc.level.dimension(), at, null, "Chest", List.of(), 27,
                            System.currentTimeMillis());
                    set(ContainerFinder.class, null, "last", List.of(new ContainerFinder.Result(entry, 1, false, 1.0, true)));
                    set(ContainerFinder.class, null, "highlightedAt", System.currentTimeMillis());
                }
                case "notes" -> {
                    List<BlockPos> spots = new ArrayList<>();
                    for (int i = 1; i + 2 < a.length; i += 3) {
                        spots.add(pos(a, i));
                    }
                    NoteblockPlayer player = modules.getModuleByClass(NoteblockPlayer.class);
                    List<BlockPos> highlighted = get(NoteblockPlayer.class, player, "highlighted");
                    highlighted.clear();
                    highlighted.addAll(spots);
                }
                case "clickpath" -> {
                    ClickTP clickTp = modules.getModuleByClass(ClickTP.class);
                    for (Module mode : clickTp.moduleArray) {
                        if (mode instanceof BasicClickTP basic) {
                            List<Vec3> path = get(BasicClickTP.class, basic, "positions");
                            path.clear();
                            for (int i = 1; i + 2 < a.length; i += 3) {
                                path.add(new Vec3(Double.parseDouble(a[i]), Double.parseDouble(a[i + 1]), Double.parseDouble(a[i + 2])));
                            }
                        }
                    }
                }
                case "waypoint" -> WaypointStore.current().add(Waypoint.create(a[1], pos(a, 2), mc.level.dimension(),
                        0xFF000000 | Integer.parseInt(a[5], 16), "pin", Waypoint.Type.MANUAL));
                case "placement" -> {
                    SchematicManager manager = SchematicManager.get();
                    manager.refresh();
                    manager.select(String.join(" ", Arrays.copyOfRange(a, 4, a.length)), pos(a, 1));
                    manager.setPreviewEnabled(true);
                    manager.setGhostsEnabled(true);
                }
                default -> throw new UnsupportedOperationException("esp " + a[0]);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BlockPos pos(String[] a, int i) {
        return new BlockPos(Integer.parseInt(a[i]), Integer.parseInt(a[i + 1]), Integer.parseInt(a[i + 2]));
    }

    private static void set(Class<?> type, Object owner, String name, Object value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    @SuppressWarnings("unchecked")
    private static <T> T get(Class<?> type, Object owner, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(owner);
    }

    /** A flat landscape, different for each {@code i}. */
    private static BufferedImage scene(int i) {
        BufferedImage image = new BufferedImage(960, 540, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, Color.getHSBColor(0.55F + i * 0.07F, 0.55F, 0.75F), 0, 540,
                Color.getHSBColor(0.08F + i * 0.05F, 0.35F, 0.95F)));
        g.fillRect(0, 0, 960, 540);
        g.setColor(new Color(0xFFF3C4));
        g.fillOval(120 + i * 110, 70 + i * 14, 90, 90);
        g.setColor(Color.getHSBColor(0.30F + i * 0.03F, 0.5F, 0.45F));
        g.fillPolygon(new int[]{0, 220 + i * 40, 520, 960, 960, 0}, new int[]{390, 250, 370, 300, 540, 540}, 6);
        g.dispose();
        return image;
    }

    /** A vanilla structure file: a floor and four walls of one block; {@code age} orders the list. */
    private static void hut(Path file, int width, int height, int length, String block, int age) throws IOException {
        CompoundTag state = new CompoundTag();
        state.putString("Name", block);
        ListTag palette = new ListTag();
        palette.add(state);
        ListTag blocks = new ListTag();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                for (int z = 0; z < length; z++) {
                    if (y == 0 || x == 0 || x == width - 1 || z == 0 || z == length - 1) {
                        CompoundTag placed = new CompoundTag();
                        placed.put("pos", ints(x, y, z));
                        placed.putInt("state", 0);
                        blocks.add(placed);
                    }
                }
            }
        }
        CompoundTag tag = NbtUtils.addCurrentDataVersion(new CompoundTag());
        tag.put("size", ints(width, height, length));
        tag.put("palette", palette);
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        NbtIo.writeCompressed(tag, file);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_600_000_000_000L - age * 86_400_000L));
    }

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int value : values) {
            list.add(IntTag.valueOf(value));
        }
        return list;
    }

    /** A 64x64 skin with a shirt of {@code shirt}. */
    private static byte[] skin(int shirt) throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(0x4A2F1B));
        g.fillRect(0, 0, 32, 16);
        g.setColor(new Color(0xC99673));
        g.fillRect(8, 8, 8, 8);
        g.setColor(new Color(0x3B3B8F));
        g.fillRect(9, 12, 2, 1);
        g.fillRect(13, 12, 2, 1);
        g.setColor(new Color(shirt));
        g.fillRect(16, 16, 24, 16);
        g.fillRect(40, 16, 16, 16);
        g.fillRect(32, 48, 16, 16);
        g.setColor(new Color(0x2F3A56));
        g.fillRect(0, 16, 16, 16);
        g.fillRect(16, 48, 16, 16);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static Screen screen(String name) {
        return switch (name) {
            case "hub" -> new BaritoneHubScreen();
            case "goto" -> new GotoScreen();
            case "mine" -> new MineScreen();
            case "bsettings" -> new BaritoneSettingsScreen();
            case "chains" -> new ChainScreen(true);
            case "multiplayer" -> new JelloMultiplayerScreen();
            case "skins" -> new SkinsScreen();
            case "settings" -> new JelloSettingsScreen();
            case "classicalt" -> new ClassicAltScreen();
            case "nowplaying" -> new NowPlayingScreen();
            case "emptystate" -> new EmptyStateDemo();
            case "stats" -> new StatsScreen();
            case "screenshots" -> new ScreenshotsScreen();
            case "quickplay" -> new QuickplayScreen();
            case "emotes" -> new EmoteWheelScreen();
            case "placeholder" -> new PlaceholderScreen("Jello Maps");
            default -> throw new UnsupportedOperationException("screen " + name);
        };
    }

    private static int key(String name) {
        return switch (name) {
            case "right" -> 262;
            case "left" -> 263;
            case "down" -> 264;
            case "up" -> 265;
            case "enter" -> 257;
            default -> Integer.parseInt(name);
        };
    }

    private static void hud(String[] a) {
        switch (a[0]) {
            case "show", "hide" -> {
                SigmaHudElement element = element(a[1]);
                HudLayoutStore.set(element.id(), HudLayoutStore.get(element).withShown(a[0].equals("show")));
            }
            case "place" -> {
                SigmaHudElement element = element(a[1]);
                HudLayout layout = HudLayoutStore.get(element);
                HudLayoutStore.set(element.id(), new HudLayout(SigmaHudElement.Anchor.valueOf(a[2].toUpperCase(Locale.ROOT)),
                        Integer.parseInt(a[3]), Integer.parseInt(a[4]), layout.layer(), true, layout.scale()));
            }
            case "reset" -> HudLayoutStore.resetAll();
            case "editor" -> Ui6HudEditorScreen.open();
            case "ids" -> HudRegistry.all().forEach(e -> LOGGER.info("[capture] hud element {} shown={} visible={}",
                    e.id(), HudLayoutStore.get(e).shown(), e.isVisible()));
            default -> throw new UnsupportedOperationException("hud " + a[0]);
        }
    }

    private static void music(String[] a) {
        MusicManager music = Client.getInstance().musicManager;
        if (a[0].equals("stop")) {
            set(music, "playing", false);
            return;
        }
        // two fixed pictures stand in for the song's cover, the spectrum is a fixed wave; tick() makes the textures
        set(music, "thumbnailImage", picture(320, 180));
        music.scaledThumbnail = picture(100, 100);
        music.songTitle = a[1];
        set(music, "processing", true);
        set(music, "thumbnailReady", true);
        set(music, "playing", true);
        double[] frame = new double[200];
        for (int i = 0; i < frame.length; i++) {
            double height = 5 + 150 * Math.abs(Math.sin(i * 0.37)) * (1 - i / 250.0);
            frame[i] = 144 * height * height; // the HUD draws sqrt(v) / 12 - 5
        }
        music.visualizerData.clear();
        music.visualizerData.add(frame);
    }

    private static void clickGui(String[] a) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || !(host.getRoot() instanceof ClickGuiScreen screen)) {
            throw new IllegalArgumentException("clickgui settings <module> | dialog, with the ClickGUI open");
        }
        if (a[0].equals("dialog")) {
            dialog(screen);
            return;
        }
        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getName().equalsIgnoreCase(a[1])) {
                for (CustomGuiScreen child : screen.getChildren()) {
                    if (child instanceof PanelGroup panel && panel.category == module.getCategoryBasedOnMode()) {
                        panel.method13508(module);
                        return;
                    }
                }
            }
        }
        throw new IllegalArgumentException("no ClickGUI panel has " + a[1]);
    }

    /** The music player's "Dependencies." dialog, which otherwise needs a song list and a machine without yt-dlp. */
    private static void dialog(ClickGuiScreen screen) {
        screen.runThisOnDimensionUpdate(() -> {
            Alert alert = new Alert(screen, "music", true, "Dependencies.",
                    new AlertComponent(ComponentType.HEADER, "Music", 40),
                    new AlertComponent(ComponentType.FIRST_LINE, "Jello Music requires:", 20),
                    new AlertComponent(ComponentType.FIRST_LINE, "- yt-dlp (github.com/yt-dlp)", 30),
                    new AlertComponent(ComponentType.BUTTON, "Download", 55));
            screen.showAlert(alert);
            alert.method13603(true);
        });
    }

    private static BufferedImage picture(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x3D99F6), width, height, new Color(0xF5A524)));
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    private static void field(String[] a) {
        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getName().equalsIgnoreCase(a[0])) {
                set(module, a[1], a[2]);
                return;
            }
        }
        throw new IllegalArgumentException("no module " + a[0]);
    }

    /** Sets a private field; a string value is parsed as the field's type. */
    private static void set(Object target, String name, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            if (value instanceof String text) {
                Class<?> type = field.getType();
                value = type == boolean.class ? Boolean.valueOf(text) : type == int.class ? Integer.valueOf(text)
                        : type == float.class ? Float.valueOf(text) : text;
            }
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(target.getClass().getSimpleName() + "." + name, e);
        }
    }

    private static void goTo(String[] a) {
        if (a[0].equals("stop")) {
            PathingService.get().stop();
            return;
        }
        BlockPos pos = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
        PathingService.get().goTo(pos, Minecraft.getInstance().level.dimension(), GotoOptions.defaults("Home"));
    }

    private static void mine(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        if (a[0].equals("stop")) {
            mining = null;
            mc.gameMode.stopDestroyBlock();
            return;
        }
        if (!miningHooked) {
            miningHooked = true;
            // without a holder, vanilla aborts the break on every tick the attack key is up
            BreakHold.add(() -> mining != null);
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (mining != null && client.gameMode != null && client.level != null) {
                    client.gameMode.continueDestroyBlock(mining, Direction.NORTH);
                }
            });
        }
        mining = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
        mc.gameMode.startDestroyBlock(mining, Direction.NORTH);
    }

    private static SigmaHudElement element(String id) {
        SigmaHudElement element = HudRegistry.get(id);
        if (element == null) {
            throw new IllegalArgumentException("no HUD element " + id);
        }
        return element;
    }
}

package com.mentalfrostbyte.jello.gui.impl.jello.multiplayer;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Dropdown;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloUiPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.network.ViaJoinWarning;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.logging.LogUtils;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyChoices;
import com.mentalfrostbyte.jello.network.proxy.ProxyException;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyPicker;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.server.LanServer;
import net.minecraft.client.server.LanServerDetection;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;
import org.slf4j.Logger;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The Jello Multiplayer screen (lane C2): the server list in the Alt Manager's look, replacing vanilla's
 * {@code JoinMultiplayerScreen} in Jello mode while {@link JelloUiPrefs#customMultiplayer()} is on.
 * <ul>
 *   <li>Saved (servers.dat, in its order), LAN (vanilla's LAN detection) and Recent ({@link ServerHistory}) tabs; sort,
 *   search, Add and Edit dialogs, Remove with a confirmation, Copy address, a direct-connect bar.</li>
 *   <li>Status comes from vanilla's {@link ServerStatusPinger}, run on worker threads as vanilla does; the selected
 *   server is pinged again every {@link #LIVE_PING_MS} for the ping sparkline (on a scratch {@link ServerData}, so the
 *   card never flickers to "pinging").</li>
 *   <li>Double-click a card or press Return to join; drag cards in "Custom order" to reorder servers.dat.</li>
 *   <li>Everything the screen draws is a string built when the data changes ({@link ServerEntry#refresh}); the work
 *   per frame is drawing.</li>
 * </ul>
 * The pings, the LAN detector and the textures live while the screen shows; a client tick listener stops them when
 * it is left (a join, Escape) and starts them again if it comes back (Back from a failed connection).
 * <p>With ViaFabricPlus present the header has the Jello Portal ({@link VersionPicker}), and the side panel says which version
 * the selected server joins with. In Jello Legit with ViaFabricPlus loaded, a server whose rules ban it is marked on its card
 * and in the panel ({@link ViaJoinWarning}; joining it asks first).
 */
public class JelloMultiplayerScreen extends Screen {
    static final long LIVE_PING_MS = 5000L;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long PING_TIMEOUT_MS = 12000L;
    private static final int PAD = 38;
    private static final int GAP = 37;
    private static final int CARD_H = 106;
    private static final int CARD_STEP = 120;
    private static final int CARDS_TOP = 157;
    private static final int PANEL_TOP = 143;
    private static final int TABS_Y = 108;
    private static final int RADIUS = 8;
    private static final int MAX_HEADS = 7;
    private static final int MAX_RECENT = 20;
    private static final int TAB_SAVED = 0;
    private static final int TAB_LAN = 1;
    private static final int TAB_RECENT = 2;
    /** The direct-connect hint, longest first: the first that fits the field is shown. */
    private static String[] directHints() {
        return new String[]{JelloText.t("screens.multiplayer.hint1", "Type an address and press Enter to join without saving"),
                JelloText.t("screens.multiplayer.hint2", "Type an address and press Enter to join"), JelloText.t("screens.multiplayer.hint3", "Type an address and press Enter"), JelloText.t("screens.multiplayer.hint4", "Address, then Enter to join"), JelloText.t("screens.multiplayer.hint5", "Address")};
    }
    private static final int ACCENT = ColorHelper.field27961.getPrimaryColor();
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.85F);
    private static final int GREY = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int FAINT = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F);
    private static final int BOX = 0xFFF2F3F5;
    private static final int OFFLINE_CARD = 0xFFF7F8F9;
    private static final int CHIP = 0xFFE6F1FE;
    private static final int SPARK_FILL = 0xFFE8F2FE;
    private static final ThreadPoolExecutor PINGS = new ScheduledThreadPoolExecutor(
            5, new ThreadFactoryBuilder().setNameFormat("Sigma server pinger #%d").setDaemon(true).build());
    private static @Nullable JelloMultiplayerScreen current;
    private static boolean tickInstalled;

    private final Minecraft mc = Minecraft.getInstance();
    private final ServerList servers;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final LanServerDetection.LanServerList lanList = new LanServerDetection.LanServerList();
    private LanServerDetection.@Nullable LanServerDetector lanDetector;
    private boolean started;

    private final List<ServerEntry> saved = new ArrayList<>();
    private final List<ServerEntry> lan = new ArrayList<>();
    private final List<ServerEntry> recent = new ArrayList<>();
    private final List<ServerEntry> visible = new ArrayList<>();
    private @Nullable ServerEntry selected;
    private int tab = TAB_SAVED;
    private int sort;
    private String query = "";

    /** A still copy drawn as Jello Settings' thumbnail ({@link #preview()}): never pings, never becomes current. */
    private final boolean preview;
    private final int listX;
    private final int listW;
    private final int panelX;
    private final int panelW;
    private final int panelH;
    private final int directY;
    private final int listBottom;
    private final int cardNameWidth;
    private final int cardMotdWidth;
    private final int panelTextWidth;
    private final int panelHeadWidth;

    private final Dropdown sortDropdown;
    private final TextField search;
    private final TextField direct;
    private final Alert addDialog;
    private final Alert editDialog;
    private final Alert removeDialog;
    private @Nullable ServerEntry editing;

    private int mouseX;
    private int mouseY;
    private float scroll;
    private float scrollTarget;
    private boolean pressed;
    private @Nullable ServerEntry pressEntry;
    private int pressIndex = -1;
    private int pressY;
    private boolean dragging;
    private int dragGrab;
    private @Nullable ServerEntry lastClicked;
    private long lastClickAt;
    private String tabSavedLabel = JelloText.t("screens.multiplayer.tab.saved", "Saved");
    private String tabLanLabel = JelloText.t("screens.multiplayer.tab.lanName", "LAN");
    private final String tabRecentLabel = JelloText.t("screens.multiplayer.tab.recent", "Recent");
    private @Nullable String notice;
    private long noticeUntil;
    private long copiedUntil;
    private long historyAt;
    private float bgX;
    private float bgY;
    private boolean bgInit = true;

    // Detail panel hit areas, written while drawing (plain ints, read by the next click).
    private int actionsY = -1;
    private int editX1;
    private int editX2;
    private int copyX1;
    private int copyX2;
    private int removeX1;
    private int removeX2;
    private int joinX;
    private int joinY = -1;
    private int joinW;
    private int joinH;
    private int packX1;
    private int packX2;
    private int packY = -1;
    /** The Jello Portal, made once ViaFabricPlus answers; null without it. */
    private @Nullable VersionPicker portal;
    // The side panel's version line, rebuilt when the selection or the version changes (and each second, for a new pin).
    private @Nullable ServerEntry versionFor;
    private @Nullable TargetVersion versionAt;
    private long versionAtMillis;
    private String versionValue = "";
    private String versionNote = "";
    private @Nullable String viaBanLine;

    /** b5-proxy (board 04): the proxy menu, from the panel's Proxy field or the direct-connect chip. */
    private final ProxyPicker proxyPicker = new ProxyPicker();
    private boolean proxyFromChip;
    /** The panel's Proxy field; proxyY is -1 when not drawn. */
    private int proxyX;
    private int proxyY = -1;
    /** The panel menu's left edge and width: the panel's inner width, wider than the field beside its label. */
    private int proxyMenuX;
    private int proxyMenuW;
    private int proxyW;
    /** The direct-connect chip; chipY is -1 when not drawn. */
    private int chipX1;
    private int chipX2;
    private int chipY = -1;
    /** Room the direct-connect chip takes from the address field. */
    private static final int DIRECT_CHIP_ROOM = 200;
    private static final int PROXY_FIELD_H = 46;
    private static final int CHIP_H = 30;

    /** "Show allowed mods" under a server on file, in Jello Legit; -1 when not drawn. */
    private int rulesX1;
    private int rulesX2;
    private int rulesY = -1;

    // The selected server's player heads (rebuilt when it changes).
    private final List<NameAndId> heads = new ArrayList<>();
    private final boolean[] headFriend = new boolean[MAX_HEADS];
    private @Nullable String onlineHeader;
    private String onlineNames = "";
    private final Map<UUID, Texture> faces = new HashMap<>();
    private final Map<UUID, BufferedImage> faceImages = new ConcurrentHashMap<>();
    private final Set<UUID> faceRequested = new HashSet<>();
    private volatile boolean uploadsPending;

    private final float[] spark = new float[ServerEntry.SAMPLES * 2];
    private final float[] quad = new float[8];

    public JelloMultiplayerScreen() {
        this(false);
    }

    /**
     * The screen as Jello Settings shows it in its thumbnail: the saved servers with their icons and the status the
     * last opened Multiplayer screen found, if any. It sends no pings and starts no LAN detection; free it with
     * {@link #disposePreview()}.
     */
    public static JelloMultiplayerScreen preview() {
        return new JelloMultiplayerScreen(true);
    }

    private JelloMultiplayerScreen(boolean preview) {
        super("Jello Multiplayer");
        this.setListening(false);
        this.preview = preview;
        if (!preview) {
            JelloMultiplayerScreen previous = current;
            if (previous != null && previous != this) {
                previous.stop();
            }
            current = this;
            if (!tickInstalled) {
                tickInstalled = true;
                ClientTickEvents.END_CLIENT_TICK.register(JelloMultiplayerScreen::tickCurrent);
            }
        }

        int w = this.getWidthA();
        int h = this.getHeightA();
        this.listX = PAD;
        this.listW = Math.max(420, Math.round((w - PAD * 2 - GAP) * 0.622F));
        this.panelX = this.listX + this.listW + GAP;
        this.panelW = Math.max(300, w - PAD - this.panelX);
        this.panelH = h - 32 - PANEL_TOP;
        this.directY = h - 82;
        this.listBottom = this.directY - 18;
        this.cardNameWidth = this.listW - 107 - 230;
        this.cardMotdWidth = this.listW - 107 - 210;
        this.panelTextWidth = this.panelW - 70 - 30;
        // Beside the panel's icon; a narrow panel (854x480) lets the name run closer to its edge.
        this.panelHeadWidth = this.panelW - 162 - (this.panelW < 420 ? 16 : 35);

        this.servers = new ServerList(this.mc);
        this.servers.load();
        for (int i = 0; i < this.servers.size(); i++) {
            this.saved.add(new ServerEntry(this.servers.get(i), true));
        }
        this.loadRecent();
        this.sort = JelloUiPrefs.multiplayerSort();

        int listRight = this.listX + this.listW;
        // The search and the sort sit right of the title; when the list is too narrow for both (Minecraft's default
        // 854x480 window), the sort moves down to the tabs' line.
        int titleRight = this.listX + GuiUx.afterJello(Fonts.TITLE) + GuiUx.width(Fonts.SUBTITLE, JelloText.t("screens.common.multiplayer", "Multiplayer")) + 40;
        boolean narrow = listRight - titleRight < 190 + 40 + 170;
        int searchW = narrow ? Math.max(120, Math.min(190, listRight - titleRight)) : 190;
        this.addToList(this.search = new TextField(this, "search", listRight - searchW, 50, searchW, 32, TextField.field20741, "", JelloText.t("screens.common.search", "Search..."),
                Fonts.BODY));
        this.search.setFont(Fonts.BODY);
        this.search.addChangeListener(field -> {
            this.query = field.getText() == null ? "" : field.getText();
            this.rebuildVisible();
        });
        this.addToList(this.sortDropdown = narrow
                ? new Dropdown(this, "sort", listRight - 150, TABS_Y - 5, 150, 32, new ArrayList<>(Arrays.asList(JelloUiPrefs.sortNames())), this.sort)
                : new Dropdown(this, "sort", listRight - 190 - 40 - 170, 50, 170, 32, new ArrayList<>(Arrays.asList(JelloUiPrefs.sortNames())), this.sort));
        this.sortDropdown.onPress(element -> {
            this.sort = this.sortDropdown.getIndex();
            JelloUiPrefs.setMultiplayerSort(this.sort);
            this.rebuildVisible();
        });
        TextButton add;
        this.addToList(add = new TextButton(this, "add", w - PAD - 90, 46, 90, 40, ColorHelper.field27961, JelloText.t("screens.altmanager.addPlus", "Add +"),
                com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont28));
        add.onClick((screen, button) -> this.showAdd());
        String[] hints = directHints();
        String hint = hints[hints.length - 1];
        for (String candidate : hints) {
            if (GuiUx.width(Fonts.TAB, candidate) <= this.listW - 200 - DIRECT_CHIP_ROOM - 12) {
                hint = candidate;
                break;
            }
        }
        this.addToList(this.direct = new TextField(this, "direct", this.listX + 14, this.directY + 9, this.listW - 200 - DIRECT_CHIP_ROOM, 32,
                TextField.field20741, "", hint, Fonts.TAB));
        this.direct.setFont(Fonts.TAB);
        this.direct.setRoundedThingy(false);

        this.addToList(this.addDialog = new Alert(this, "add server", true, "Add Server",
                new AlertComponent(ComponentType.HEADER, JelloText.t("screens.multiplayer.add.title", "Add Server"), 50),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.multiplayer.add.sub", "Its name and address"), 25),
                new AlertComponent(ComponentType.SECOND_LINE, nameLabel(), 50),
                new AlertComponent(ComponentType.SECOND_LINE, addressLabel(), 50),
                new AlertComponent(ComponentType.BUTTON, JelloText.t("screens.common.add", "Add"), 50)));
        this.addDialog.onPress(element -> this.finishAdd());
        this.addToList(this.editDialog = new Alert(this, "edit server", true, "Edit Server",
                new AlertComponent(ComponentType.HEADER, JelloText.t("screens.multiplayer.edit.title", "Edit Server"), 50),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.multiplayer.edit.sub", "Change name or address"), 25),
                new AlertComponent(ComponentType.SECOND_LINE, nameLabel(), 50),
                new AlertComponent(ComponentType.SECOND_LINE, addressLabel(), 50),
                new AlertComponent(ComponentType.BUTTON, JelloText.t("screens.common.save", "Save"), 50)));
        this.editDialog.onPress(element -> this.finishEdit());
        this.addToList(this.removeDialog = new Alert(this, "remove server", true, "Remove",
                new AlertComponent(ComponentType.HEADER, JelloText.t("screens.multiplayer.remove.title", "Remove?"), 50),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.multiplayer.remove.line1", "Are you sure you want"), 15),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.multiplayer.remove.line2", "to remove this server?"), 40),
                new AlertComponent(ComponentType.BUTTON, JelloText.t("screens.common.remove", "Remove"), 50)));
        this.removeDialog.onPress(element -> this.finishRemove());
        // An Alert focuses every widget added before it (CustomGuiScreen.method13243) when it is built and again when it
        // has faded out; nothing starts focused, and unfocusWidgets undoes the fade-out's.
        this.addDialog.setFocused(false);
        this.editDialog.setFocused(false);
        this.unfocusWidgets();

        if (preview) {
            this.takeLastStatus();
            for (ServerEntry entry : this.saved) {
                if (entry.iconBytes != null) {
                    this.decodeIcon(entry);
                }
            }
        }
        this.refreshAll();
        this.rebuildVisible();
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    private static void tickCurrent(Minecraft mc) {
        JelloMultiplayerScreen screen = current;
        if (screen == null) {
            return;
        }
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null && host.getRoot() == screen) {
            screen.tick();
        } else if (screen.started) {
            screen.stop();
        }
    }

    private void start() {
        this.started = true;
        try {
            this.lanDetector = new LanServerDetection.LanServerDetector(this.lanList);
            this.lanDetector.start();
        } catch (Exception e) {
            LOGGER.warn("Unable to start LAN server detection: {}", e.getMessage());
        }
        for (ServerEntry entry : this.allEntries()) {
            this.ping(entry, false);
        }
    }

    /** Stops the pings and LAN detection and frees the textures (made again if the screen comes back). */
    private void stop() {
        if (!this.started) {
            return;
        }
        this.started = false;
        this.pinger.removeAll();
        if (this.lanDetector != null) {
            this.lanDetector.interrupt();
            this.lanDetector = null;
        }
        for (ServerEntry entry : this.allEntries()) {
            entry.inFlight = null;
            if (entry.status == ServerEntry.Status.PINGING) {
                entry.status = ServerEntry.Status.WAITING;
            }
            if (entry.icon != null) {
                Client.getInstance().addTexture(entry.icon);
                entry.icon = null;
            }
            entry.iconImage = null;
            entry.iconDecoding = false;
        }
        for (Texture face : this.faces.values()) {
            Client.getInstance().addTexture(face);
        }
        this.faces.clear();
        this.faceImages.clear();
        this.faceRequested.clear();
    }

    /** Preview: the status the last Multiplayer screen found for the same addresses (it keeps them after closing). */
    private void takeLastStatus() {
        JelloMultiplayerScreen last = current;
        if (last == null) {
            return;
        }
        for (ServerEntry entry : this.saved) {
            for (ServerEntry known : last.saved) {
                if (ServerHistory.key(known.data.ip).equals(ServerHistory.key(entry.data.ip))) {
                    entry.copyStatus(known);
                    break;
                }
            }
        }
    }

    /** Preview: frees the icon textures (the preview never starts, so {@link #stop()} has nothing to stop). */
    public void disposePreview() {
        for (ServerEntry entry : this.saved) {
            this.dropIcon(entry);
        }
    }

    private void tick() {
        if (!this.started) {
            this.start();
        }
        this.pinger.tick();
        List<LanServer> found = this.lanList.takeDirtyServers();
        if (found != null) {
            this.updateLan(found);
        }

        long now = Util.getMillis();
        for (ServerEntry entry : this.saved) {
            this.tickEntry(entry, now);
        }
        for (ServerEntry entry : this.lan) {
            this.tickEntry(entry, now);
        }
        for (ServerEntry entry : this.recent) {
            if (!entry.saved) {
                this.tickEntry(entry, now);
            }
        }

        ServerEntry sel = this.selected;
        if (sel != null && sel.inFlight == null && sel.status != ServerEntry.Status.WAITING && now - sel.lastPingAt >= LIVE_PING_MS) {
            this.ping(sel, true);
        }
        if (now >= this.historyAt) {
            this.historyAt = now + 10_000L;
            if (sel != null) {
                sel.refreshHistory();
            }
        }
    }

    private void tickEntry(ServerEntry entry, long now) {
        ServerData target = entry.inFlight;
        if (target != null && (failed(target) || now - entry.pingStartedAt > PING_TIMEOUT_MS)) {
            this.onPingFailed(entry, target, JelloText.t("screens.multiplayer.cantReach", "Can't reach server"));
        }
        byte[] bytes = entry.data.getIconBytes();
        if (bytes != entry.iconBytes && !Arrays.equals(bytes, entry.iconBytes)) {
            entry.iconBytes = bytes;
            this.dropIcon(entry);
        }
        if (entry.icon == null && entry.iconImage == null && !entry.iconDecoding && entry.iconBytes != null) {
            this.decodeIcon(entry);
        }
    }

    /** Vanilla's pinger marks a failed status ping by setting the "Can't connect to server" MOTD. */
    private static boolean failed(ServerData data) {
        return data.motd != null && data.motd.getContents() instanceof TranslatableContents contents
                && "multiplayer.status.cannot_connect".equals(contents.getKey());
    }

    private List<ServerEntry> allEntries() {
        List<ServerEntry> all = new ArrayList<>(this.saved);
        all.addAll(this.lan);
        for (ServerEntry entry : this.recent) {
            if (!entry.saved) {
                all.add(entry);
            }
        }
        return all;
    }

    // =====================================================================================================
    // Pings
    // =====================================================================================================

    /** Pings {@code entry}; {@code live} pings a scratch copy so the card keeps its last status meanwhile. */
    private void ping(ServerEntry entry, boolean live) {
        if (entry.inFlight != null) {
            return;
        }
        ServerData target = live ? new ServerData(entry.data.name, entry.data.ip, entry.data.type()) : entry.data;
        if (live) {
            target.setIconBytes(entry.data.getIconBytes());
        } else {
            entry.status = ServerEntry.Status.PINGING;
            this.refresh(entry);
        }
        entry.inFlight = target;
        entry.pingStartedAt = Util.getMillis();
        entry.lastPingAt = entry.pingStartedAt;
        boolean nativeTransport = this.mc.options.useNativeTransport();
        PINGS.submit(() -> {
            try {
                this.pinger.pingServer(target, () -> this.mc.execute(() -> this.onIcon(entry, target)),
                        () -> this.mc.execute(() -> this.onPong(entry, target)), EventLoopGroupHolder.remote(nativeTransport));
            } catch (UnknownHostException e) {
                this.mc.execute(() -> this.onPingFailed(entry, target, JelloText.t("screens.multiplayer.unknownHost", "Unknown host")));
            } catch (Exception e) {
                // a proxied ping that failed at its proxy says why (I3), e.g. "Proxy: wrong username or password"
                ProxyException proxy = ProxyException.in(e);
                String why = proxy != null ? proxy.pingLabel() : JelloText.t("screens.multiplayer.cantReach", "Can't reach server");
                this.mc.execute(() -> this.onPingFailed(entry, target, why));
            }
        });
    }

    private void onPong(ServerEntry entry, ServerData target) {
        if (entry.inFlight != target) {
            return;
        }
        boolean first = !entry.isOnline();
        entry.inFlight = null;
        entry.takeStatus(target);
        entry.addPing(target.ping);
        UxStore.setServerPing(entry.data.ip, new UxStore.ServerPing(target.ping, entry.online, entry.max,
                target.version == null ? "" : target.version.getString(), System.currentTimeMillis()));
        this.refresh(entry);
        if (entry == this.selected) {
            this.rebuildHeads();
        }
        if (first && this.sort != JelloUiPrefs.SORT_CUSTOM && !this.pressed) {
            this.rebuildVisible();
        }
    }

    private void onPingFailed(ServerEntry entry, ServerData target, String why) {
        if (entry.inFlight != target) {
            return;
        }
        entry.inFlight = null;
        entry.status = ServerEntry.Status.OFFLINE;
        entry.failure = why;
        UxStore.setServerPing(entry.data.ip, new UxStore.ServerPing(-1, 0, 0, "", System.currentTimeMillis()));
        entry.online = -1;
        entry.max = -1;
        entry.sample = List.of();
        this.refresh(entry);
        if (entry == this.selected) {
            this.rebuildHeads();
        }
    }

    private void onIcon(ServerEntry entry, ServerData target) {
        if (target != entry.data) {
            entry.data.setIconBytes(target.getIconBytes());
        }
        if (entry.saved) {
            this.servers.save();
        }
    }

    private void decodeIcon(ServerEntry entry) {
        byte[] bytes = entry.iconBytes;
        entry.iconDecoding = true;
        Util.nonCriticalIoPool().execute(() -> {
            try {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image != null) {
                    entry.iconImage = image;
                    this.uploadsPending = true;
                }
            } catch (IOException | RuntimeException ignored) {
                // A broken icon: the placeholder stays.
            }
        });
    }

    private void dropIcon(ServerEntry entry) {
        if (entry.icon != null) {
            Client.getInstance().addTexture(entry.icon);
            entry.icon = null;
        }
        entry.iconImage = null;
        entry.iconDecoding = false;
    }

    /** Makes textures of decoded icons and faces (render thread; only when one arrived). */
    private void uploadPending() {
        if (!this.uploadsPending) {
            return;
        }
        this.uploadsPending = false;
        for (ServerEntry entry : this.allEntries()) {
            BufferedImage image = entry.iconImage;
            if (image != null && entry.icon == null) {
                entry.iconImage = null;
                try {
                    entry.icon = BufferedImageUtil.getTexture("server-icon", image);
                } catch (IOException ignored) {
                    // Placeholder.
                }
            }
        }
        for (Map.Entry<UUID, BufferedImage> face : this.faceImages.entrySet()) {
            if (!this.faces.containsKey(face.getKey())) {
                try {
                    this.faces.put(face.getKey(), BufferedImageUtil.getTexture("server-face", face.getValue()));
                } catch (IOException ignored) {
                    // Default head.
                }
            }
        }
        this.faceImages.clear();
    }

    // =====================================================================================================
    // Lists
    // =====================================================================================================

    private void loadRecent() {
        this.recent.clear();
        for (ServerHistory.Record record : ServerHistory.recent()) {
            if (this.recent.size() >= MAX_RECENT) {
                break;
            }
            ServerEntry match = null;
            for (ServerEntry entry : this.saved) {
                if (entry.data.ip != null && ServerHistory.key(entry.data.ip).equals(record.key)) {
                    match = entry;
                    break;
                }
            }
            if (match == null) {
                String ip = record.ip != null ? record.ip : record.key;
                match = new ServerEntry(new ServerData(record.name != null ? record.name : ip, ip, ServerData.Type.OTHER), false);
            }
            this.recent.add(match);
        }
    }

    private void updateLan(List<LanServer> found) {
        List<ServerEntry> kept = new ArrayList<>();
        for (LanServer server : found) {
            ServerEntry entry = null;
            for (ServerEntry old : this.lan) {
                if (old.data.ip.equals(server.getAddress())) {
                    entry = old;
                    break;
                }
            }
            if (entry == null) {
                entry = new ServerEntry(new ServerData(server.getMotd(), server.getAddress(), ServerData.Type.LAN), false);
                this.refresh(entry);
                if (this.started) {
                    this.ping(entry, false);
                }
            }
            kept.add(entry);
        }
        this.lan.clear();
        this.lan.addAll(kept);
        this.tabLanLabel = JelloText.t("screens.multiplayer.tab.lan", "LAN {0}", this.lan.size());
        if (this.tab == TAB_LAN) {
            this.rebuildVisible();
        }
    }

    private void refresh(ServerEntry entry) {
        entry.refresh(this.listW - 130, this.cardNameWidth, this.cardMotdWidth, this.panelTextWidth, this.panelHeadWidth);
    }

    private void refreshAll() {
        for (ServerEntry entry : this.saved) {
            this.refresh(entry);
        }
        for (ServerEntry entry : this.recent) {
            if (!entry.saved) {
                this.refresh(entry);
            }
        }
        for (ServerEntry entry : this.lan) {
            this.refresh(entry);
        }
        this.tabSavedLabel = JelloText.t("screens.multiplayer.tab.savedCount", "Saved {0}", this.saved.size());
        this.tabLanLabel = JelloText.t("screens.multiplayer.tab.lan", "LAN {0}", this.lan.size());
    }

    /** Applies the tab, search and sort; keeps the selection if it is still shown, else selects the first card. */
    private void rebuildVisible() {
        this.visible.clear();
        List<ServerEntry> source = this.tab == TAB_SAVED ? this.saved : this.tab == TAB_LAN ? this.lan : this.recent;
        String q = this.query.trim().toLowerCase(Locale.ROOT);
        for (ServerEntry entry : source) {
            if (q.isEmpty() || entry.name.toLowerCase(Locale.ROOT).contains(q) || entry.address.toLowerCase(Locale.ROOT).contains(q)) {
                this.visible.add(entry);
            }
        }
        if (this.tab != TAB_RECENT) {
            Comparator<ServerEntry> order = switch (this.sort) {
                case 0 -> Comparator.comparingLong(JelloMultiplayerScreen::lastPlayed).reversed();
                case 1 -> Comparator.comparing(entry -> entry.name.toLowerCase(Locale.ROOT));
                case 2 -> Comparator.comparingLong(entry -> entry.isOnline() ? entry.ping : Long.MAX_VALUE);
                case 3 -> Comparator.comparingInt((ServerEntry entry) -> entry.isOnline() ? entry.online : -1).reversed();
                default -> null;
            };
            if (order != null) {
                this.visible.sort(order);
            }
        }
        if (this.selected == null || !this.visible.contains(this.selected)) {
            this.select(this.visible.isEmpty() ? null : this.visible.get(0));
        }
        this.clampScroll();
    }

    private static long lastPlayed(ServerEntry entry) {
        ServerHistory.Record record = ServerHistory.get(entry.data.ip);
        return record != null ? record.lastPlayed : 0L;
    }

    private void select(@Nullable ServerEntry entry) {
        if (this.selected == entry) {
            return;
        }
        this.selected = entry;
        if (entry != null) {
            entry.refreshHistory();
            entry.lastPingAt = Util.getMillis();
        }
        this.rebuildHeads();
    }

    /** The selected server's heads: the player sample, friends first; requests their faces. */
    private void rebuildHeads() {
        this.heads.clear();
        this.onlineHeader = null;
        this.onlineNames = "";
        ServerEntry entry = this.selected;
        if (entry == null || !entry.isOnline()) {
            return;
        }
        List<NameAndId> players = entry.sampleFriendsFirst();
        if (players.isEmpty()) {
            return;
        }
        int friends = 0;
        for (NameAndId player : players) {
            if (ServerEntry.isFriend(player.name())) {
                friends++;
            }
        }
        for (int i = 0; i < Math.min(MAX_HEADS, players.size()); i++) {
            NameAndId player = players.get(i);
            this.heads.add(player);
            this.headFriend[i] = ServerEntry.isFriend(player.name());
            this.requestFace(player.id());
        }
        this.onlineHeader = friends > 0 ? (friends == 1 ? JelloText.t("screens.multiplayer.online.one", "ONLINE NOW  ·  {0} FRIEND", friends) : JelloText.t("screens.multiplayer.online.many", "ONLINE NOW  ·  {0} FRIENDS", friends)) : JelloText.t("screens.multiplayer.online.now", "ONLINE NOW");
        int named = Math.min(2, players.size());
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < named; i++) {
            if (i > 0) {
                names.append(", ");
            }
            names.append(ServerEntry.plain(players.get(i).name()));
        }
        int total = Math.max(entry.online, players.size());
        int more = total - named;
        if (more > 0) {
            names.append(" and ").append(String.format(Locale.ROOT, "%,d", more)).append(" more");
        }
        int room = this.panelW - 70 - this.heads.size() * 40 - 12;
        this.onlineNames = ServerEntry.fit(Fonts.BODY, names.toString(), room);
    }

    /** A player's face from crafatar (as the Alt Manager's heads), off-thread; the default head until then. */
    private void requestFace(UUID id) {
        if (CaptureRunner.ENABLED || this.preview || id == null || !this.faceRequested.add(id)) {
            return;
        }
        String url = "https://crafatar.com/avatars/" + id.toString().replace("-", "") + "?size=32&overlay";
        Util.nonCriticalIoPool().execute(() -> {
            try {
                BufferedImage image = ImageIO.read(URI.create(url).toURL());
                if (image != null) {
                    this.faceImages.put(id, image);
                    this.uploadsPending = true;
                }
            } catch (IOException | RuntimeException ignored) {
                // Offline or unknown player: the default head stays.
            }
        });
    }

    // =====================================================================================================
    // Actions
    // =====================================================================================================

    private void join(@Nullable ServerEntry entry) {
        if (entry == null) {
            return;
        }
        this.connect(entry.data);
    }

    private void connect(ServerData data) {
        ConnectScreen.startConnecting(this.mc.gui.screen(), this.mc, ServerAddress.parseString(data.ip), data, false, null);
    }

    private void directConnect() {
        String address = this.direct.getText() == null ? "" : this.direct.getText().trim();
        if (address.isEmpty()) {
            return;
        }
        if (!ServerAddress.isValidAddress(address)) {
            this.notice(JelloText.t("screens.multiplayer.badAddress", "Not a valid address: {0}", UxRender.safe(address)));
            return;
        }
        this.connect(new ServerData(I18n.get("selectServer.defaultName"), address, ServerData.Type.OTHER));
    }

    private void showAdd() {
        if (this.dialogOpen()) {
            return;
        }
        this.addDialog.setFocused(true);
        this.addDialog.method13603(true);
        this.fill(this.addDialog, ServerEntry.plain(I18n.get("selectServer.defaultName")), "");
    }

    private void finishAdd() {
        Map<String, String> input = this.addDialog.getInputMap();
        String name = input != null ? input.getOrDefault(nameLabel(), "").trim() : "";
        String ip = input != null ? input.getOrDefault(addressLabel(), "").trim() : "";
        if (ip.isEmpty() || !ServerAddress.isValidAddress(ip)) {
            this.notice(ip.isEmpty() ? JelloText.t("screens.multiplayer.noAddress", "No address given; nothing added") : JelloText.t("screens.multiplayer.badAddress", "Not a valid address: {0}", UxRender.safe(ip)));
            return;
        }
        ServerData data = new ServerData(name.isEmpty() ? ip : name, ip, ServerData.Type.OTHER);
        this.servers.add(data, false);
        this.servers.save();
        ServerEntry entry = new ServerEntry(data, true);
        this.saved.add(entry);
        this.refresh(entry);
        this.tabSavedLabel = JelloText.t("screens.multiplayer.tab.savedCount", "Saved {0}", this.saved.size());
        this.tab = TAB_SAVED;
        this.ping(entry, false);
        this.rebuildVisible();
        this.select(entry);
        this.scrollTo(entry);
    }

    /** The screen built last, or null. For the development screenshot hook ({@code DevShot}). */
    public static @Nullable JelloMultiplayerScreen instance() {
        return current;
    }

    /** Opens the Edit dialog for the selected saved server; also used by {@code DevShot}. */
    public void editSelected() {
        if (this.selected != null) {
            this.showEdit(this.selected);
        }
    }

    private void showEdit(ServerEntry entry) {
        if (this.dialogOpen() || !entry.saved) {
            return;
        }
        this.editing = entry;
        this.editDialog.setFocused(true);
        this.editDialog.method13603(true);
        this.fill(this.editDialog, entry.data.name, entry.data.ip);
    }

    private void finishEdit() {
        ServerEntry entry = this.editing;
        this.editing = null;
        Map<String, String> input = this.editDialog.getInputMap();
        if (entry == null || input == null) {
            return;
        }
        String name = input.getOrDefault(nameLabel(), "").trim();
        String ip = input.getOrDefault(addressLabel(), "").trim();
        if (!ServerAddress.isValidAddress(ip)) {
            this.notice(JelloText.t("screens.multiplayer.badAddress", "Not a valid address: {0}", UxRender.safe(ip)));
            return;
        }
        boolean moved = !ip.equals(entry.data.ip);
        if (moved) {
            ProxyStore.get().moveServer(entry.data.ip, ip);
        }
        entry.data.name = name.isEmpty() ? ip : name;
        entry.data.ip = ip;
        this.servers.save();
        this.refresh(entry);
        if (moved) {
            entry.inFlight = null;
            entry.pingCount = 0;
            this.ping(entry, false);
        }
        this.rebuildVisible();
    }

    private void showRemove(ServerEntry entry) {
        if (this.dialogOpen() || !entry.saved) {
            return;
        }
        this.editing = entry;
        this.removeDialog.setFocused(true);
        this.removeDialog.method13603(true);
    }

    private void finishRemove() {
        ServerEntry entry = this.editing;
        this.editing = null;
        if (entry == null) {
            return;
        }
        this.servers.remove(entry.data);
        this.servers.save();
        this.saved.remove(entry);
        entry.saved = false;
        entry.inFlight = null;
        this.dropIcon(entry);
        this.recent.remove(entry);
        this.tabSavedLabel = JelloText.t("screens.multiplayer.tab.savedCount", "Saved {0}", this.saved.size());
        if (this.selected == entry) {
            this.selected = null;
        }
        this.rebuildVisible();
    }

    /** Saves a LAN or history-only server into servers.dat. */
    private void save(ServerEntry entry) {
        if (entry.saved) {
            return;
        }
        ServerData data = new ServerData(entry.data.name, entry.data.ip, ServerData.Type.OTHER);
        data.setIconBytes(entry.data.getIconBytes());
        this.servers.add(data, false);
        this.servers.save();
        ServerEntry stored = new ServerEntry(data, true);
        this.saved.add(stored);
        this.refresh(stored);
        this.tabSavedLabel = JelloText.t("screens.multiplayer.tab.savedCount", "Saved {0}", this.saved.size());
        this.ping(stored, false);
        this.notice(JelloText.t("screens.multiplayer.savedNotice", "Saved {0}", entry.name));
    }

    private void cyclePack(ServerEntry entry) {
        if (!entry.saved) {
            return;
        }
        entry.data.setResourcePackStatus(switch (entry.data.getResourcePackStatus()) {
            case ENABLED -> ServerData.ServerPackStatus.DISABLED;
            case DISABLED -> ServerData.ServerPackStatus.PROMPT;
            case PROMPT -> ServerData.ServerPackStatus.ENABLED;
        });
        this.servers.save();
        this.refresh(entry);
    }

    private void copy(ServerEntry entry) {
        this.mc.keyboardHandler.setClipboard(entry.data.ip);
        this.copiedUntil = Util.getMillis() + 1500L;
    }

    /** Moves a saved server in the list and servers.dat ("Custom order" drag). */
    private void move(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= this.saved.size() || to >= this.saved.size()) {
            return;
        }
        ServerEntry entry = this.saved.remove(from);
        this.saved.add(to, entry);
        for (int i = 0; i < this.saved.size(); i++) {
            this.servers.replace(i, this.saved.get(i).data);
        }
        this.servers.save();
        this.rebuildVisible();
    }

    private void refreshList() {
        for (ServerEntry entry : this.allEntries()) {
            entry.inFlight = null;
            this.ping(entry, false);
        }
    }

    private static String nameLabel() {
        return JelloText.t("screens.multiplayer.field.name", "Server Name");
    }

    private static String addressLabel() {
        return JelloText.t("screens.multiplayer.field.address", "Server Address");
    }

    private void fill(Alert dialog, String name, String address) {
        for (CustomGuiScreen child : dialog.screen.getChildren()) {
            if (child instanceof TextField field) {
                if (nameLabel().equals(field.getPlaceholder())) {
                    field.setText(name == null ? "" : name);
                } else if (addressLabel().equals(field.getPlaceholder())) {
                    field.setText(address == null ? "" : address);
                }
            }
        }
    }

    private void unfocusWidgets() {
        this.search.setFocused(false);
        this.direct.setFocused(false);
        this.sortDropdown.setFocused(false);
    }

    private boolean dialogOpen() {
        return this.addDialog.isHovered() || this.editDialog.isHovered() || this.removeDialog.isHovered();
    }

    private void notice(String text) {
        this.notice = text;
        this.noticeUntil = Util.getMillis() + 3500L;
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.pressed && this.pressEntry != null && !this.dragging && Math.abs(mouseY - this.pressY) > 6) {
            if (this.canDrag()) {
                this.dragging = true;
            } else if (this.tab == TAB_SAVED && this.notice == null) {
                this.notice(JelloText.t("screens.multiplayer.sortHint", "Sort by Custom order to drag servers"));
                this.pressEntry = null;
            }
        }
    }

    private boolean canDrag() {
        return this.tab == TAB_SAVED && this.sort == JelloUiPrefs.SORT_CUSTOM && this.query.isBlank();
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (this.proxyPicker.click(mouseX, mouseY)) {
            return true;
        }
        if (this.portal != null && mouseButton == 0 && !this.dialogOpen() && this.portal.click(mouseX, mouseY)) {
            return true;
        }
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        if (this.dialogOpen() || mouseButton != 0) {
            return false;
        }
        return this.press(mouseX, mouseY);
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        super.onClick2(mouseX, mouseY, mouseButton);
        if (mouseButton != 0 || !this.pressed) {
            return;
        }
        this.pressed = false;
        if (this.dragging && this.pressEntry != null) {
            this.move(this.pressIndex, this.dragTarget());
        }
        this.dragging = false;
        this.pressEntry = null;
    }

    private boolean press(int x, int y) {
        // The proxy pickers (board 04).
        if (this.proxyY >= 0 && this.selected != null && x >= this.proxyX && x <= this.proxyX + this.proxyW && y >= this.proxyY
                && y <= this.proxyY + PROXY_FIELD_H) {
            this.openServerProxies(this.selected);
            return true;
        }
        if (this.chipY >= 0 && x >= this.chipX1 && x <= this.chipX2 && y >= this.chipY && y <= this.chipY + CHIP_H) {
            this.openDirectProxies();
            return true;
        }
        // Tabs.
        if (y >= TABS_Y - 4 && y <= TABS_Y + 32) {
            int tx = this.listX;
            String[] labels = {this.tabSavedLabel, this.tabLanLabel, this.tabRecentLabel};
            for (int i = 0; i < labels.length; i++) {
                int width = GuiUx.width(Fonts.TAB, labels[i]);
                if (x >= tx - 4 && x <= tx + width + 4) {
                    if (this.tab != i) {
                        this.tab = i;
                        if (i == TAB_RECENT) {
                            this.loadRecentKeepingPings();
                        }
                        this.scrollTarget = 0;
                        this.rebuildVisible();
                    }
                    return true;
                }
                tx += width + 28;
            }
        }

        // Cards.
        if (x >= this.listX && x <= this.listX + this.listW && y >= CARDS_TOP - 6 && y <= this.listBottom) {
            int index = (int) ((y - CARDS_TOP + this.scroll) / CARD_STEP);
            int top = CARDS_TOP + index * CARD_STEP - Math.round(this.scroll);
            if (index >= 0 && index < this.visible.size() && y >= top && y <= top + CARD_H) {
                ServerEntry entry = this.visible.get(index);
                if (entry.status == ServerEntry.Status.OFFLINE && this.overRetry(x, y, top)) {
                    entry.inFlight = null;
                    this.ping(entry, false);
                    return true;
                }
                long now = Util.getMillis();
                if (this.lastClicked == entry && now - this.lastClickAt < 350L) {
                    this.lastClicked = null;
                    this.join(entry);
                    return true;
                }
                this.lastClicked = entry;
                this.lastClickAt = now;
                this.select(entry);
                this.pressed = true;
                this.pressEntry = entry;
                this.pressIndex = this.saved.indexOf(entry);
                this.pressY = y;
                this.dragGrab = y - top;
                this.direct.setFocused(false);
                this.search.setFocused(false);
                return true;
            }
            return false;
        }

        // Detail panel.
        ServerEntry entry = this.selected;
        if (entry != null && x >= this.panelX && x <= this.panelX + this.panelW) {
            if (this.joinY >= 0 && y >= this.joinY && y <= this.joinY + this.joinH && x >= this.joinX && x <= this.joinX + this.joinW) {
                this.join(entry);
                return true;
            }
            if (this.actionsY >= 0 && y >= this.actionsY - 4 && y <= this.actionsY + 24) {
                if (x >= this.editX1 && x <= this.editX2) {
                    if (entry.saved) {
                        this.showEdit(entry);
                    } else {
                        this.save(entry);
                    }
                    return true;
                }
                if (x >= this.copyX1 && x <= this.copyX2) {
                    this.copy(entry);
                    return true;
                }
                if (entry.saved && x >= this.removeX1 && x <= this.removeX2) {
                    this.showRemove(entry);
                    return true;
                }
            }
            if (this.packY >= 0 && y >= this.packY && y <= this.packY + 22 && x >= this.packX1 && x <= this.packX2) {
                this.cyclePack(entry);
                return true;
            }
            if (this.rulesY >= 0 && y >= this.rulesY && y <= this.rulesY + 22 && x >= this.rulesX1 && x <= this.rulesX2) {
                this.mc.gui.setScreen(new com.mentalfrostbyte.jello.network.ui.ServerRulesScreen(entry.data.ip, this.mc.gui.screen()));
                return true;
            }
        }
        return false;
    }

    /** History-only entries are rebuilt on opening Recent; pings already made are kept. */
    private void loadRecentKeepingPings() {
        List<ServerEntry> old = new ArrayList<>(this.recent);
        this.loadRecent();
        for (int i = 0; i < this.recent.size(); i++) {
            ServerEntry entry = this.recent.get(i);
            if (entry.saved) {
                continue;
            }
            for (ServerEntry previous : old) {
                if (!previous.saved && previous.data.ip.equals(entry.data.ip)) {
                    this.recent.set(i, previous);
                    entry = null;
                    break;
                }
            }
            if (entry != null) {
                this.refresh(entry);
                this.ping(entry, false);
            }
        }
        for (ServerEntry previous : old) {
            if (!previous.saved && !this.recent.contains(previous) && previous.icon != null) {
                this.dropIcon(previous);
            }
        }
    }

    private boolean overRetry(int x, int y, int top) {
        int right = this.listX + this.listW - 23;
        int width = GuiUx.width(Fonts.BODY, JelloText.t("screens.multiplayer.retry", "Retry"));
        return x >= right - width - 4 && x <= right + 4 && y >= top + 52 && y <= top + 82;
    }

    private int dragTarget() {
        int index = Math.round((this.mouseY - this.dragGrab - CARDS_TOP + this.scroll) / CARD_STEP);
        return Math.max(0, Math.min(this.saved.size() - 1, index));
    }

    @Override
    public void keyPressed(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.proxyPicker.isOpen()) {
            this.proxyPicker.close();
            return;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.portal != null && this.portal.isOpen()) {
            this.portal.close();
            return;
        }
        super.keyPressed(keyCode);
        if (this.dialogOpen()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.addDialog.method13603(false);
                this.editDialog.method13603(false);
                this.removeDialog.method13603(false);
                this.editing = null;
            }
            return;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> this.mc.gui.setScreen(new TitleScreen());
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (this.direct.isFocused()) {
                    this.directConnect();
                } else if (!this.search.isFocused()) {
                    this.join(this.selected);
                }
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                if (!this.direct.isFocused() && !this.search.isFocused() && !this.visible.isEmpty()) {
                    int index = this.selected == null ? -1 : this.visible.indexOf(this.selected);
                    index = Math.max(0, Math.min(this.visible.size() - 1, index + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1)));
                    this.select(this.visible.get(index));
                    this.scrollTo(this.visible.get(index));
                }
            }
            case 294 -> this.refreshList(); // F5, as vanilla's list
            default -> {
            }
        }
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        if (this.dialogOpen() || this.portal != null && this.portal.scroll(amount, this.mouseX, this.mouseY)) {
            return;
        }
        if (this.mouseX >= this.listX && this.mouseX <= this.listX + this.listW && this.mouseY >= CARDS_TOP - 20 && this.mouseY <= this.listBottom) {
            this.scrollTarget -= amount * 60.0F;
            this.clampScroll();
        }
    }

    private void clampScroll() {
        float max = Math.max(0, this.visible.size() * CARD_STEP - CARD_STEP + CARD_H - (this.listBottom - CARDS_TOP));
        this.scrollTarget = Math.max(0, Math.min(max, this.scrollTarget));
    }

    private void scrollTo(ServerEntry entry) {
        int index = this.visible.indexOf(entry);
        if (index < 0) {
            return;
        }
        int top = index * CARD_STEP;
        int view = this.listBottom - CARDS_TOP;
        if (top < this.scrollTarget) {
            this.scrollTarget = top;
        } else if (top + CARD_H > this.scrollTarget + view) {
            this.scrollTarget = top + CARD_H - view;
        }
        this.clampScroll();
    }

    // =====================================================================================================
    // Drawing (no allocation: every string is built in ServerEntry.refresh or on a list change)
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        this.uploadPending();
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        if (this.search.isFocused() && this.direct.isFocused()) {
            // Both at once only comes from an Alert's fade-out (see the constructor): a click focuses one field.
            this.unfocusWidgets();
        }
        this.drawBackground();
        this.drawTitle();
        this.drawPortal();
        this.drawTabs();
        this.drawCards();
        this.drawDirectBar();
        this.drawPanel();
        if (this.notice != null) {
            if (Util.getMillis() > this.noticeUntil) {
                this.notice = null;
            } else {
                GuiUx.text(Fonts.BODY, this.listX, this.directY - 2 - 22, this.notice, RenderUtil2.applyAlpha(UxRender.RED, 0.9F));
            }
        }
        if (this.portal != null) {
            this.portal.drawList(this.mouseX, this.mouseY);
        }
        if (this.dialogOpen()) {
            this.proxyPicker.close();
        }
        this.proxyPicker.draw(this.mouseX, this.mouseY, 1.0F);
        super.draw(partialTicks);
    }

    /** The panel's menu: under the field, or over it when there is no room below. */
    private void openServerProxies(ServerEntry entry) {
        String title = ProxyChoices.menuTitle(entry.name);
        List<ProxyPicker.Item> items = ProxyChoices.items(entry.data.ip, entry.data.isLan());
        float h = ProxyPicker.height(title, items);
        float below = this.proxyY + PROXY_FIELD_H + 6;
        float y = below + h <= this.getHeightA() - 10 ? below : Math.max(10, this.proxyY - 6 - h);
        this.proxyFromChip = false;
        this.proxyPicker.open(this.proxyMenuX, y, this.proxyMenuW, title, items);
    }

    /** The direct-connect chip's menu, over the bar; the pick is kept for the typed address. */
    private void openDirectProxies() {
        String address = this.direct.getText() == null ? "" : this.direct.getText().trim();
        if (address.isEmpty() || !ServerAddress.isValidAddress(address)) {
            this.notice(JelloText.t("proxy.ui.typeFirst", "Type an address first: the proxy choice is kept for it"));
            return;
        }
        String title = ProxyChoices.menuTitle(address);
        List<ProxyPicker.Item> items = ProxyChoices.items(address, false);
        float w = Math.min(420, this.listW);
        float x = Math.max(this.listX, this.chipX2 - w);
        float y = Math.max(10, this.chipY - 8 - ProxyPicker.height(title, items));
        this.proxyFromChip = true;
        this.proxyPicker.open(x, y, w, title, items);
    }

    private void drawBackground() {
        int w = this.getWidthA();
        int h = this.getHeightA();
        float targetY = (float) this.mouseY / (float) Math.max(1, h) * -114.0F;
        float targetX = -this.mouseX;
        if (this.bgInit) {
            this.bgInit = false;
            this.bgX = targetX;
            this.bgY = targetY;
        }
        this.bgX += (targetX - this.bgX) * 0.5F;
        this.bgY += (targetY - this.bgY) * 0.5F;
        GuiUx.image((int) this.bgX, (int) this.bgY, w * 2, h + 114, Resources.panoramaPNG);
        GuiUx.rect(0.0F, 0.0F, (float) w, (float) h, RenderUtil2.applyAlpha(WHITE, 0.95F));
    }

    private void drawTitle() {
        int color = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F);
        GuiUx.text(Fonts.TITLE, this.listX, 30, "Jello", color);
        GuiUx.text(Fonts.SUBTITLE, this.listX + GuiUx.afterJello(Fonts.TITLE), 45, JelloText.t("screens.common.multiplayer", "Multiplayer"), color);
    }

    /**
     * The Jello Portal in the header, left of "Add +" and clear of the search field: only while ViaFabricPlus is present (it
     * answers some time after the game starts, so the picker is made on the first frame it does).
     */
    private void drawPortal() {
        if (this.portal == null) {
            if (!ViaCompat.isPresent()) {
                return;
            }
            this.portal = new VersionPicker(this::notice);
        }
        if (this.dialogOpen()) {
            this.portal.close();
        }
        this.portal.layout(this.getWidthA() - PAD - 90 - 24, 50, this.listX + this.listW + 20);
        this.portal.sync();
        this.portal.draw(this.mouseX, this.mouseY);
    }

    private void drawTabs() {
        int x = this.listX;
        x = this.drawTab(x, this.tabSavedLabel, this.tab == TAB_SAVED);
        x = this.drawTab(x, this.tabLanLabel, this.tab == TAB_LAN);
        this.drawTab(x, this.tabRecentLabel, this.tab == TAB_RECENT);
    }

    private int drawTab(int x, String label, boolean active) {
        int width = GuiUx.width(Fonts.TAB, label);
        boolean hover = this.mouseX >= x - 4 && this.mouseX <= x + width + 4 && this.mouseY >= TABS_Y - 4 && this.mouseY <= TABS_Y + 32;
        GuiUx.text(Fonts.TAB, x, TABS_Y, label, active ? INK : hover ? RenderUtil2.applyAlpha(INK, 0.7F) : GREY);
        if (active) {
            UxRender.rect(x, TABS_Y + 28, width, 2, ACCENT);
        }
        return x + width + 28;
    }

    private void drawCards() {
        int count = this.visible.size();
        int top = CARDS_TOP;
        if (count == 0) {
            String empty = this.tab == TAB_SAVED ? (this.query.isBlank() ? JelloText.t("screens.multiplayer.empty.saved", "No saved servers yet. Add one, or type an address below.") : JelloText.t("screens.multiplayer.empty.search", "No server matches the search."))
                    : this.tab == TAB_LAN ? JelloText.t("screens.multiplayer.empty.lan", "No LAN worlds found on this network.")
                    : JelloText.t("screens.multiplayer.empty.recent", "Nothing played yet. Servers you join show up here.");
            GuiUx.text(Fonts.BODY, this.listX + 4, top + 20, empty, GREY);
            return;
        }
        int dragFrom = this.dragging ? this.visible.indexOf(this.pressEntry) : -1;
        int dragTo = this.dragging ? this.dragTarget() : -1;
        int hovered = -1;
        if (!this.dragging && !this.dialogOpen() && this.mouseX >= this.listX && this.mouseX <= this.listX + this.listW
                && this.mouseY >= CARDS_TOP && this.mouseY <= this.listBottom) {
            int index = (int) ((this.mouseY - CARDS_TOP + this.scroll) / CARD_STEP);
            int cardTop = CARDS_TOP + index * CARD_STEP - Math.round(this.scroll);
            if (index < count && this.mouseY <= cardTop + CARD_H) {
                hovered = index;
            }
        }
        // Scissor boxes are in window pixels and ignore the thumbnail's scale: the preview draws unclipped.
        if (!this.preview) {
            UxRender.clip(this.listX - 12, CARDS_TOP - 10, this.listW + 24, this.listBottom - CARDS_TOP + 10);
        }
        for (int i = 0; i < count; i++) {
            if (i == dragFrom) {
                continue;
            }
            int slot = i;
            if (dragFrom >= 0) {
                if (dragFrom < dragTo && i > dragFrom && i <= dragTo) {
                    slot = i - 1;
                } else if (dragFrom > dragTo && i >= dragTo && i < dragFrom) {
                    slot = i + 1;
                }
            }
            int y = CARDS_TOP + slot * CARD_STEP - Math.round(this.scroll);
            if (y + CARD_H < CARDS_TOP - 10 || y > this.listBottom) {
                continue;
            }
            this.drawCard(this.visible.get(i), this.listX, y, i == hovered, false);
        }
        if (dragFrom >= 0) {
            int y = this.mouseY - this.dragGrab;
            this.drawCard(this.visible.get(dragFrom), this.listX, y, true, true);
        }
        if (!this.preview) {
            UxRender.unclip();
        }
    }

    private void drawCard(ServerEntry e, int x, int y, boolean hover, boolean lifted) {
        int w = this.listW;
        boolean offline = e.status == ServerEntry.Status.OFFLINE;
        int bg = offline ? OFFLINE_CARD : WHITE;
        UxRender.shadow(x, y, w, CARD_H, RADIUS, lifted ? 26.0F : 16.0F, lifted ? 8.0F : 3.0F, lifted ? 0.16F : hover ? 0.08F : 0.05F);
        UxRender.round(x, y, w, CARD_H, RADIUS, bg);
        if (e == this.selected) {
            UxRender.roundStroke(x + 1, y + 1, w - 2, CARD_H - 2, RADIUS, 2.0F, ACCENT);
        }

        this.drawIcon(e, x + 17, y + 18, 70, RADIUS, bg, offline ? 0.45F : 1.0F, Fonts.STAT);

        float ink = offline ? 0.55F : 1.0F;
        GuiUx.text(Fonts.CARD_NAME, x + 107, y + 20, e.cardName, RenderUtil2.applyAlpha(INK, ink));
        int countLeft = x + w - 23 - (e.countText.isEmpty() ? 0 : GuiUx.width(Fonts.COUNT, e.countText) + GuiUx.width(Fonts.BODY, e.countUnit));
        int chipX = x + 107 + GuiUx.width(Fonts.CARD_NAME, e.cardName) + 16;
        if (e.chip != null) {
            int chipW = GuiUx.width(Fonts.SMALL, e.chip) + 16;
            // The profile chip shows only where it clears the player count (not on a narrow card).
            if (chipX + chipW <= countLeft - 16) {
                UxRender.round(chipX, y + 27, chipW, 21, 6, CHIP);
                GuiUx.text(Fonts.SMALL, chipX + 8, y + 29, e.chip, ACCENT);
                chipX += chipW + 8;
            }
        }
        // b5-proxy (board 04): "via Office HTTP" / "no proxy" when the server has its own choice, after the second line,
        // or after the name when that line is full.
        ProxyChoices.Tag tag = ProxyChoices.cardTag(e.data.ip);
        if (tag != null) {
            String line = offline ? e.cardDetail : e.cardMotd;
            int statusLeft = x + w - 23 - (offline ? GuiUx.width(Fonts.BODY, JelloText.t("screens.multiplayer.retry", "Retry")) : 0) - GuiUx.width(Fonts.BODY, e.statusText) - 26;
            float th = 22;
            float tw = ProxyUi.tagWidth(Fonts.SMALL, th, tag.text());
            int lineX = x + 107 + (line == null || line.isEmpty() ? 0 : GuiUx.width(Fonts.BODY, line) + 14);
            if (lineX + tw <= statusLeft) {
                ProxyUi.tag(Fonts.SMALL, lineX, y + 60 + (Fonts.BODY.getHeight() - th) / 2.0F, th, tag.text(), tag.proxy(), offline ? 0.8F : 1.0F);
            } else if (chipX + tw <= countLeft - 16) {
                ProxyUi.tag(Fonts.SMALL, chipX, y + 26.5F, th, tag.text(), tag.proxy(), offline ? 0.8F : 1.0F);
                chipX += Math.round(tw) + 8;
            }
        }
        this.drawRulesPill(e, chipX, y + 27, countLeft - 16, offline ? 0.55F : 1.0F);
        if (offline) {
            GuiUx.text(Fonts.BODY, x + 107, y + 60, e.cardDetail, RenderUtil2.applyAlpha(UxRender.RED, 0.85F));
        } else {
            GuiUx.text(Fonts.BODY, x + 107, y + 60, e.cardMotd, GREY);
        }

        int right = x + w - 23;
        if (!e.countText.isEmpty()) {
            int unitW = GuiUx.width(Fonts.BODY, e.countUnit);
            int countW = GuiUx.width(Fonts.COUNT, e.countText);
            GuiUx.text(Fonts.BODY, right - unitW, y + 24, e.countUnit, GREY);
            GuiUx.text(Fonts.COUNT, right - unitW - countW, y + 22, e.countText, RenderUtil2.applyAlpha(INK, ink));
        }
        int statusRight = right;
        if (offline) {
            int retryW = GuiUx.width(Fonts.BODY, JelloText.t("screens.multiplayer.retry", "Retry"));
            GuiUx.text(Fonts.BODY, right - retryW, y + 56, JelloText.t("screens.multiplayer.retry", "Retry"), hover ? ACCENT : GREY);
            statusRight -= retryW;
        }
        int statusW = GuiUx.width(Fonts.BODY, e.statusText);
        GuiUx.text(Fonts.BODY, statusRight - statusW, y + 56, e.statusText, GREY);
        UxRender.circle(statusRight - statusW - 10, y + 66, 4.5F, e.dotColor);
    }

    /**
     * Jello Legit: what the server's own rules mean for the modules you have on, as one pill after the name (only for a
     * server on file, and only where it clears the player count).
     */
    private void drawRulesPill(ServerEntry e, int x, int y, int limit, float alpha) {
        ServerLocks.Summary s = ServerLocks.summary(e.data.ip);
        if (s == null) {
            return;
        }
        String text;
        int color;
        UxIcons icon = null;
        if (ViaJoinWarning.bannedHere(e.data.ip) != null) {
            // ViaFabricPlus is loaded and its rules ban it: joining asks first.
            text = JelloText.t("screens.multiplayer.rules.bans", "Bans {0}", ViaCompat.modName());
            color = UxRender.RED;
            icon = UxIcons.LOCK;
        } else if (s.server().unchecked()) {
            text = JelloText.t("screens.multiplayer.rules.unchecked", "Rules not checked");
            color = GREY;
        } else if (!s.off().isEmpty()) {
            text = JelloText.t("screens.multiplayer.rules.off", "{0} of your mods off here", s.off().size());
            color = UxRender.RED;
            icon = UxIcons.LOCK;
        } else if (s.noList()) {
            text = JelloText.t("screens.multiplayer.rules.noList", "No mod list published");
            color = GREY;
        } else if (s.unclear() > 0) {
            text = JelloText.t("screens.multiplayer.rules.unclear", "{0} not covered by its rules", s.unclear());
            color = UxRender.ORANGE;
            icon = UxIcons.ALERT;
        } else {
            text = JelloText.t("screens.multiplayer.rules.allowed", "Your mods are allowed");
            color = UxRender.GREEN;
        }
        int pad = 8;
        int iconW = icon == null ? 0 : 16;
        int w = GuiUx.width(Fonts.SMALL, text) + 2 * pad + iconW;
        if (x + w > limit) {
            return;
        }
        UxRender.round(x, y, w, 21, 6, RenderUtil2.applyAlpha(color, 0.12F * alpha));
        if (icon != null) {
            icon.draw(x + pad + 6, y + 10.5F, 12, RenderUtil2.applyAlpha(color, alpha));
        }
        GuiUx.text(Fonts.SMALL, x + pad + iconW, y + 2, text, RenderUtil2.applyAlpha(color, alpha));
    }

    /** The server icon with rounded corners (masked with the background colour), or a placeholder initial. */
    private void drawIcon(ServerEntry e, int x, int y, int size, int radius, int bg, float alpha, TrueTypeFont initialFont) {
        if (e.icon != null) {
            GuiUx.pixels(x, y, size, size, e.icon, RenderUtil2.applyAlpha(WHITE, alpha));
            float k = radius * 0.4F + 1.0F;
            UxRender.roundStroke(x - k, y - k, size + 2 * k, size + 2 * k, radius + k, 2 * k, bg);
        } else {
            UxRender.round(x, y, size, size, radius, RenderUtil2.applyAlpha(0xFFE3E6EA, alpha));
            String initial = e.name.isEmpty() ? "?" : INITIALS[Math.min(INITIALS.length - 1, initialIndex(e.name))];
            int iw = GuiUx.width(initialFont, initial);
            GuiUx.text(initialFont, x + (size - iw) / 2.0F, y + size / 2.0F - initialFont.getHeight() / 2.0F, initial,
                    RenderUtil2.applyAlpha(GREY, alpha));
        }
    }

    /** "A" to "Z", "0" to "9" and "?": the placeholder initials, so drawing never builds a string. */
    private static final String[] INITIALS = buildInitials();

    private static String[] buildInitials() {
        String[] out = new String[37];
        for (int i = 0; i < 26; i++) {
            out[i] = String.valueOf((char) ('A' + i));
        }
        for (int i = 0; i < 10; i++) {
            out[26 + i] = String.valueOf((char) ('0' + i));
        }
        out[36] = "?";
        return out;
    }

    private static int initialIndex(String name) {
        char c = Character.toUpperCase(name.charAt(0));
        if (c >= 'A' && c <= 'Z') {
            return c - 'A';
        }
        if (c >= '0' && c <= '9') {
            return 26 + c - '0';
        }
        return 36;
    }

    private void drawDirectBar() {
        int x = this.listX;
        int y = this.directY;
        int w = this.listW;
        int h = 50;
        int color = this.direct.isFocused() ? RenderUtil2.applyAlpha(ACCENT, 0.6F) : FAINT;
        UxRender.round(x, y, w, h, RADIUS, RenderUtil2.applyAlpha(WHITE, 0.5F));
        for (int dx = x + 6; dx < x + w - 6; dx += 9) {
            int len = Math.min(5, x + w - 6 - dx);
            UxRender.rect(dx, y, len, 1, color);
            UxRender.rect(dx, y + h - 1, len, 1, color);
        }
        for (int dy = y + 6; dy < y + h - 6; dy += 9) {
            int len = Math.min(5, y + h - 6 - dy);
            UxRender.rect(x, dy, 1, len, color);
            UxRender.rect(x + w - 1, dy, 1, len, color);
        }
        String label = JelloText.t("screens.multiplayer.directConnect", "Direct connect");
        int lw = GuiUx.width(Fonts.BODY, label);
        int right = x + w - 18;
        // A return-key arrow after the label.
        UxRender.line(right - 2, y + 18, right - 2, y + 30, 1.4F, ACCENT, false);
        UxRender.line(right - 2, y + 30, right - 12, y + 30, 1.4F, ACCENT, false);
        UxRender.line(right - 12, y + 30, right - 8, y + 26, 1.4F, ACCENT, false);
        UxRender.line(right - 12, y + 30, right - 8, y + 34, 1.4F, ACCENT, false);
        GuiUx.text(Fonts.BODY, right - 20 - lw, y + 15, label, ACCENT);
        this.drawDirectChip(right - 20 - lw - 16, y + (h - CHIP_H) / 2);
    }

    /** "Account's proxy ⌄" left of "Direct connect": the proxy for the address typed (board 04). */
    private void drawDirectChip(int right, int y) {
        String address = this.direct.getText() == null ? "" : this.direct.getText().trim();
        ProxyChoices.Field chip = ProxyChoices.chip(address);
        float icon = CHIP_H * 0.5F;
        float chevron = 8;
        float textW = GuiUx.width(Fonts.SMALL, chip.label());
        int w = Math.round(12 + icon + 6 + textW + 8 + chevron + 12);
        int x = right - w;
        boolean usable = !address.isEmpty();
        boolean open = this.proxyPicker.isOpen() && this.proxyFromChip;
        boolean over = usable && this.mouseX >= x && this.mouseX <= right && this.mouseY >= y && this.mouseY <= y + CHIP_H && !this.dialogOpen();
        float alpha = usable ? 1.0F : 0.6F;
        UxRender.round(x, y, w, CHIP_H, ProxyUi.pill(CHIP_H), RenderUtil2.applyAlpha(over || open ? 0xFFE9EBEF : ProxyUi.FIELD, alpha));
        if (open) {
            UxRender.roundStroke(x, y, w, CHIP_H, ProxyUi.pill(CHIP_H), 1.5F, ACCENT);
        }
        ProxyUi.relay(x + 12 + icon / 2.0F, y + CHIP_H / 2.0F, icon, RenderUtil2.applyAlpha(chip.proxy() ? ACCENT : ProxyUi.GREY, alpha));
        GuiUx.text(Fonts.SMALL, x + 12 + icon + 6, y + (CHIP_H - Fonts.SMALL.getHeight()) / 2.0F, chip.label(), RenderUtil2.applyAlpha(INK, alpha));
        ProxyUi.chevronDown(x + w - 12 - chevron / 2.0F, y + CHIP_H / 2.0F, chevron, RenderUtil2.applyAlpha(GREY, alpha));
        this.chipX1 = x;
        this.chipX2 = right;
        this.chipY = y;
    }

    private void drawPanel() {
        int x = this.panelX;
        int y = PANEL_TOP;
        int w = this.panelW;
        GuiUx.floatingPanel(x, y, w, this.panelH, WHITE);
        ServerEntry e = this.selected;
        this.actionsY = -1;
        this.joinY = -1;
        this.packY = -1;
        this.rulesY = -1;
        this.proxyY = -1;
        if (e == null) {
            String text = JelloText.t("screens.multiplayer.select", "Select a server");
            GuiUx.text(Fonts.TAB, x + (w - GuiUx.width(Fonts.TAB, text)) / 2.0F, y + this.panelH / 2.0F - 12, text, GREY);
            return;
        }
        int inner = x + 35;
        int innerW = w - 70;
        int bottom = y + this.panelH;

        // Join pill and the action row, from the bottom.
        this.joinW = innerW;
        this.joinH = 62;
        this.joinX = inner;
        this.joinY = bottom - 35 - this.joinH;
        boolean overJoin = this.mouseX >= this.joinX && this.mouseX <= this.joinX + this.joinW && this.mouseY >= this.joinY
                && this.mouseY <= this.joinY + this.joinH && !this.dialogOpen();
        UxRender.shadow(this.joinX, this.joinY, this.joinW, this.joinH, 31, 18, 4, overJoin ? 0.22F : 0.14F);
        UxRender.round(this.joinX, this.joinY, this.joinW, this.joinH, 31, overJoin ? UxRender.mix(ACCENT, 0xFF000000, 0.08F) : ACCENT);
        String join = JelloText.t("screens.multiplayer.join", "Join server");
        GuiUx.text(Fonts.JOIN, this.joinX + (this.joinW - GuiUx.width(Fonts.JOIN, join)) / 2.0F, this.joinY + 16, join, WHITE);

        this.actionsY = this.joinY - 44;
        String first = e.saved ? JelloText.t("screens.common.edit", "Edit") : JelloText.t("screens.common.save", "Save");
        String copy = Util.getMillis() < this.copiedUntil ? JelloText.t("screens.multiplayer.copied", "Copied!") : JelloText.t("screens.multiplayer.copyAddress", "Copy address");
        int firstW = GuiUx.width(Fonts.BODY, first);
        int copyW = GuiUx.width(Fonts.BODY, copy);
        int removeW = e.saved ? GuiUx.width(Fonts.BODY, JelloText.t("screens.common.remove", "Remove")) : 0;
        int gapW = 42;
        int total = firstW + gapW + copyW + (e.saved ? gapW + removeW : 0);
        int ax = x + (w - total) / 2;
        this.editX1 = ax;
        this.editX2 = ax + firstW;
        this.copyX1 = this.editX2 + gapW;
        this.copyX2 = this.copyX1 + copyW;
        this.removeX1 = this.copyX2 + gapW;
        this.removeX2 = this.removeX1 + removeW;
        GuiUx.text(Fonts.BODY, this.editX1, this.actionsY, first, this.hoverColor(this.editX1, this.editX2, this.actionsY));
        GuiUx.text(Fonts.BODY, this.copyX1, this.actionsY, copy, this.hoverColor(this.copyX1, this.copyX2, this.actionsY));
        if (e.saved) {
            GuiUx.text(Fonts.BODY, this.removeX1, this.actionsY, JelloText.t("screens.common.remove", "Remove"), this.hoverColor(this.removeX1, this.removeX2, this.actionsY));
        }
        int contentBottom = this.actionsY - 20;

        if (!this.preview) {
            UxRender.clip(x, y, w, contentBottom - y);
        }
        boolean offline = e.status == ServerEntry.Status.OFFLINE;
        this.drawIcon(e, inner, y + 32, 105, 12, WHITE, offline ? 0.45F : 1.0F, Fonts.PANEL_NAME);
        GuiUx.text(Fonts.PANEL_NAME, inner + 127, y + 48, e.panelName, INK);
        GuiUx.text(Fonts.PANEL_SUB, inner + 127, y + 96, e.subtitle, GREY);

        int cy = y + 160;
        if (offline) {
            GuiUx.text(Fonts.BODY, inner, cy, e.panelDetail, RenderUtil2.applyAlpha(UxRender.RED, 0.85F));
            cy += 40;
        } else if (!e.motd1.isEmpty()) {
            int boxH = e.motd2.isEmpty() ? 51 : 77;
            UxRender.round(inner, cy, innerW, boxH, RADIUS, BOX);
            GuiUx.text(Fonts.BODY, inner + 15, cy + 15, e.motd1, RenderUtil2.applyAlpha(INK, 0.8F));
            if (!e.motd2.isEmpty()) {
                GuiUx.text(Fonts.BODY, inner + 15, cy + 41, e.motd2, RenderUtil2.applyAlpha(INK, 0.8F));
            }
            cy += boxH + 26;
        } else {
            cy += 4;
        }

        if (e.isOnline() || e.hasTime) {
            int col = innerW / 3;
            int sx = inner;
            if (e.isOnline()) {
                this.drawStat(sx, cy, JelloText.t("screens.multiplayer.stat.players", "Players"), e.playersValue, e.playersUnit, col - 12);
                sx += col;
                this.drawStat(sx, cy, JelloText.t("screens.multiplayer.stat.ping", "Ping"), e.pingValue, JelloText.t("screens.multiplayer.unit.ms", " ms"), col - 12);
                sx += col;
            }
            if (e.hasTime) {
                this.drawStat(sx, cy, JelloText.t("screens.multiplayer.stat.time", "Your time"), e.timeValue, e.timeUnit, inner + innerW - sx);
            }
            cy += 70;
        }

        // The proxy for this address (board 04): the account's by default, or this server's own choice. Above the ping
        // graph and on one row with its label (I4), so a 1280x720 window shows it under a two-line MOTD too.
        String proxyLabel = JelloText.t("proxy.ui.proxy", "Proxy");
        int proxyLabelW = GuiUx.width(Fonts.BODY, proxyLabel) + 18;
        GuiUx.text(Fonts.BODY, inner, cy + (PROXY_FIELD_H - 22) / 2.0F, proxyLabel, INK);
        ProxyChoices.Field proxy = ProxyChoices.field(e.data.ip, e.data.isLan());
        this.proxyX = inner + proxyLabelW;
        // clickable only when the panel shows all of it (a short window clips the bottom of the panel)
        this.proxyY = cy + PROXY_FIELD_H <= contentBottom ? cy : -1;
        this.proxyW = innerW - proxyLabelW;
        this.proxyMenuX = inner;
        this.proxyMenuW = innerW;
        ProxyPicker.field(this.proxyX, cy, this.proxyW, PROXY_FIELD_H, proxy.label(), proxy.hint(),
                this.proxyPicker.isOpen() && !this.proxyFromChip, proxy.proxy(), 1.0F);
        cy += PROXY_FIELD_H + 26;

        if (e.isOnline() || e.pingCount > 0) {
            GuiUx.text(Fonts.SMALL, inner, cy, JelloText.t("screens.multiplayer.pingGraph", "Ping, last 2 minutes"), GREY);
            this.drawSparkline(e, inner, cy + 20, innerW, 34);
            cy += 20 + 34 + 26;
        }

        if (this.onlineHeader != null && !this.heads.isEmpty()) {
            GuiUx.text(Fonts.SMALL, inner, cy, this.onlineHeader, GREY);
            int hy = cy + 22;
            for (int i = 0; i < this.heads.size(); i++) {
                this.drawHead(this.heads.get(i), inner + 17 + i * 40, hy + 17, 15, this.headFriend[i]);
            }
            GuiUx.text(Fonts.BODY, inner + this.heads.size() * 40 + 12, hy + 7, this.onlineNames, GREY);
            cy += 22 + 34 + 26;
        }

        GuiUx.text(Fonts.SMALL, inner, cy, JelloText.t("screens.multiplayer.onJoin", "ON JOIN"), GREY);
        cy += 24;
        int lx = inner;
        if (e.profileName != null) {
            lx = this.text(lx, cy, JelloText.t("screens.multiplayer.switchProfile", "Switch to profile "), INK);
            lx = this.text(lx, cy, e.profileName, ACCENT);
            lx = this.text(lx, cy, JelloText.t("screens.multiplayer.resourcePackAfter", "  ·  resource pack: "), INK);
        } else {
            lx = this.text(lx, cy, JelloText.t("screens.multiplayer.resourcePack", "Resource pack: "), INK);
        }
        this.packX1 = lx;
        this.packX2 = lx + GuiUx.width(Fonts.BODY, e.packLabel);
        this.packY = e.saved ? cy - 2 : -1;
        boolean overPack = e.saved && this.mouseX >= this.packX1 && this.mouseX <= this.packX2 && this.mouseY >= cy - 2 && this.mouseY <= cy + 20;
        this.text(lx, cy, e.packLabel, overPack ? ACCENT : INK);
        cy += 28;
        this.updateVersionLine(e, innerW);
        if (this.portal != null) {
            // The Jello Portal's version, or the one pinned to this server in ViaFabricPlus' server settings.
            lx = this.text(inner, cy, JelloText.t("screens.multiplayer.version", "Version: "), INK);
            lx = this.text(lx, cy, this.versionValue, ACCENT);
            this.text(lx, cy, this.versionNote, GREY);
            cy += 28;
        }
        ServerLocks.Summary rules = ServerLocks.summary(e.data.ip);
        if (rules != null && !rules.server().unchecked() && !rules.off().isEmpty()) {
            // Jello Legit: the modules its rules ban, off while there and back on as you leave.
            String names = String.join(", ", rules.off());
            String line = JelloText.t("screens.multiplayer.turnsOff", "Turns off {0} ({1}'s rules)", names, rules.server().name());
            int room = innerW;
            while (GuiUx.width(Fonts.BODY, line) > room && names.contains(", ")) {
                names = names.substring(0, names.lastIndexOf(", "));
                line = JelloText.t("screens.multiplayer.turnsOffMore", "Turns off {0} and more ({1}'s rules)", names, rules.server().name());
            }
            this.text(inner, cy, line, RenderUtil2.applyAlpha(UxRender.RED, 0.9F));
            cy += 28;
        }
        if (this.viaBanLine != null) {
            this.text(inner, cy, this.viaBanLine, RenderUtil2.applyAlpha(UxRender.RED, 0.9F));
            cy += 28;
        }
        if (rules != null) {
            // The whole list for this server, on the Server rules page.
            String label = JelloText.t("screens.multiplayer.showAllowed", "Show allowed mods");
            this.rulesX1 = inner;
            this.rulesX2 = inner + GuiUx.width(Fonts.BODY, label) + 20;
            this.rulesY = cy - 2;
            boolean over = this.mouseX >= this.rulesX1 && this.mouseX <= this.rulesX2 && this.mouseY >= cy - 2 && this.mouseY <= cy + 20;
            int color = over ? RenderUtil2.applyAlpha(ACCENT, 0.75F) : ACCENT;
            int end = this.text(inner, cy, label, color);
            UxIcons.CHEVRON_RIGHT.draw(end + 10, cy + 11, 14, color);
            cy += 28;
        }
        if (e.lastPlayedText != null) {
            lx = this.text(inner, cy, JelloText.t("screens.multiplayer.lastPlayed", "Last played "), INK);
            lx = this.text(lx, cy, e.lastPlayedText, INK);
            if (e.positionText != null) {
                lx = this.text(lx, cy, JelloText.t("screens.multiplayer.at", " at "), INK);
                this.text(lx, cy, e.positionText, ACCENT);
            }
        }
        if (!this.preview) {
            UxRender.unclip();
        }
    }

    /** Rebuilds the panel's version line and ViaFabricPlus ban line when the selection or the version changed. */
    private void updateVersionLine(ServerEntry e, int room) {
        TargetVersion current = this.portal == null ? null : this.portal.current();
        long now = Util.getMillis();
        if (e == this.versionFor && java.util.Objects.equals(current, this.versionAt) && now - this.versionAtMillis < 1000L) {
            return;
        }
        this.versionFor = e;
        this.versionAt = current;
        this.versionAtMillis = now;
        ServerRules.Server ban = ViaJoinWarning.bannedHere(e.data.ip);
        this.viaBanLine = ban == null ? null : GuiUx.fit(Fonts.BODY, JelloText.t("screens.multiplayer.viaBan", "{0}'s rules ban {1}, which is on", ban.name(), ViaCompat.modName()), room);
        if (current == null) {
            return;
        }
        TargetVersion pin = ViaCompat.serverVersion(e.data);
        this.versionValue = VersionPicker.joinsWith(current, pin);
        int left = room - GuiUx.width(Fonts.BODY, JelloText.t("screens.multiplayer.version", "Version: ")) - GuiUx.width(Fonts.BODY, this.versionValue);
        this.versionNote = pin == null ? "" : GuiUx.fit(Fonts.BODY, JelloText.t("screens.multiplayer.versionSet", " (set for this server in {0})", ViaCompat.modName()), Math.max(0, left));
    }

    private int text(int x, int y, String text, int color) {
        GuiUx.text(Fonts.BODY, x, y, text, color);
        return x + GuiUx.width(Fonts.BODY, text);
    }

    private int hoverColor(int x1, int x2, int y) {
        boolean over = !this.dialogOpen() && this.mouseX >= x1 && this.mouseX <= x2 && this.mouseY >= y - 4 && this.mouseY <= y + 24;
        return over ? ACCENT : GREY;
    }

    /** A stat column; its unit (" / 200,000", " ms") is left out when the column is too narrow for it. */
    private void drawStat(int x, int y, String label, String value, String unit, int room) {
        GuiUx.text(Fonts.SMALL, x, y, label, GREY);
        GuiUx.text(Fonts.STAT, x, y + 16, value, INK);
        int valueW = GuiUx.width(Fonts.STAT, value);
        if (valueW + 2 + GuiUx.width(Fonts.BODY, unit) <= room) {
            GuiUx.text(Fonts.BODY, x + valueW + 2, y + 26, unit, GREY);
        }
    }

    private void drawSparkline(ServerEntry e, int x, int y, int w, int h) {
        int n = e.pingCount;
        // The two-minute window as a dashed baseline; samples fill it from the right as they arrive.
        for (int dx = 0; dx < w; dx += 10) {
            UxRender.rect(x + dx, y + h - 1, Math.min(5, w - dx), 1, FAINT);
        }
        if (n < 2) {
            return;
        }
        float min = Float.MAX_VALUE;
        float max = 0;
        for (int i = 0; i < n; i++) {
            float v = e.pingAt(i);
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        float range = Math.max(20.0F, max - min);
        float base = Math.max(0.0F, min - range * 0.25F);
        float span = range * 1.5F;
        float step = (float) w / (ServerEntry.SAMPLES - 1);
        float start = x + w - (n - 1) * step;
        for (int i = 0; i < n; i++) {
            this.spark[i * 2] = start + i * step;
            this.spark[i * 2 + 1] = y + h - (e.pingAt(i) - base) / span * h;
        }
        for (int i = 0; i + 1 < n; i++) {
            this.quad[0] = this.spark[i * 2];
            this.quad[1] = this.spark[i * 2 + 1];
            this.quad[2] = this.spark[i * 2 + 2];
            this.quad[3] = this.spark[i * 2 + 3];
            this.quad[4] = this.spark[i * 2 + 2];
            this.quad[5] = y + h;
            this.quad[6] = this.spark[i * 2];
            this.quad[7] = y + h;
            UxRender.convex(this.quad, SPARK_FILL);
        }
        UxRender.polyline(this.spark, n * 2, 2.0F, ACCENT);
    }

    /** A round player face (the square face masked to a circle), ringed green for friends. */
    private void drawHead(NameAndId player, int cx, int cy, int r, boolean friend) {
        Texture face = this.faces.get(player.id());
        float size = r * 2;
        GuiUx.pixels(cx - r, cy - r, size, size, face != null ? face : Resources.head, -1);
        float outer = r * 0.75F;
        UxRender.arc(cx, cy, r + outer / 2.0F, outer, 0, 360, WHITE);
        if (friend) {
            UxRender.arc(cx, cy, r + 1.5F, 2.5F, 0, 360, UxRender.GREEN);
        }
    }

    @Override
    public int getFPS() {
        return 60;
    }
}

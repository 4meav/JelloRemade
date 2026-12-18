package com.mentalfrostbyte.jello.gui.impl.jello.multiplayer;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * One server of the Jello Multiplayer screen: the vanilla {@link ServerData}, its ping state, and every string the
 * screen draws for it, built in {@link #refresh} (on a ping result, an edit, or a layout change), never per frame.
 */
final class ServerEntry {
    enum Status { WAITING, PINGING, ONLINE, INCOMPATIBLE, OFFLINE }

    /** Two minutes of live pings at one per {@link JelloMultiplayerScreen#LIVE_PING_MS}. */
    static final int SAMPLES = 24;

    final ServerData data;
    /** In servers.dat (Saved tab); false for LAN worlds and history-only (Recent) servers. */
    boolean saved;
    Status status = Status.WAITING;
    /** The ServerData the ping in flight writes to (the entry's own, or a scratch copy for live pings); null when idle. */
    @Nullable ServerData inFlight;
    long pingStartedAt;
    long lastPingAt;
    String failure = JelloText.t("screens.multiplayer.cantReach", "Can't reach server");

    // Status, from the last successful ping.
    int online = -1;
    int max = -1;
    long ping = -1L;
    List<NameAndId> sample = List.of();
    final float[] pings = new float[SAMPLES];
    int pingCount;
    int pingHead;

    // Icon: bytes from servers.dat or the ping, decoded off-thread, made a texture on the client thread.
    byte @Nullable [] iconBytes;
    volatile @Nullable BufferedImage iconImage;
    @Nullable Texture icon;
    boolean iconDecoding;

    // Drawn strings (all built in refresh).
    String name = "";
    String cardName = "";
    String cardMotd = "";
    String motd1 = "";
    String motd2 = "";
    String address = "";
    String subtitle = "";
    String countText = "";
    String countUnit = "";
    String statusText = "";
    int dotColor;
    @Nullable String chip;
    @Nullable String profileName;
    String playersValue = "";
    String playersUnit = "";
    String pingValue = "";
    String timeValue = "";
    String timeUnit = "";
    boolean hasTime;
    String packLabel = "";
    @Nullable String lastPlayedText;
    @Nullable String positionText;
    @Nullable String offlineDetail;
    // The same strings cut to the room they have on the card and in the panel (refresh), so nothing runs into its neighbour.
    String cardDetail = "";
    String panelName = "";
    String panelDetail = "";
    private int cardDetailRoom = Integer.MAX_VALUE;
    private int panelDetailRoom = Integer.MAX_VALUE;

    ServerEntry(ServerData data, boolean saved) {
        this.data = data;
        this.saved = saved;
        this.iconBytes = data.getIconBytes();
    }

    boolean isOnline() {
        return this.status == Status.ONLINE || this.status == Status.INCOMPATIBLE;
    }

    /** Adds a live ping to the sparkline history. */
    void addPing(long millis) {
        this.pings[this.pingHead] = (float) millis;
        this.pingHead = (this.pingHead + 1) % SAMPLES;
        this.pingCount = Math.min(SAMPLES, this.pingCount + 1);
    }

    /** The i-th oldest sample of the history (0 to pingCount - 1). */
    float pingAt(int i) {
        int start = (this.pingHead - this.pingCount + SAMPLES) % SAMPLES;
        return this.pings[(start + i) % SAMPLES];
    }

    /** Takes another entry's last status, ping history included (Jello Settings' thumbnail; no ping of its own). */
    void copyStatus(ServerEntry from) {
        if (from.isOnline()) {
            this.takeStatus(from.data);
            this.status = from.status;
        } else if (from.status == Status.OFFLINE) {
            this.status = Status.OFFLINE;
            this.failure = from.failure;
        }
        System.arraycopy(from.pings, 0, this.pings, 0, SAMPLES);
        this.pingCount = from.pingCount;
        this.pingHead = from.pingHead;
    }

    /** Copies a finished ping's result (a scratch copy for live pings) into this entry. */
    void takeStatus(ServerData from) {
        if (from != this.data) {
            this.data.motd = from.motd;
            this.data.status = from.status;
            this.data.players = from.players;
            this.data.playerList = from.playerList;
            this.data.version = from.version;
            this.data.protocol = from.protocol;
            this.data.ping = from.ping;
        }
        ServerStatus.Players players = from.players;
        this.online = players != null ? players.online() : -1;
        this.max = players != null ? players.max() : -1;
        this.sample = players != null ? players.sample() : List.of();
        this.ping = from.ping;
        this.status = from.protocol == SharedConstants.getCurrentVersion().protocolVersion() ? Status.ONLINE : Status.INCOMPATIBLE;
    }

    /**
     * Rebuilds every drawn string. {@code cardTextWidth} is the card's text room (name and count, MOTD and status share
     * it); {@code cardNameWidth} and {@code cardMotdWidth} cap the name and the MOTD line; {@code panelTextWidth} is the
     * detail panel's MOTD box and {@code panelHeadWidth} the room beside the panel's icon.
     */
    void refresh(int cardTextWidth, int cardNameWidth, int cardMotdWidth, int panelTextWidth, int panelHeadWidth) {
        this.name = UxRender.safe(this.data.name == null || this.data.name.isBlank() ? this.data.ip : this.data.name);
        this.address = UxRender.safe(this.data.ip);

        String motd = this.isOnline() ? plain(this.data.motd != null ? this.data.motd.getString() : "") : "";
        String[] lines = motd.split("\n", -1);
        String first = lines.length > 0 ? lines[0].trim() : "";
        String second = lines.length > 1 ? lines[1].trim() : "";
        String[] wrapped = wrap(Fonts.BODY, second.isEmpty() ? first : first + " " + second, panelTextWidth);
        this.motd1 = wrapped[0];
        this.motd2 = wrapped[1];

        String versionName = this.isOnline() && this.data.version != null ? plain(this.data.version.getString()) : "";
        this.panelName = fit(Fonts.PANEL_NAME, this.name, panelHeadWidth);
        this.subtitle = fit(Fonts.PANEL_SUB, versionName.isEmpty() ? this.address : this.address + "  ·  " + versionName, panelHeadWidth);

        switch (this.status) {
            case ONLINE, INCOMPATIBLE -> {
                this.countText = this.online >= 0 ? String.format(Locale.ROOT, "%,d / %,d", this.online, this.max) : "?";
                this.countUnit = JelloText.t("screens.multiplayer.unit.players", " players");
                this.statusText = JelloText.t("screens.multiplayer.status.online", "{0} ms  ·  {1}", this.ping, (versionName.isEmpty() ? "?" : versionName));
                this.dotColor = this.status == Status.INCOMPATIBLE ? UxRender.ORANGE
                        : this.ping < 100 ? UxRender.GREEN : this.ping < 200 ? UxRender.ORANGE : UxRender.RED;
            }
            case OFFLINE -> {
                this.countText = "-";
                this.countUnit = "";
                this.statusText = JelloText.t("screens.multiplayer.status.offline", "offline  ·  ");
                this.dotColor = UxRender.RED;
            }
            default -> {
                this.countText = "";
                this.countUnit = "";
                this.statusText = JelloText.t("screens.multiplayer.status.pinging", "pinging...");
                this.dotColor = 0xFFBBBBBB;
            }
        }
        this.playersValue = this.online >= 0 ? String.format(Locale.ROOT, "%,d", this.online) : "-";
        this.playersUnit = this.max >= 0 ? String.format(Locale.ROOT, " / %,d", this.max) : "";
        this.pingValue = this.isOnline() ? Long.toString(this.ping) : "-";

        // The name ends before the player count, the MOTD (or the offline reason) before the status line and its dot.
        int countW = this.countText.isEmpty() ? 0 : GuiUx.width(Fonts.COUNT, this.countText) + GuiUx.width(Fonts.BODY, this.countUnit);
        int statusW = GuiUx.width(Fonts.BODY, this.statusText) + 15 + (this.status == Status.OFFLINE ? GuiUx.width(Fonts.BODY, JelloText.t("screens.multiplayer.retry", "Retry")) : 0);
        this.cardName = fit(Fonts.CARD_NAME, this.name, Math.max(1, Math.min(cardNameWidth, cardTextWidth - countW - 20)));
        this.cardMotd = fit(Fonts.BODY, second.isEmpty() ? first : first + "  " + second, Math.max(1, Math.min(cardMotdWidth, cardTextWidth - statusW - 20)));
        this.cardDetailRoom = Math.max(1, cardTextWidth - statusW - 20);
        this.panelDetailRoom = Math.max(1, panelTextWidth + 30);

        this.refreshProfile();
        this.refreshHistory();
        this.packLabel = switch (this.data.getResourcePackStatus()) {
            case ENABLED -> JelloText.t("screens.multiplayer.pack.accept", "always accept");
            case DISABLED -> JelloText.t("screens.multiplayer.pack.decline", "always decline");
            case PROMPT -> JelloText.t("screens.multiplayer.pack.ask", "ask");
        };
    }

    private void refreshProfile() {
        this.profileName = null;
        this.chip = null;
        ProfileManager profiles = ProfileManager.current();
        if (profiles == null || this.data.ip == null) {
            return;
        }
        try {
            Profile profile = profiles.findForServer(this.data.ip);
            if (profile != null && profile.profileName != null) {
                this.profileName = UxRender.safe(profile.profileName);
                this.chip = JelloText.t("screens.multiplayer.profileChip", "Profile  ·  {0}", this.profileName);
            }
        } catch (RuntimeException ignored) {
            // Profiles not loaded yet: no chip.
        }
    }

    /** Time played, last played and logout position from {@link ServerHistory}; null fields stay hidden. */
    void refreshHistory() {
        long played = ServerHistory.playMillis(this.data.ip);
        this.hasTime = played >= 60_000L;
        if (this.hasTime) {
            long minutes = played / 60_000L;
            if (minutes < 60) {
                this.timeValue = Long.toString(minutes);
                this.timeUnit = JelloText.t("screens.multiplayer.unit.min", " min");
            } else {
                this.timeValue = Long.toString(minutes / 60);
                this.timeUnit = JelloText.t("screens.multiplayer.unit.hour", " h");
            }
        }
        ServerHistory.Record record = ServerHistory.get(this.data.ip);
        this.lastPlayedText = record != null && record.lastPlayed > 0L ? ago(record.lastPlayed) : null;
        this.positionText = record != null && record.hasPosition
                ? String.format(Locale.ROOT, "X %,d  ·  Z %,d", record.x, record.z) + dimensionSuffix(record.dimension)
                : null;
        this.offlineDetail = this.lastPlayedText != null ? JelloText.t("screens.multiplayer.offlineDetail", "{0}  ·  last played {1}", this.failure, this.lastPlayedText) : this.failure;
        this.cardDetail = this.offlineDetail == null ? "" : fit(Fonts.BODY, this.offlineDetail, this.cardDetailRoom);
        this.panelDetail = this.offlineDetail == null ? "" : fit(Fonts.BODY, this.offlineDetail, this.panelDetailRoom);
    }

    private static String dimensionSuffix(@Nullable String dimension) {
        if (dimension == null || "overworld".equals(dimension)) {
            return "";
        }
        return switch (dimension) {
            case "the_nether" -> " (" + JelloText.t("screens.multiplayer.dim.nether", "Nether") + ")";
            case "the_end" -> " (" + JelloText.t("screens.multiplayer.dim.end", "End") + ")";
            default -> " (" + dimension + ")";
        };
    }

    /** "just now", "5 minutes ago", "2 hours ago", "3 days ago". */
    static String ago(long epochMillis) {
        long seconds = Math.max(0L, (System.currentTimeMillis() - epochMillis) / 1000L);
        if (seconds < 60) {
            return JelloText.t("screens.multiplayer.ago.now", "just now");
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes == 1 ? JelloText.t("screens.multiplayer.ago.minute", "a minute ago") : JelloText.t("screens.multiplayer.ago.minutes", "{0} minutes ago", minutes);
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours == 1 ? JelloText.t("screens.multiplayer.ago.hour", "an hour ago") : JelloText.t("screens.multiplayer.ago.hours", "{0} hours ago", hours);
        }
        long days = hours / 24;
        if (days < 60) {
            return days == 1 ? JelloText.t("screens.multiplayer.ago.yesterday", "yesterday") : JelloText.t("screens.multiplayer.ago.days", "{0} days ago", days);
        }
        return JelloText.t("screens.multiplayer.ago.months", "{0} months ago", days / 30);
    }

    /** Player names of the sample (anonymous ones left out), friends first. */
    List<NameAndId> sampleFriendsFirst() {
        List<NameAndId> friends = new ArrayList<>();
        List<NameAndId> others = new ArrayList<>();
        for (NameAndId player : this.sample) {
            if (player == null || player.equals(MinecraftServer.ANONYMOUS_PLAYER_PROFILE) || player.name() == null
                    || player.name().isBlank() || plain(player.name()).isBlank()) {
                continue;
            }
            if (isFriend(player.name())) {
                friends.add(player);
            } else {
                others.add(player);
            }
        }
        friends.addAll(others);
        return friends;
    }

    static boolean isFriend(String name) {
        Client client = Client.getInstance();
        return client != null && client.friendManager != null && client.friendManager.isFriend(name);
    }

    /** Formatting codes stripped, characters the fonts lack replaced. */
    static String plain(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return UxRender.safe(stripped == null ? "" : stripped);
    }

    /** {@code text} cut to {@code width} with "...". */
    static String fit(TrueTypeFont font, String text, int width) {
        if (width <= 0 || GuiUx.width(font, text) <= width) {
            return text;
        }
        int dots = GuiUx.width(font, "...");
        int end = text.length();
        while (end > 0 && GuiUx.width(font, text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** {@code text} in at most two lines of {@code width}, the second cut with "...". */
    static String[] wrap(TrueTypeFont font, String text, int width) {
        if (GuiUx.width(font, text) <= width) {
            return new String[]{text, ""};
        }
        int split = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ' && GuiUx.width(font, text.substring(0, i)) <= width) {
                split = i;
            }
        }
        if (split == 0) {
            return new String[]{fit(font, text, width), ""};
        }
        return new String[]{text.substring(0, split), fit(font, text.substring(split + 1).trim(), width)};
    }
}

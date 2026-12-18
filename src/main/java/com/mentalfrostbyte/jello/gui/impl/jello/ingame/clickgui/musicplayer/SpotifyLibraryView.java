package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.MusicPage;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.MusicSources;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.SpotifySource;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.SpotifyError;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Album;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Image;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Page;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playlist;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.SearchResult;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyArt;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import org.newdawn.slick.opengl.Texture;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spotify's side of the Click GUI music panel (boards 11 and 12), always in the Jello 5 look: Search, Liked Songs,
 * Recently Played and the player's playlists on the left; one list on the right, 20 items at most and then "OPEN
 * SPOTIFY"; the bar below in the art's colours, with the device. Nothing from Spotify sits next to Jello Music's
 * channels: the panel shows one source at a time. Lists are kept in memory for the session only.
 */
public final class SpotifyLibraryView extends CustomGuiScreen {
    static final int LEFT_W = 250;
    static final int BAR_H = 94;
    private static final int ROW_H = 40;
    private static final int LIST_X = 280;
    private static final int LIST_R = 770;
    private static final int MAX_ITEMS = 20;
    private static final long FRESH_MS = 60_000;

    private enum Section { SEARCH, LIKED, RECENT, PLAYLIST }

    /** A list as Spotify last gave it. */
    private record Listing(List<Track> tracks, int total, long at) {
    }

    // what the panel shows, kept while the Click GUI is closed and opened again
    private static Section section = Section.LIKED;
    private static @Nullable Playlist playlist;
    private static String query = "";
    private static boolean peek;
    /** The search field takes the keys when the panel next draws (the Spotlight opened it). */
    private static boolean focusSearch;

    // the session's lists (memory only), for one account
    private static String cachedFor = "";
    private static final Map<String, Listing> LISTS = new ConcurrentHashMap<>();
    private static final Map<String, String> ERRORS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> LIKED = new ConcurrentHashMap<>();
    private static final Map<String, Long> QUEUED = new ConcurrentHashMap<>();
    private static volatile @Nullable List<Playlist> playlists;
    private static volatile long playlistsAt;
    private static volatile @Nullable SearchResult found;
    private static volatile String foundFor = "";

    private float mx = -1;
    private float my = -1;
    private float scroll;
    private float navScroll;
    private boolean typing;
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(float px, float py) {
            return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
        }
    }

    public SpotifyLibraryView(CustomGuiScreen parent) {
        super(parent, "spotifyLibrary", 0, 0, parent.getWidthA(), parent.getHeightA());
    }

    // ---- which side shows ----

    /** True when the panel shows Spotify's side: the player is Spotify, or the switch was pressed while signed out. */
    public static boolean showing() {
        return SpotifyHub.allowed() && (MusicSources.spotifyActive() || peek) && !SpotifyHub.offCamera();
    }

    static void pick(boolean spotify) {
        if (!spotify) {
            peek = false;
            if (MusicSources.spotifyActive()) {
                MusicSources.use(MusicSources.JELLO);
            }
            return;
        }
        SpotifyRemote remote = SpotifyHub.get();
        if (remote.connected()) {
            peek = false;
            MusicSources.use(MusicSources.SPOTIFY);
        } else {
            peek = true; // signed out: show how to connect, and leave Jello Music playing
        }
    }

    /** Opens the Click GUI on Spotify's search with {@code words} searched: the Spotlight's "Search Spotify for …". */
    public static void openSearch(String words) {
        SpotifyRemote remote = SpotifyHub.get();
        pick(true);
        forAccount(remote);
        section = Section.SEARCH;
        query = words.length() > 80 ? words.substring(0, 80) : words;
        focusSearch = true;
        runSearch(remote, query.trim());
        UxScreens.openByName(UxScreens.CLICK_GUI);
    }

    // ---- input ----

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mx = mouseX - this.method13271();
        this.my = mouseY - this.method13272();
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        float x = mouseX - this.method13271();
        float y = mouseY - this.method13272();
        boolean wasTyping = this.typing;
        this.typing = false;
        for (int i = this.hits.size() - 1; i >= 0; i--) {
            Hit hit = this.hits.get(i);
            if (hit.in(x, y)) {
                hit.action().run();
                return true;
            }
        }
        if (wasTyping && section == Section.SEARCH && x >= LEFT_W && y < 86) {
            this.typing = true;
        }
        return true;
    }

    @Override
    public void voidEvent3(float amount) {
        if (this.mx >= LEFT_W && this.mx < this.getWidthA() && this.my >= 0 && this.my < this.getHeightA() - BAR_H) {
            this.scroll -= amount * ROW_H * 1.5F;
        } else if (this.mx >= 0 && this.mx < LEFT_W && this.my >= 130 && this.my < this.getHeightA() - 180) {
            this.navScroll -= amount * 36;
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.typing && typed >= ' ' && query.length() < 80) {
            query += typed;
        }
    }

    @Override
    public void keyPressed(int key) {
        if (!this.typing) {
            return;
        }
        long window = Minecraft.getInstance().getWindow().handle();
        boolean ctrl = InputMappings.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL) || InputMappings.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (key == GLFW.GLFW_KEY_BACKSPACE && !query.isEmpty()) {
            query = ctrl ? "" : query.substring(0, query.length() - 1);
        } else if (key == GLFW.GLFW_KEY_V && ctrl) {
            String paste = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " ");
            query = (query + paste).substring(0, Math.min(80, query.length() + paste.length()));
        } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            this.search();
        }
    }

    // ---- loading (memory only) ----

    private static void forAccount(SpotifyRemote remote) {
        String account = remote.account() == null ? "" : remote.account();
        if (!account.equals(cachedFor)) {
            cachedFor = account;
            LISTS.clear();
            ERRORS.clear();
            LIKED.clear();
            QUEUED.clear();
            playlists = null;
            found = null;
            foundFor = "";
            playlist = null;
            if (section == Section.PLAYLIST) {
                section = Section.LIKED;
            }
        }
    }

    private static String key() {
        return switch (section) {
            case LIKED -> "liked";
            case RECENT -> "recent";
            case PLAYLIST -> "playlist:" + (playlist == null ? "" : playlist.id());
            case SEARCH -> "search";
        };
    }

    private void load(SpotifyRemote remote) {
        long now = System.currentTimeMillis();
        if (playlists == null || now - playlistsAt > FRESH_MS) {
            playlistsAt = now;
            remote.read("playlists", api -> api.playlists(0, MAX_ITEMS), page -> playlists = page.items(),
                    e -> ERRORS.put("playlists", message(e)));
        }
        if (section == Section.PLAYLIST && playlist == null) {
            section = Section.LIKED;
        }
        if (section == Section.SEARCH) {
            return;
        }
        String key = key();
        Listing have = LISTS.get(key);
        if (have != null && now - have.at() < FRESH_MS) {
            return;
        }
        Section from = section;
        Playlist list = playlist;
        remote.read(key, api -> switch (from) {
            case LIKED -> api.likedSongs(0, MAX_ITEMS);
            case RECENT -> {
                List<Track> recent = api.recentlyPlayed(MAX_ITEMS);
                yield new Page<>(recent, recent.size());
            }
            default -> api.playlistItems(list.id(), 0, MAX_ITEMS);
        }, page -> {
            LISTS.put(key, new Listing(page.items(), page.total(), System.currentTimeMillis()));
            ERRORS.remove(key);
            if (from == Section.LIKED) {
                page.items().forEach(t -> LIKED.put(t.uri(), true));
            } else {
                checkLiked(remote, page.items());
            }
        }, e -> ERRORS.put(key, message(e)));
    }

    /** Asks which of these are in Liked Songs (one call for the lot), for the marks beside them. */
    private static void checkLiked(SpotifyRemote remote, List<Track> tracks) {
        List<String> unknown = new ArrayList<>();
        for (Track t : tracks) {
            if (!t.episode() && !LIKED.containsKey(t.uri())) {
                unknown.add(t.uri());
            }
        }
        if (unknown.isEmpty()) {
            return;
        }
        remote.read("liked:" + unknown.hashCode(), api -> api.inLibrary(unknown), saved -> {
            for (int i = 0; i < unknown.size() && i < saved.size(); i++) {
                LIKED.put(unknown.get(i), Boolean.TRUE.equals(saved.get(i)));
            }
        }, e -> {
        });
    }

    private void search() {
        if (runSearch(SpotifyHub.get(), query.trim())) {
            this.typing = false;
            this.scroll = 0;
        }
    }

    private static boolean runSearch(SpotifyRemote remote, String q) {
        if (q.isEmpty() || !remote.connected()) {
            return false;
        }
        found = null;
        foundFor = q;
        ERRORS.remove("search");
        remote.read("search", api -> api.search(q, 5), result -> {
            if (q.equals(foundFor)) {
                found = result;
                checkLiked(remote, result.tracks().items());
            }
        }, e -> ERRORS.put("search", message(e)));
        return true;
    }

    /** Captures only: shows {@code liked}, {@code recent}, {@code playlist <n>} or {@code search <words>}. */
    public static void capture(String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        switch (a[0]) {
            case "liked" -> section = Section.LIKED;
            case "recent" -> section = Section.RECENT;
            case "playlist" -> {
                List<Playlist> lists = playlists;
                int n = a.length > 1 ? Integer.parseInt(a[1]) : 0;
                if (lists != null && n < lists.size()) {
                    section = Section.PLAYLIST;
                    playlist = lists.get(n);
                }
            }
            case "search" -> {
                section = Section.SEARCH;
                query = a.length > 1 ? a[1] : "";
                runSearch(SpotifyHub.get(), query);
            }
            default -> throw new IllegalArgumentException("spotify library " + arg);
        }
    }

    private static String message(SpotifyError e) {
        return switch (e.kind()) {
            case OFFLINE -> JelloText.t("spotify.empty.offline", "Can't reach Spotify");
            case QUOTA -> JelloText.t("spotify.library.quota", "Your Spotify app has used its quota for now. Lists come back later.");
            case BUSY -> JelloText.t("spotify.library.busy", "Spotify asked Jello to slow down. Try again in a moment.");
            default -> JelloText.t("spotify.library.error", "Spotify didn't answer. Try again in a moment.");
        };
    }

    // ---- actions ----

    private void show(Section next, @Nullable Playlist list) {
        section = next;
        playlist = list;
        this.scroll = 0;
        this.typing = next == Section.SEARCH;
    }

    private static void play(SpotifyRemote remote, List<Track> tracks, int index) {
        Track track = tracks.get(index);
        if (section == Section.PLAYLIST && playlist != null) {
            remote.playContext(playlist.uri(), track.uri());
            return;
        }
        List<String> uris = new ArrayList<>();
        for (int i = index; i < tracks.size(); i++) {
            uris.add(tracks.get(i).uri());
        }
        remote.playTracks(uris);
    }

    private static void like(SpotifyRemote remote, Track track) {
        boolean liked = Boolean.TRUE.equals(LIKED.get(track.uri()));
        LIKED.put(track.uri(), !liked);
        LISTS.remove("liked"); // Liked Songs changed: read it again when it is opened
        remote.setLiked(track, !liked);
    }

    private static String openUrl() {
        return switch (section) {
            case LIKED -> "https://open.spotify.com/collection/tracks";
            case PLAYLIST -> playlist != null && !playlist.externalUrl().isEmpty() ? playlist.externalUrl() : "https://open.spotify.com/";
            case SEARCH -> "https://open.spotify.com/search/" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8).replace("+", "%20");
            case RECENT -> "https://open.spotify.com/";
        };
    }

    // ---- drawing ----

    @Override
    public void draw(float alpha) {
        this.hits.clear();
        SpotifyRemote remote = SpotifyHub.get();
        forAccount(remote);
        if (focusSearch) {
            focusSearch = false;
            this.typing = section == Section.SEARCH;
            this.scroll = 0;
        }
        boolean connected = remote.connected();
        if (connected) {
            remote.seen(SpotifyRemote.Surface.FULL);
            this.load(remote);
        }
        float a = Math.max(0.0F, Math.min(1.0F, alpha));
        GuiUx.draw(c -> {
            if (connected) {
                this.drawNav(c, remote, a);
                this.drawList(c, remote, a);
            } else {
                this.drawSignedOut(c, remote, a);
            }
            this.drawBar(c, remote, a);
        });
        super.draw(alpha);
    }

    private boolean over(float x, float y, float w, float h) {
        return this.mx >= x && this.mx < x + w && this.my >= y && this.my < y + h;
    }

    private static int white(float alpha) {
        return HudLook.alpha(0xFFFFFFFF, alpha);
    }

    private static Ui6Font light() {
        return HudLook.text();
    }

    private static Ui6Font medium() {
        return HudLook.strong();
    }

    private static @Nullable String art(List<Image> images, int size) {
        String best = null;
        int bestWidth = 0;
        for (Image image : images) {
            boolean better = best == null || image.width() >= size && (bestWidth < size || image.width() < bestWidth)
                    || bestWidth < size && image.width() > bestWidth;
            if (better) {
                best = image.url();
                bestWidth = image.width();
            }
        }
        return best;
    }

    /** Art from Spotify as it is: square, small round corners, nothing drawn over it. */
    private static void cover(Ui6Canvas c, @Nullable String url, float x, float y, float size, float radius, float a) {
        Texture texture = SpotifyArt.texture(url);
        if (texture != null) {
            HudLook.image(c, texture, x, y, size, size, radius, white(a));
        } else {
            c.roundRect(x, y, size, size, radius, HudLook.alpha(0xFF2C2C34, a));
        }
    }

    private void link(Ui6Canvas c, String label, float right, float y, float a, Runnable action) {
        float w = medium().width(label, 12) * 1.0F + label.length() * 1.2F;
        float x = right - w - 16;
        boolean hover = this.over(x - 4, y - 6, w + 24, 24);
        int color = white((hover ? 1.0F : 0.85F) * a);
        float cx = x;
        for (int i = 0; i < label.length(); i++) {
            String ch = String.valueOf(label.charAt(i));
            c.text(medium(), ch, cx, y, 12, color);
            cx += medium().width(ch, 12) + 1.2F;
        }
        // the "opens outside" arrow
        float ax = right - 9;
        float ay = y + 7;
        c.line(ax - 4, ay - 3, ax - 4, ay + 4, 1.2F, color);
        c.line(ax - 4, ay + 4, ax + 3, ay + 4, 1.2F, color);
        c.line(ax - 1, ay - 3, ax + 4, ay - 3, 1.2F, color);
        c.line(ax + 4, ay - 3, ax + 4, ay + 1, 1.2F, color);
        c.line(ax + 4, ay - 3, ax, ay + 1, 1.2F, color);
        this.hits.add(new Hit(x - 4, y - 6, w + 24, 24, action));
    }

    // ---- left: what to show ----

    private void drawNav(Ui6Canvas c, SpotifyRemote remote, float a) {
        float y = 136;
        this.navItem(c, JelloText.t("spotify.library.search", "Search"), y, section == Section.SEARCH, a, () -> this.show(Section.SEARCH, null));
        this.navItem(c, JelloText.t("spotify.library.liked", "Liked Songs"), y + 36, section == Section.LIKED, a, () -> this.show(Section.LIKED, null));
        this.navItem(c, JelloText.t("spotify.library.recent", "Recently Played"), y + 72, section == Section.RECENT, a, () -> this.show(Section.RECENT, null));

        String caps = JelloText.t("spotify.library.playlists", "YOUR PLAYLISTS");
        float capsW = light().width(caps, 11) + caps.length() * 0.8F;
        float cx = (LEFT_W - capsW) / 2;
        for (int i = 0; i < caps.length(); i++) {
            String ch = String.valueOf(caps.charAt(i));
            c.text(light(), ch, cx, y + 116, 11, white(0.4F * a));
            cx += light().width(ch, 11) + 0.8F;
        }

        List<Playlist> lists = playlists;
        if (lists == null) {
            return;
        }
        float top = y + 138;
        float bottom = this.getHeightA() - 180;
        float max = Math.max(0, lists.size() * 36 - (bottom - top));
        this.navScroll = Math.max(0, Math.min(max, this.navScroll));
        c.push();
        c.clip(0, top - 6, LEFT_W, bottom - top + 6);
        for (int i = 0; i < lists.size(); i++) {
            Playlist p = lists.get(i);
            float ry = top + i * 36 - this.navScroll;
            if (ry < top - 36 || ry > bottom) {
                continue;
            }
            boolean on = section == Section.PLAYLIST && playlist != null && playlist.id().equals(p.id());
            this.navItem(c, p.name(), ry, on, a, () -> this.show(Section.PLAYLIST, p));
        }
        c.pop();
    }

    private void navItem(Ui6Canvas c, String label, float y, boolean on, float a, Runnable action) {
        boolean hover = this.over(0, y - 8, LEFT_W, 34);
        String fit = GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont14, label, LEFT_W - 40);
        Ui6Font font = on ? medium() : light();
        float w = font.width(fit, 14);
        c.text(font, fit, (LEFT_W - w) / 2, y, 14, white((on ? 1.0F : hover ? 0.95F : 0.75F) * a));
        if (on) {
            c.rect(0, y - 6, 4, 30, HudLook.alpha(GuiUx.accent(), a));
        }
        this.hits.add(new Hit(0, y - 8, LEFT_W, 34, action));
    }

    // ---- right: the list ----

    private void drawList(Ui6Canvas c, SpotifyRemote remote, float a) {
        if (section == Section.SEARCH) {
            this.drawSearch(c, remote, a);
            return;
        }
        String key = key();
        Listing listing = LISTS.get(key);
        String title = switch (section) {
            case LIKED -> JelloText.t("spotify.library.liked", "Liked Songs");
            case RECENT -> JelloText.t("spotify.library.recent", "Recently Played");
            default -> playlist == null ? "" : playlist.name();
        };
        c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont28, title, 380), LIST_X, 24, 28, white(a));
        if (listing != null) {
            String sub = switch (section) {
                case LIKED -> JelloText.t("spotify.library.likedSub", "{0} songs · newest first", listing.total());
                case RECENT -> JelloText.t("spotify.library.recentSub", "Newest first");
                default -> JelloText.t("music.upNext.many", "{0} songs", listing.total());
            };
            c.text(light(), sub, LIST_X + 2, 62, 13, white(0.5F * a));
        }
        SpotifyMarks.logo(c, light(), LIST_R - 26 * SpotifyMarks.LOGO_ASPECT, 26, 26, 0.85F * a, true);

        String error = ERRORS.get(key);
        if (listing == null) {
            if (error != null) {
                this.centred(c, error, 280, a);
            } else {
                GuiUx.spinner((LEFT_W + this.getWidthA()) / 2.0F - 15, 250, 30, (int) (SigmaClock.millis() / 80 % 12), white(0.6F * a));
            }
            return;
        }
        if (listing.tracks().isEmpty()) {
            this.centred(c, JelloText.t("spotify.library.empty", "Nothing here yet."), 280, a);
            return;
        }
        this.rows(c, remote, listing.tracks(), 92, 9, a, false);

        float fy = 462;
        c.rect(LIST_X, fy, LIST_R - LIST_X, 1, white(0.12F * a));
        if (listing.total() > listing.tracks().size()) {
            c.text(light(), JelloText.t("spotify.library.shown", "{0} of {1} shown here", listing.tracks().size(), listing.total()),
                    LIST_X, fy + 14, 13, white(0.5F * a));
        }
        this.link(c, JelloText.t("spotify.library.open", "OPEN SPOTIFY"), LIST_R + 12, fy + 14, a, () -> SpotifyHub.open(openUrl()));
    }

    private void centred(Ui6Canvas c, String text, float y, float a) {
        float mid = (LEFT_W + this.getWidthA()) / 2.0F;
        c.text(light(), text, mid, y, 14, white(0.6F * a), Ui6Canvas.Align.CENTER);
    }

    /** Song rows: 32 px art with 4 px corners, title, artist, length and the like mark; Play and Queue on hover. */
    private void rows(Ui6Canvas c, SpotifyRemote remote, List<Track> tracks, float top, int visible, float a, boolean plusOnly) {
        float height = visible * ROW_H;
        float max = Math.max(0, tracks.size() * ROW_H - height);
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        Playback now = remote.playback();
        String playingUri = now.hasTrack() ? now.track().uri() : "";
        boolean control = remote.canControl();
        c.push();
        c.clip(LEFT_W, top, this.getWidthA() - LEFT_W, height);
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            float y = top + i * ROW_H - this.scroll;
            if (y + ROW_H < top || y > top + height) {
                continue;
            }
            boolean inList = this.my >= top && this.my < top + height;
            boolean hover = inList && this.over(LEFT_W + 15, y, this.getWidthA() - LEFT_W - 30, ROW_H);
            if (hover) {
                c.rect(LEFT_W + 15, y, this.getWidthA() - LEFT_W - 30, ROW_H, white(0.06F * a));
            }
            cover(c, t.artUrl(64), LIST_X, y + 4, 32, 4, a);
            boolean playing = t.uri().equals(playingUri);
            int titleColor = playing ? HudLook.alpha(GuiUx.accent(), a) : white(0.95F * a);
            float textW = hover && control ? 250 : 360;
            String name = GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont14, t.name(), textW);
            c.text(light(), name, LIST_X + 46, y + 5, 14, titleColor);
            c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont12, t.artistLine(), textW),
                    LIST_X + 46, y + 22, 11, white(0.5F * a));
            String length = time(t.durationMs());
            c.text(light(), length, LIST_R - 35, y + 13, 12, white(0.55F * a), Ui6Canvas.Align.RIGHT);

            // the like mark: a filled check when in Liked Songs, a "+" to add it
            Boolean liked = LIKED.get(t.uri());
            float lx = LIST_R - 18;
            float ly = y + ROW_H / 2.0F;
            if (!t.episode() && (liked != null || plusOnly)) {
                boolean likeHover = hover && this.over(lx - 11, ly - 11, 22, 22);
                if (Boolean.TRUE.equals(liked)) {
                    c.circle(lx, ly, 8, HudLook.alpha(GuiUx.accent(), a));
                    UxIcons.CHECK.draw(c, lx, ly, 11, white(a));
                } else {
                    c.ring(lx, ly, 7.5F, 1.2F, white((likeHover ? 0.9F : 0.5F) * a));
                    UxIcons.PLUS.draw(c, lx, ly, 10, white((likeHover ? 0.9F : 0.5F) * a));
                }
                this.hits.add(new Hit(lx - 11, ly - 11, 22, 22, () -> like(remote, t)));
            }

            if (hover && control) {
                Long queuedAt = QUEUED.get(t.uri());
                boolean queued = queuedAt != null && System.currentTimeMillis() - queuedAt < 2500;
                String queue = queued ? JelloText.t("spotify.library.queued", "Queued") : JelloText.t("spotify.library.queue", "Queue");
                String play = JelloText.t("spotify.library.play", "Play");
                float qw = light().width(queue, 12) + 18;
                float qx = LIST_R - 80 - qw;
                float pw = light().width(play, 12) + 16;
                float px = qx - 12 - pw;
                boolean pHover = this.over(px - 4, y + 8, pw + 8, 24);
                boolean qHover = this.over(qx - 4, y + 8, qw + 8, 24);
                UxIcons.PLAY.draw(c, px + 5, ly, 10, white((pHover ? 1.0F : 0.85F) * a));
                c.text(light(), play, px + 14, ly - 7, 12, white((pHover ? 1.0F : 0.85F) * a));
                (queued ? UxIcons.CHECK : UxIcons.LIST).draw(c, qx + 6, ly, 11, white((qHover ? 1.0F : 0.85F) * a));
                c.text(light(), queue, qx + 17, ly - 7, 12, white((qHover ? 1.0F : 0.85F) * a));
                int index = i;
                this.hits.add(new Hit(LEFT_W + 15, y, this.getWidthA() - LEFT_W - 30, ROW_H, () -> play(remote, tracks, index)));
                this.hits.add(new Hit(px - 4, y + 8, pw + 8, 24, () -> play(remote, tracks, index)));
                this.hits.add(new Hit(qx - 4, y + 8, qw + 8, 24, () -> {
                    remote.addToQueue(t.uri());
                    QUEUED.put(t.uri(), System.currentTimeMillis());
                }));
                if (!t.episode() && (liked != null || plusOnly)) {
                    this.hits.add(new Hit(lx - 11, ly - 11, 22, 22, () -> like(remote, t))); // over the row's own click
                }
            }
        }
        c.pop();
    }

    private static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    // ---- right: search (board 12) ----

    private void drawSearch(Ui6Canvas c, SpotifyRemote remote, float a) {
        boolean caret = this.typing && SigmaClock.millis() / 500 % 2 == 0;
        if (query.isEmpty()) {
            c.text(light(), JelloText.t("spotify.library.searchHint", "Search Spotify"), LIST_X + 2, 30, 25, white(0.35F * a));
            if (caret) {
                c.rect(LIST_X + 1, 32, 1.5F, 26, white(0.8F * a));
            }
        } else {
            String shown = GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont25, query, 440);
            c.text(light(), shown, LIST_X + 2, 30, 25, white(a));
            if (caret) {
                c.rect(LIST_X + 4 + light().width(shown, 25), 32, 1.5F, 26, white(0.8F * a));
            }
        }
        UxIcons.SEARCH.draw(c, LIST_R - 12, 45, 18, white(0.6F * a));
        c.rect(LIST_X, 80, LIST_R - LIST_X, 1, white((this.typing ? 0.35F : 0.15F) * a));
        this.hits.add(new Hit(LEFT_W, 0, this.getWidthA() - LEFT_W, 86, () -> this.typing = true));
        this.hits.add(new Hit(LIST_R - 26, 30, 30, 30, this::search));

        SearchResult result = found;
        String error = ERRORS.get("search");
        if (result == null) {
            if (error != null) {
                this.centred(c, error, 250, a);
            } else if (!foundFor.isEmpty()) {
                GuiUx.spinner((LEFT_W + this.getWidthA()) / 2.0F - 15, 230, 30, (int) (SigmaClock.millis() / 80 % 12), white(0.6F * a));
            } else {
                this.centred(c, JelloText.t("spotify.library.searchHelp", "Type a song, artist or album, then press Enter."), 250, a);
            }
            return;
        }
        List<Track> tracks = result.tracks().items();
        List<Album> albums = result.albums().items();
        if (tracks.isEmpty() && albums.isEmpty()) {
            this.centred(c, JelloText.t("spotify.library.noResults", "Nothing found for “{0}”.", foundFor), 250, a);
            return;
        }
        caps(c, JelloText.t("spotify.library.songs", "SONGS"), LIST_X, 101, a);
        SpotifyMarks.logo(c, light(), LIST_R - 22 * SpotifyMarks.LOGO_ASPECT, 95, 22, 0.85F * a, true);
        this.rows(c, remote, tracks.subList(0, Math.min(5, tracks.size())), 124, 5, a, true);

        if (!albums.isEmpty()) {
            caps(c, JelloText.t("spotify.library.albums", "ALBUMS"), LIST_X, 340, a);
            this.link(c, JelloText.t("spotify.library.more", "MORE ON SPOTIFY"), LIST_R + 12, 339, a, () -> SpotifyHub.open(openUrl()));
            for (int i = 0; i < Math.min(4, albums.size()); i++) {
                Album album = albums.get(i);
                float x = LIST_X + i * 124;
                float y = 362;
                boolean hover = this.over(x, y, 84, 84);
                cover(c, art(album.art(), 300), x, y, 84, 4, a);
                c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont12, album.name(), 110),
                        x, y + 92, 12, white((hover ? 1.0F : 0.9F) * a));
                c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont12, album.artistLine(), 110),
                        x, y + 108, 10, white(0.5F * a));
                if (remote.canControl()) {
                    this.hits.add(new Hit(x, y, 84, 122, () -> remote.playContext(album.uri(), null)));
                }
            }
        }
    }

    private static void caps(Ui6Canvas c, String text, float x, float y, float a) {
        float cx = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            c.text(light(), ch, cx, y, 11, white(0.5F * a));
            cx += light().width(ch, 11) + 0.8F;
        }
    }

    // ---- signed out ----

    private void drawSignedOut(Ui6Canvas c, SpotifyRemote remote, float a) {
        float mid = (LEFT_W + this.getWidthA()) / 2.0F;
        SpotifyMarks.icon(c, mid, 190, 44, 0.9F * a, true);
        boolean offline = remote.state() == SpotifyRemote.State.OFFLINE;
        String title = offline ? JelloText.t("spotify.empty.offline", "Can't reach Spotify")
                : JelloText.t("spotify.empty.notConnected", "Spotify isn't connected");
        String detail = offline ? JelloText.t("spotify.empty.offline.detail", "Jello tries again in a moment.")
                : JelloText.t("spotify.empty.notConnected.detail", "Set it up in Jello Settings › Music.");
        c.text(light(), title, mid, 236, 20, white(0.95F * a), Ui6Canvas.Align.CENTER);
        c.text(light(), detail, mid, 266, 14, white(0.55F * a), Ui6Canvas.Align.CENTER);
        if (!offline) {
            String label = JelloText.t("spotify.empty.openSettings", "Music settings");
            float w = light().width(label, 14) + 36;
            float x = mid - w / 2;
            boolean hover = this.over(x, 302, w, 32);
            c.roundRect(x, 302, w, 32, 16, HudLook.alpha(GuiUx.accent(), (hover ? 1.0F : 0.9F) * a));
            c.text(light(), label, mid, 309, 14, white(a), Ui6Canvas.Align.CENTER);
            this.hits.add(new Hit(x, 302, w, 32, MusicPage::openSettings));
        }
    }

    // ---- the bar ----

    private void drawBar(Ui6Canvas c, SpotifyRemote remote, float a) {
        float w = this.getWidthA();
        float h = this.getHeightA();
        float top = h - BAR_H;
        Playback p = remote.playback();
        boolean has = remote.connected() && p.hasTrack();
        String url = has ? p.track().artUrl(300) : null;
        int[] palette = SpotifyArt.palette(url);
        int from = palette != null ? palette[0] : 0xFF1F2430;
        int to = palette != null ? palette[Math.min(1, palette.length - 1)] : 0xFF2A2F3D;
        c.gradient(0, top, w, BAR_H, 0, HudLook.alpha(from, a), HudLook.alpha(to, a), HudLook.alpha(to, a), HudLook.alpha(from, a));
        c.rect(0, top, w, BAR_H, HudLook.alpha(0xFF000000, 0.28F * a));

        // the art over the left column, as in Jello Music's bar
        float coverX = (LEFT_W - 114) / 2.0F;
        float coverY = h - 170;
        HudLook.softShadow(c, coverX, coverY, 114, 114, 14, a);
        cover(c, url, coverX, coverY, 114, 8, a);
        if (has) {
            Track t = p.track();
            c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont14, t.name(), LEFT_W - 60),
                    LEFT_W / 2.0F, h - 43, 14, white(a), Ui6Canvas.Align.CENTER);
            c.text(light(), GuiUx.fit(com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont14, t.artistLine(), LEFT_W - 60),
                    LEFT_W / 2.0F, h - 24, 13, white(0.8F * a), Ui6Canvas.Align.CENTER);
        } else {
            c.text(light(), JelloText.t("spotify.empty.nothing", "Nothing playing on Spotify"), LEFT_W / 2.0F, h - 34, 13, white(0.7F * a),
                    Ui6Canvas.Align.CENTER);
        }

        // controls: repeat, previous, play or pause, next
        boolean control = remote.connected() && remote.canControl() && has;
        float cy = top + 45;
        float mid = (LEFT_W + w) / 2.0F;
        Repeat repeat = p.repeat();
        boolean canRepeat = control && !p.disallows().repeat();
        float rx = LEFT_W + 26;
        boolean rHover = canRepeat && this.over(rx - 16, cy - 16, 32, 32);
        (repeat == Repeat.TRACK ? UxIcons.REPEAT_ONE : UxIcons.REPEAT).draw(c, rx, cy - 3, 20,
                repeat == Repeat.OFF ? white((canRepeat ? rHover ? 1.0F : 0.75F : 0.3F) * a) : HudLook.alpha(GuiUx.accent(), a));
        if (has) {
            c.text(light(), time(p.progressAt(System.currentTimeMillis())), rx, cy + 14, 13, white(0.85F * a), Ui6Canvas.Align.CENTER);
        }
        if (canRepeat) {
            Repeat next = switch (repeat) {
                case OFF -> Repeat.CONTEXT;
                case CONTEXT -> Repeat.TRACK;
                case TRACK -> Repeat.OFF;
            };
            this.hits.add(new Hit(rx - 16, cy - 16, 32, 32, () -> remote.setRepeat(next)));
        }
        c.rect(LEFT_W + 82, top + 24, 1, 40, white(0.15F * a));

        boolean canPrev = control && !p.disallows().previous();
        boolean canNext = control && !p.disallows().next();
        this.control(c, p.playing() ? UxIcons.PAUSE : UxIcons.PLAY, mid, cy, 30, control, a, () -> remote.setPlaying(!p.playing()));
        this.control(c, UxIcons.PREV, mid - 110, cy, 26, canPrev, a, remote::previous);
        this.control(c, UxIcons.NEXT, mid + 117, cy, 26, canNext, a, remote::next);

        // the device chip and the song's length
        Device device = p.device();
        if (has && device != null) {
            String label = SpotifySource.deviceLabel(device);
            float lw = light().width(label, 12);
            float chipW = lw + 38;
            float chipX = w - 26 - chipW;
            float chipY = top + 16;
            c.roundRect(chipX, chipY, chipW, 24, 6, white(0.14F * a));
            laptop(c, chipX + 15, chipY + 12, white(0.9F * a));
            c.text(light(), label, chipX + 28, chipY + 5, 12, white(0.9F * a));
            c.text(light(), time(p.track().durationMs()), w - 15, cy + 14, 13, white(0.85F * a), Ui6Canvas.Align.RIGHT);
        }
        if (remote.connected() && remote.viewOnly()) {
            c.text(light(), JelloText.t("spotify.library.viewOnly", "View only: Spotify Premium plays songs from here"), mid, top + 72,
                    11, white(0.55F * a), Ui6Canvas.Align.CENTER);
        }

        // the progress line under the bar's right part
        c.rect(LEFT_W, h - 5, w - LEFT_W, 5, white(0.12F * a));
        if (has && p.track().durationMs() > 0) {
            float f = Math.min(1.0F, p.progressAt(System.currentTimeMillis()) / (float) p.track().durationMs());
            c.rect(LEFT_W, h - 5, (w - LEFT_W) * f, 5, white(0.6F * a));
        }
    }

    private void control(Ui6Canvas c, UxIcons icon, float cx, float cy, float size, boolean enabled, float a, Runnable action) {
        boolean hover = enabled && this.over(cx - size, cy - size, size * 2, size * 2);
        icon.draw(c, cx, cy, size, white((enabled ? hover ? 1.0F : 0.85F : 0.3F) * a));
        if (enabled) {
            this.hits.add(new Hit(cx - size, cy - size, size * 2, size * 2, action));
        }
    }

    /** A small laptop: the device chip's mark for a computer, and for the rest too (the chip names the device). */
    private static void laptop(Ui6Canvas c, float cx, float cy, int color) {
        c.roundRect(cx - 6, cy - 5, 12, 8, 1.5F, 0, 1.2F, color);
        c.line(cx - 8, cy + 5, cx + 8, cy + 5, 1.2F, color);
    }

    // ---- the switch under "Jello music" ----

    /** The segmented "Jello Music / Spotify" switch, on both sides of the panel while Spotify is on (board 11). */
    public static final class SourceSwitch extends CustomGuiScreen {
        private float mx = -1;

        public SourceSwitch(CustomGuiScreen parent) {
            super(parent, "sourceSwitch", 23, 86, 204, 28);
        }

        @Override
        public void updatePanelDimensions(int mouseX, int mouseY) {
            super.updatePanelDimensions(mouseX, mouseY);
            this.mx = this.method13298() ? mouseX - this.method13271() : -1;
        }

        @Override
        public boolean onClick(int mouseX, int mouseY, int mouseButton) {
            pick(mouseX - this.method13271() >= this.getWidthA() / 2.0F);
            return true;
        }

        @Override
        public void draw(float alpha) {
            float a = Math.max(0.0F, Math.min(1.0F, alpha));
            boolean spotify = showing();
            float x = this.getXA();
            float y = this.getYA();
            float w = this.getWidthA();
            float h = this.getHeightA();
            float half = w / 2.0F;
            GuiUx.draw(c -> {
                c.roundRect(x, y, w, h, 7, white(0.12F * a));
                float sx = spotify ? x + half : x;
                c.roundRect(sx + 2, y + 2, half - 4, h - 4, 5, white(0.95F * a));
                String jello = JelloText.t("music.source.jello", "Jello Music");
                int on = HudLook.alpha(0xFF3A3A40, a);
                boolean hoverLeft = this.mx >= 0 && this.mx < half;
                boolean hoverRight = this.mx >= half;
                c.text(light(), jello, x + half / 2, y + 7, 12, spotify ? white((hoverLeft ? 1.0F : 0.8F) * a) : on, Ui6Canvas.Align.CENTER);
                String label = "Spotify";
                float lw = light().width(label, 12);
                float lx = x + half + (half - lw - 16) / 2;
                SpotifyMarks.icon(c, lx + 5, y + h / 2, 11, a, !spotify);
                c.text(light(), label, lx + 16, y + 7, 12, spotify ? on : white((hoverRight ? 1.0F : 0.8F) * a));
            });
            super.draw(alpha);
        }
    }
}

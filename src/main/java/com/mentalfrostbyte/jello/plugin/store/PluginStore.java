package com.mentalfrostbyte.jello.plugin.store;

import com.mentalfrostbyte.jello.data.JelloData;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;

/**
 * The plugin store: browse the plugins of Jello's own list, get one, update it, remove it.
 *
 * <p>For a screen: call {@link #refresh()} when it opens, read {@link #view()} every frame (it only hands over the last
 * answer) and call {@link #install}, {@link #update} or {@link #remove} on the player's click, never by itself. All the
 * work happens on the store's own thread. {@link #cancel} ends a download; {@link #power} and {@link #turn} are the
 * switch of a plugin that runs.
 *
 * <p>What it never does: get anything that is not in the list, use a file whose size or SHA-256 differs from the list,
 * or touch a jar it did not put there (the player's own, or the launcher's).
 *
 * <p>Fabric opens the mods before any mod runs and keeps them open. So a new plugin starts at the next start, and an
 * update or a removal is made by a small helper right after the game has closed ({@link StoreSwap}). When the helper
 * can't (the computer was switched off), the change keeps waiting, and the next time the game closes it is tried again.
 */
public final class PluginStore {
    /** How an action ended, in one line for the player. */
    public record Result(boolean ok, String message) {
    }

    /** Stops an action; the message is the player's. */
    private static final class Refused extends Exception {
        /** Something went wrong, so the row says so; else it was only not the time to ask. */
        final boolean failure;

        Refused(String message) {
            this(message, false);
        }

        Refused(String message, boolean failure) {
            super(message);
            this.failure = failure;
        }
    }

    /** An install or update that was asked for and isn't done. Its lock guards {@code thread}, {@code cancelled} and {@code over}. */
    private static final class Download {
        volatile float progress;
        volatile boolean cancelled;
        /** The thread that waits for the server, while it does. */
        @Nullable Thread thread;
        /** The jar is here (or isn't coming): too late to cancel. */
        boolean over;
    }

    private static final PluginStore INSTANCE = new PluginStore(new StoreHost.Game(), StoreFetcher.HTTPS);
    private static volatile PluginStore current = INSTANCE;

    private final StoreHost host;
    private final StoreFetcher fetcher;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Jello plugin store");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final Map<String, String> failures = new ConcurrentHashMap<>();
    private volatile StoreView view = new StoreView(StoreView.Source.LOADING, List.of());
    /** The installs and updates on their way, by plugin. */
    private final Map<String, Download> downloads = new ConcurrentHashMap<>();
    private final Set<String> removing = ConcurrentHashMap.newKeySet();
    private volatile boolean refreshing;

    // Only on the worker:
    private @Nullable StoreFolder folder;
    private StoreCatalogue catalogue = StoreCatalogue.EMPTY;
    private boolean haveCatalogue;
    private boolean looked;

    PluginStore(StoreHost host, StoreFetcher fetcher) {
        this.host = host;
        this.fetcher = fetcher;
    }

    public static PluginStore get() {
        return current;
    }

    /** Dev captures: {@link #get()} hands out {@code store} until this is called with null. */
    static void use(@Nullable PluginStore store) {
        current = store == null ? INSTANCE : store;
    }

    /** At game start: settles what the last session left, and makes the waiting changes when the game closes. */
    public static void start() {
        JelloData.addListener(INSTANCE::reload);
        INSTANCE.reload();
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE::finishAfterGame, "Jello plugin store changes"));
    }

    // =====================================================================================================
    // For the screen
    // =====================================================================================================

    /** What to show now. Cheap: call it every frame. */
    public StoreView view() {
        StoreView now = this.view;
        if (this.downloads.isEmpty()) {
            return now;
        }
        List<StoreEntry> plugins = new ArrayList<>(now.plugins());
        plugins.replaceAll(p -> {
            Download download = this.downloads.get(p.id());
            return download == null ? p : new StoreEntry(p.id(), p.title(), p.listing(), StoreEntry.State.DOWNLOADING, "",
                    download.progress, p.installed(), null, false, false, false);
        });
        return new StoreView(now.source(), List.copyOf(plugins));
    }

    /** Looks for a newer list, in the background. Offline, the last good one stays. */
    public void refresh() {
        this.refreshing = true;
        this.reload();
        this.host.refresh(() -> this.worker.execute(() -> {
            this.looked = true;
            this.load();
            this.refreshing = false;
        }));
    }

    /** A look for a newer list is on its way. */
    public boolean refreshing() {
        return this.refreshing;
    }

    /** The last look for a newer list got no answer. */
    public boolean offline() {
        return this.host.offline();
    }

    /** When the list was last checked online, in epoch milliseconds; 0 when it never was. */
    public long checkedAt() {
        return this.host.checkedAt();
    }

    /** The Minecraft version this is, as the list writes it. */
    public String minecraft() {
        return this.host.minecraft();
    }

    /** The switch of the plugin {@code id}, or null when the game doesn't run it (yet). Client thread. */
    public @Nullable StorePower power(String id) {
        return this.host.power(id);
    }

    /** Turns the plugin {@code id} on or off, as its switch in Jello Settings does. Client thread. */
    public void turn(String id, boolean on) {
        this.host.turn(id, on);
    }

    /** An action for {@code id} was asked for and isn't done. */
    public boolean busy(String id) {
        return this.downloads.containsKey(id) || this.removing.contains(id);
    }

    /** Stops the download of {@code id}; nothing of it stays. False when there is none, or it has already arrived. */
    public boolean cancel(String id) {
        Download download = this.downloads.get(id);
        if (download == null) {
            return false;
        }
        synchronized (download) {
            if (download.over) {
                return false;
            }
            download.cancelled = true;
            if (download.thread != null) {
                download.thread.interrupt();
            }
            return true;
        }
    }

    /** Reads the list in the cache and the mods folder again (the mode, the language or the data changed). */
    public void reload() {
        this.worker.execute(this::load);
    }

    /** Gets {@code id} from the list and puts it in the mods folder. Only on the player's click. */
    public CompletableFuture<Result> install(String id) {
        return this.get(id, () -> this.installNow(id));
    }

    /** Gets the newer version of {@code id}; it replaces the old one when the game has closed. Only on the player's click. */
    public CompletableFuture<Result> update(String id) {
        return this.get(id, () -> this.updateNow(id));
    }

    /** Takes {@code id} away, when the game has closed if it is loaded. Its settings and files in {@code jello/} stay. */
    public CompletableFuture<Result> remove(String id) {
        this.removing.add(id);
        return this.act(id, () -> this.removeNow(id), () -> this.removing.remove(id));
    }

    // =====================================================================================================
    // The actions, on the worker
    // =====================================================================================================

    private interface Action {
        String run() throws Refused, IOException;
    }

    /** An action that may download: only one at a time for a plugin. */
    private CompletableFuture<Result> get(String id, Action action) {
        if (this.downloads.putIfAbsent(id, new Download()) != null) {
            return CompletableFuture.completedFuture(new Result(false, JelloText.t("store.fail.busy", "It is already on its way.")));
        }
        return this.act(id, action, () -> this.downloads.remove(id));
    }

    /** {@code done} runs when the view shows how it ended. */
    private CompletableFuture<Result> act(String id, Action action, Runnable done) {
        CompletableFuture<Result> answer = new CompletableFuture<>();
        this.worker.execute(() -> {
            Result result;
            boolean failed = true;
            try {
                this.failures.remove(id);
                this.load();
                result = new Result(true, action.run());
                PluginManager.LOGGER.info("Plugin store: {}", result.message);
            } catch (Refused e) {
                result = new Result(false, e.getMessage());
                failed = e.failure;
            } catch (FileAlreadyExistsException e) {
                result = new Result(false, JelloText.t("store.fail.taken", "Your mods folder already has a file named {0}.", e.getFile()));
            } catch (IOException | RuntimeException e) {
                PluginManager.LOGGER.warn("Plugin store: {} failed", forLog(id), e);
                result = new Result(false, JelloText.t("store.fail.folder", "Couldn't change the mods folder. The log says why."));
            }
            if (!result.ok && failed && this.view.plugin(id) != null) {
                this.failures.put(id, result.message);
            }
            this.load();
            done.run();
            answer.complete(result);
        });
        return answer;
    }

    private String installNow(String id) throws Refused, IOException {
        StoreListing listing = this.listing(id);
        StoreFolder.Look look = this.folder().look();
        StoreFolder.Pending pending = look.pending(id);
        if (pending != null && pending.next() == null) {
            this.folder().cancel(id);
            return JelloText.t("store.done.kept", "{0} stays installed.", listing.title());
        }
        this.refuseOthers(look, id);
        if (look.owned(id) != null) {
            throw new Refused(JelloText.t("store.fail.installed", "{0} is already installed.", listing.title()));
        }
        if (this.host.loadedVersion(id) != null) {
            throw new Refused(JelloText.t("store.fail.elsewhere", "{0} is already running from somewhere else.", listing.title()));
        }
        this.folder().add(listing, this.download(listing));
        return JelloText.t("store.done.installed", "Got {0} {1}. Restart Minecraft to start it.", listing.title(), listing.version());
    }

    private String updateNow(String id) throws Refused, IOException {
        StoreListing listing = this.listing(id);
        StoreFolder.Look look = this.folder().look();
        this.refuseOthers(look, id);
        StoreFolder.Owned owned = look.owned(id);
        if (owned == null) {
            throw new Refused(JelloText.t("store.fail.notInstalled", "{0} is not installed.", listing.title()));
        }
        StoreFolder.Pending pending = look.pending(id);
        String have = pending != null && pending.next() != null ? pending.next().version() : owned.version();
        if (!StoreCatalogue.newer(listing.version(), have)) {
            throw new Refused(JelloText.t("store.fail.newest", "{0} {1} is the newest version.", listing.title(), have));
        }
        if (look.jar(id, j -> j.ours() && j.disabled()) != null) {
            throw new Refused(JelloText.t("store.fail.off", "{0} is turned off in the launcher. Turn it on under Mods first.", listing.title()));
        }
        return this.folder().replace(listing, this.download(listing))
                ? JelloText.t("store.done.updatedNow", "Updated {0} to {1}. Restart Minecraft to start it.", listing.title(), listing.version())
                : JelloText.t("store.done.updated", "Got {0} {1}. Restart Minecraft to finish the update.", listing.title(), listing.version());
    }

    private String removeNow(String id) throws Refused, IOException {
        StoreFolder.Look look = this.folder().look();
        StoreFolder.Owned owned = look.owned(id);
        if (owned == null || look.jar(id, StoreFolder.Jar::launcher) != null) {
            this.refuseOthers(look, id);
            throw new Refused(JelloText.t("store.fail.notInstalled", "{0} is not installed.", forLog(id)));
        }
        StoreFolder.Pending pending = look.pending(id);
        if (pending != null && pending.next() == null) {
            return JelloText.t("store.done.removing", "{0} goes when Minecraft closes.", owned.title());
        }
        return this.folder().remove(id) ? JelloText.t("store.done.removed", "Removed {0}.", owned.title())
                : JelloText.t("store.done.removing", "{0} goes when Minecraft closes.", owned.title());
    }

    /** The listing to get, when it runs here. */
    private StoreListing listing(String id) throws Refused {
        StoreListing listing = this.catalogue.pick(id, this.host.minecraft(), this::incompatible);
        if (listing == null) {
            throw new Refused(!this.haveCatalogue ? JelloText.t("store.fail.noList", "The store's list isn't here yet. Check your internet connection.")
                    : JelloText.t("store.fail.unknown", "The store has no plugin called {0}.", forLog(id)));
        }
        String reason = this.incompatible(listing);
        if (reason != null) {
            throw new Refused(reason);
        }
        return listing;
    }

    /** A copy somebody else looks after is never replaced, doubled or taken away. */
    private void refuseOthers(StoreFolder.Look look, String id) throws Refused {
        if (look.jar(id, StoreFolder.Jar::launcher) != null) {
            throw new Refused(byLauncher());
        }
        StoreFolder.Jar own = look.jar(id, j -> !j.ours());
        if (own != null) {
            throw new Refused(byPlayer(own.file()));
        }
    }

    private static String byLauncher() {
        return JelloText.t("store.by.launcher", "The launcher looks after this one. Change it there, under Mods.");
    }

    private static String byPlayer(String file) {
        return JelloText.t("store.by.player", "You added this one yourself ({0}).", file);
    }

    /** The jar of {@code listing}: exactly its size and SHA-256, and really that plugin. */
    private byte[] download(StoreListing listing) throws Refused {
        Download download = this.downloads.get(listing.id());
        synchronized (download) {
            if (download.cancelled) {
                throw cancelled(listing);
            }
            download.thread = Thread.currentThread();
        }
        byte[] jar;
        try {
            jar = this.fetcher.get(listing.url(), listing.size(), fraction -> {
                if (download.cancelled) {
                    throw new CancellationException();
                }
                download.progress = Math.min(1, fraction);
            });
        } catch (IOException | RuntimeException e) {
            if (download.cancelled) {
                throw cancelled(listing);
            }
            PluginManager.LOGGER.warn("Plugin store: couldn't download {} ({})", listing.file(), e.toString());
            throw new Refused(JelloText.t("store.fail.download", "Couldn't download {0}. Try again later.", listing.title()), true);
        } finally {
            synchronized (download) {
                download.thread = null;
                download.over = true;
                Thread.interrupted(); // a cancel that came as it ended must not stop the next action
            }
        }
        if (download.cancelled) {
            throw cancelled(listing);
        }
        if (jar.length != listing.size() || !StoreSwap.sha256(jar).equals(listing.sha256())) {
            PluginManager.LOGGER.warn("Plugin store: {} is not the file in the list ({} bytes)", listing.file(), jar.length);
            throw new Refused(JelloText.t("store.fail.different", "The download isn't the file Jello checked, so it wasn't used."), true);
        }
        StoreFolder.Metadata says = StoreFolder.metadata(jar);
        if (says == null || !says.plugin() || !says.id().equals(listing.id()) || !says.version().equals(listing.version())) {
            PluginManager.LOGGER.warn("Plugin store: {} says it is {}", listing.file(), says);
            throw new Refused(JelloText.t("store.fail.other", "The download isn't {0} {1}, so it wasn't used.", listing.title(), listing.version()), true);
        }
        return jar;
    }

    /** The player stopped it: not a failure. */
    private static Refused cancelled(StoreListing listing) {
        return new Refused(JelloText.t("store.cancelled", "Stopped getting {0}.", listing.title()));
    }

    /** Why {@code listing} can't run here, or null. */
    private @Nullable String incompatible(StoreListing listing) {
        if (!listing.minecraft().equals(this.host.minecraft())) {
            return JelloText.t("store.incompatible.minecraft", "For Minecraft {0}; this is {1}.", listing.minecraft(), this.host.minecraft());
        }
        String api = PluginManager.checkCompatible(new PluginInfo(listing.id(), listing.title(), listing.version(), "", List.of(),
                listing.pluginApi(), false, false, null, null, null, null));
        if (api != null) {
            return api;
        }
        if (!JelloData.atLeast(this.host.jello(), listing.jelloMin())) {
            return JelloText.t("plugin.incompatible.minJello", "Needs Jello {0} or newer; this is Jello {1}.", listing.jelloMin(), this.host.jello());
        }
        if (this.host.legit() && !listing.legitSafe()) {
            return JelloText.t("store.incompatible.legit", "Not for Jello Legit.");
        }
        return null;
    }

    // =====================================================================================================
    // The view, on the worker
    // =====================================================================================================

    private StoreFolder folder() {
        if (this.folder == null) {
            this.folder = new StoreFolder(this.host.modsFolder(), this.host::isLoaded);
        }
        return this.folder;
    }

    private void load() {
        try {
            byte[] bytes = this.host.catalogue();
            StoreCatalogue fresh = bytes == null ? null : StoreCatalogue.parse(bytes);
            if (fresh != null) {
                this.catalogue = fresh;
                this.haveCatalogue = true;
            }
            StoreFolder.Look look = this.folder().look();
            List<StoreEntry> entries = new ArrayList<>();
            for (String id : this.catalogue.ids()) {
                entries.add(this.entry(id, this.catalogue.pick(id, this.host.minecraft(), this::incompatible), look));
            }
            for (StoreFolder.Owned owned : look.owned()) {
                if (!this.catalogue.ids().contains(owned.id())) {
                    entries.add(this.entry(owned.id(), null, look));
                }
            }
            StoreView.Source source = this.haveCatalogue ? this.host.offline() ? StoreView.Source.OFFLINE : StoreView.Source.READY
                    : this.looked || this.host.offline() ? StoreView.Source.NONE : StoreView.Source.LOADING;
            this.view = new StoreView(source, List.copyOf(entries));
        } catch (IOException | RuntimeException e) {
            PluginManager.LOGGER.warn("Plugin store: couldn't look at the mods folder", e);
        }
    }

    private StoreEntry entry(String id, @Nullable StoreListing listing, StoreFolder.Look look) {
        StoreFolder.Owned owned = look.owned(id);
        String title = listing != null ? listing.title() : owned.title();
        String loaded = this.host.loadedVersion(id);
        StoreFolder.Jar other = look.jar(id, StoreFolder.Jar::launcher);
        String whose = other != null ? byLauncher() : null;
        if (other == null && (other = look.jar(id, j -> !j.ours())) != null) {
            whose = byPlayer(other.file());
        }
        if (other != null) {
            return new StoreEntry(id, title, listing, StoreEntry.State.INSTALLED, whose, 0, other.version(), null, false, false, false);
        }

        String failure = this.failures.get(id);
        StoreFolder.Pending pending = look.pending(id);
        if (owned == null) {
            if (loaded != null) {
                // Its jar was deleted while it runs, or it is not from the mods folder at all.
                return new StoreEntry(id, title, listing, StoreEntry.State.INSTALLED, "", 0, loaded, null, false, false, false);
            }
            String reason = this.incompatible(listing);
            if (reason != null) {
                return new StoreEntry(id, title, listing, StoreEntry.State.NOT_COMPATIBLE, reason, 0, null, null, false, false, false);
            }
            return new StoreEntry(id, title, listing, failure != null ? StoreEntry.State.FAILED : StoreEntry.State.AVAILABLE,
                    failure != null ? failure : "", 0, null, null, true, false, false);
        }

        boolean newer = listing != null && this.incompatible(listing) == null
                && StoreCatalogue.newer(listing.version(), pending != null && pending.next() != null ? pending.next().version() : owned.version());
        boolean off = look.jar(id, j -> j.ours() && j.disabled()) != null;
        if (pending != null && pending.next() == null) {
            return new StoreEntry(id, title, listing, StoreEntry.State.WAITING_FOR_RESTART,
                    JelloText.t("store.wait.remove", "Goes when Minecraft closes."), 0, owned.version(), StoreEntry.Waiting.REMOVE,
                    listing != null && this.incompatible(listing) == null, false, false);
        }
        if (failure != null) {
            return new StoreEntry(id, title, listing, StoreEntry.State.FAILED, failure, 0, owned.version(), null, false, newer && !off, true);
        }
        if (pending != null) {
            return new StoreEntry(id, title, listing, StoreEntry.State.WAITING_FOR_RESTART,
                    JelloText.t("store.wait.update", "Restart Minecraft to finish the update to {0}.", pending.next().version()), 0, owned.version(),
                    StoreEntry.Waiting.UPDATE, false, newer, true);
        }
        if (off) {
            return new StoreEntry(id, title, listing, StoreEntry.State.INSTALLED, JelloText.t("store.off", "Turned off in the launcher, under Mods."),
                    0, owned.version(), null, false, false, true);
        }
        if (!this.folder().inUse(owned.file())) {
            return new StoreEntry(id, title, listing, StoreEntry.State.WAITING_FOR_RESTART, JelloText.t("store.wait.start", "Restart Minecraft to start it."),
                    0, owned.version(), StoreEntry.Waiting.START, false, newer, true);
        }
        return new StoreEntry(id, title, listing, newer ? StoreEntry.State.UPDATE_READY : StoreEntry.State.INSTALLED,
                listing == null && this.haveCatalogue ? JelloText.t("store.gone", "No longer in the store.") : "", 0, owned.version(), null, false, newer, true);
    }

    /** As the game closes. */
    private void finishAfterGame() {
        try {
            new StoreFolder(this.host.modsFolder(), jar -> true).finishAfter(ProcessHandle.current().pid());
        } catch (IOException | RuntimeException e) {
            PluginManager.LOGGER.warn("Plugin store: the waiting changes stay for the next time the game closes ({})", e.toString());
        }
    }

    /** What a player typed or a list said, short and on one line. */
    static String forLog(String text) {
        String line = text.replaceAll("[\\p{Cntrl}\u00A7]", "");
        return line.length() > 60 ? line.substring(0, 60) : line;
    }
}

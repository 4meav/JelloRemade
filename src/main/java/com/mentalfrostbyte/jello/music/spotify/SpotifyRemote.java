package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Queue;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import com.mentalfrostbyte.jello.music.spotify.vault.TokenVault;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Jello as a Spotify Connect remote: Spotify keeps playing in the Spotify app (this PC, a phone, a speaker) and Jello
 * shows and controls it through the Web API. Nothing Spotify plays ever goes through Jello.
 *
 * <p>All calls run on one daemon thread, "Jello Spotify"; the game reads the latest answers ({@link #playback()},
 * {@link #devices()}, ...) from volatile fields and never waits. Commands update what the screens show at once and
 * are checked by an extra poll {@value PollPolicy#AFTER_COMMAND_MS} ms later. Polling follows {@link PollPolicy}: it
 * stops when nothing shows Spotify, and nothing at all runs while {@link #enabled} says no (the Spotify switch is off,
 * or the client is in No Addons).
 *
 * <p>No Minecraft classes here: the client's glue ({@code SpotifyHub}) supplies the browser opener, the toasts and the
 * switch, so this class is tested against a local stand-in server.
 */
public final class SpotifyRemote {
    private static final Logger LOGGER = LogManager.getLogger("Jello Spotify");
    static final long TICK_MS = 250;
    static final long SIGN_IN_TIMEOUT_MS = 5 * 60_000L;
    static final long QUEUE_REFRESH_MS = 15_000;
    static final long BUSY_DEFAULT_MS = 30_000;
    static final long QUOTA_DEFAULT_MS = 60_000;
    static final long NOTICE_REPEAT_MS = 5_000;

    public enum State {
        /** No Client ID yet: the Music page shows "Set up". */
        NEEDS_SETUP,
        /** A Client ID but no sign-in (never signed in, disconnected, or Spotify ended it). */
        SIGNED_OUT,
        SIGNING_IN,
        READY,
        /** The last command found no active Spotify device. */
        NO_DEVICE,
        /** Burst limit: waiting {@link #until()}. */
        BUSY,
        /** The app's quota is used: no calls until {@link #until()}. */
        QUOTA,
        /** Spotify can't be reached; retrying with back-off. The last answer stays, greyed out. */
        OFFLINE
    }

    /** Where Spotify is drawn; each marks itself every frame it shows ({@link #seen}). */
    public enum Surface {
        /** Now Playing, or the Click GUI music panel: poll every second. */
        FULL,
        /** HUD corner or status pill: poll at the player's setting. */
        HUD,
        /** The Up Next list: fetch the queue too. */
        UP_NEXT
    }

    /** What the player should hear about, as a toast. */
    public enum Notice {
        NOW_PLAYING, NO_DEVICE, PREMIUM, RESTRICTED, BUSY, QUOTA, SIGNED_OUT, LIKED, UNLIKED
    }

    public interface Listener {
        /** {@code track}: the song it is about (Now Playing, Liked), else null; {@code seconds}: the wait for BUSY/QUOTA. */
        void notice(Notice notice, Track track, long seconds);
    }

    // ---- wiring ----
    private final SpotifyConfig config;
    private final TokenVault vault;
    private final SpotifyAuth auth;
    private final Function<SpotifyTokens, SpotifyWebApi> apiFactory;
    private final LongSupplier clock;
    private final BooleanSupplier enabled;
    private final ScheduledExecutorService exec;
    private volatile Listener listener = (n, t, s) -> { };
    private volatile Consumer<String> opener = url -> { };

    // ---- the API thread's own ----
    private SpotifyTokens tokens;
    private SpotifyWebApi api;
    private long lastPoll;
    private long forcedPollAt;
    private long backoffUntil;
    private int failures;
    private long queueAt;
    private String queueFor = "";
    private String likedFor = "";
    private String lastTrackId = "";
    private long pausedSince;
    private long idleSince;
    private final java.util.Map<Notice, Long> noticed = new java.util.EnumMap<>(Notice.class);

    // ---- read by the game ----
    private volatile State state;
    private volatile long until;
    private volatile Playback playback = Playback.EMPTY;
    private volatile List<Device> devices = List.of();
    private volatile Queue queue = new Queue(null, List.of());
    private volatile Boolean liked;
    private volatile boolean viewOnly;
    private volatile boolean premiumNoticed;
    private volatile SignIn signIn;
    private volatile long fullSeen;
    private volatile long hudSeen;
    private volatile long upNextSeen;
    private volatile long unfocusedAt;
    private volatile boolean running;
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public SpotifyRemote(SpotifyConfig config, TokenVault vault, SpotifyEndpoints endpoints, HttpClient http, LongSupplier clock,
                         BooleanSupplier enabled) {
        this(config, vault, new SpotifyAuth(endpoints, http, clock),
                t -> new HttpSpotifyWebApi(endpoints, t, http, Thread::sleep, clock), clock, enabled);
    }

    /** Full control over the parts (tests, captures). */
    public SpotifyRemote(SpotifyConfig config, TokenVault vault, SpotifyAuth auth, Function<SpotifyTokens, SpotifyWebApi> apiFactory,
                         LongSupplier clock, BooleanSupplier enabled) {
        this.config = config;
        this.vault = vault;
        this.auth = auth;
        this.apiFactory = apiFactory;
        this.clock = clock;
        this.enabled = enabled;
        this.exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Jello Spotify");
            t.setDaemon(true);
            return t;
        });
        this.useClient(config.clientId());
    }

    public void setListener(Listener listener) {
        this.listener = listener == null ? (n, t, s) -> { } : listener;
    }

    /** Opens a web page (the sign-in page) in the system browser. */
    public void setOpener(Consumer<String> opener) {
        this.opener = opener == null ? url -> { } : opener;
    }

    public SpotifyConfig config() {
        return this.config;
    }

    public TokenVault vault() {
        return this.vault;
    }

    /** Starts the poll loop. Nothing is called while {@link #enabled} is false, nor while nothing shows Spotify. */
    public synchronized void start() {
        if (!this.running) {
            this.running = true;
            this.exec.scheduleWithFixedDelay(this::tickSafely, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** Stops the thread for good (client exit). */
    public void shutdown() {
        this.running = false;
        SignIn s = this.signIn;
        if (s != null) {
            s.cancel();
        }
        this.exec.shutdownNow();
    }

    private void useClient(String clientId) {
        if (clientId == null || clientId.isEmpty()) {
            this.tokens = null;
            this.api = null;
            this.state = State.NEEDS_SETUP;
            return;
        }
        this.tokens = new SpotifyTokens(clientId, this.vault, this.auth, this.clock);
        this.api = this.apiFactory.apply(this.tokens);
        this.state = this.tokens.signedIn() ? State.READY : State.SIGNED_OUT;
    }

    // ---- what the game reads ----

    public State state() {
        return this.state;
    }

    /** End of a {@link State#BUSY} or {@link State#QUOTA} wait (local clock, ms). */
    public long until() {
        return this.until;
    }

    /** True when signed in (whatever the last call said). */
    public boolean connected() {
        State s = this.state;
        return s != State.NEEDS_SETUP && s != State.SIGNED_OUT && s != State.SIGNING_IN;
    }

    public Playback playback() {
        return this.playback;
    }

    public List<Device> devices() {
        return this.devices;
    }

    public Queue queue() {
        return this.queue;
    }

    /** Whether the current song is in Liked Songs; null until known. */
    public Boolean liked() {
        return this.liked;
    }

    /** Spotify answered "Premium required": Jello shows what is playing and offers no controls. */
    public boolean viewOnly() {
        return this.viewOnly;
    }

    /** True when the controls can be used: signed in, not view-only, and the device takes commands. */
    public boolean canControl() {
        Device d = this.playback.device();
        return this.connected() && !this.viewOnly && (d == null || !d.restricted());
    }

    /** True while the named command is on its way (its button waits). */
    public boolean busy(String command) {
        return this.inFlight.contains(command);
    }

    public String account() {
        return this.config.account();
    }

    public String clientId() {
        return this.config.clientId();
    }

    public SignIn signIn() {
        return this.signIn;
    }

    /** True when the last answer is stale (offline, or waiting out a limit): surfaces grey it out. */
    public boolean stale() {
        State s = this.state;
        return s == State.OFFLINE || s == State.QUOTA || s == State.BUSY;
    }

    // ---- visibility ----

    /** A surface drew Spotify this frame. */
    public void seen(Surface surface) {
        long now = this.clock.getAsLong();
        switch (surface) {
            case FULL -> this.fullSeen = now;
            case HUD -> this.hudSeen = now;
            case UP_NEXT -> {
                this.upNextSeen = now;
                this.fullSeen = now;
            }
        }
    }

    /** The game window came to the front or went to the background. */
    public void focus(boolean focused) {
        if (focused) {
            this.unfocusedAt = 0;
        } else if (this.unfocusedAt == 0) {
            this.unfocusedAt = this.clock.getAsLong();
        }
    }

    // ---- the poll loop (API thread) ----

    private void tickSafely() {
        try {
            this.tick();
        } catch (RuntimeException e) {
            LOGGER.warn("Spotify poll failed: {}", e.getClass().getSimpleName());
        }
    }

    void tick() {
        if (!this.enabled.getAsBoolean() || this.api == null || !this.connected()) {
            return;
        }
        long now = this.clock.getAsLong();
        if ((this.state == State.BUSY || this.state == State.QUOTA) && now < this.until) {
            return;
        }
        if (now < this.backoffUntil) {
            return;
        }
        boolean forced = this.forcedPollAt > 0 && now >= this.forcedPollAt;
        long interval = PollPolicy.interval(now, this.fullSeen, this.hudSeen, this.config.pollSeconds(), this.pausedSince, this.idleSince,
                this.unfocusedAt);
        if (!forced && (interval < 0 || now - this.lastPoll < interval)) {
            return;
        }
        this.forcedPollAt = 0;
        this.poll(now);
    }

    private void poll(long now) {
        this.lastPoll = now;
        Playback p;
        try {
            p = this.api.playback();
        } catch (SpotifyError e) {
            this.handle(e, false);
            return;
        }
        this.failures = 0;
        this.backoffUntil = 0;
        if (this.state != State.SIGNING_IN) {
            this.state = State.READY;
        }
        this.playback = p;
        String id = p.hasTrack() ? p.track().uri() : "";
        boolean changed = !id.equals(this.lastTrackId);
        if (changed) {
            this.lastTrackId = id;
            this.liked = null;
            if (p.hasTrack()) {
                this.listener.notice(Notice.NOW_PLAYING, p.track(), 0);
            }
        }
        this.idleSince = p.hasTrack() ? 0 : (this.idleSince == 0 ? now : this.idleSince);
        this.pausedSince = p.playing() || !p.hasTrack() ? 0 : (this.pausedSince == 0 ? now : this.pausedSince);
        if (!p.hasTrack()) {
            this.queue = new Queue(null, List.of());
            return;
        }
        boolean full = now - this.fullSeen < PollPolicy.SEEN_MS;
        if (full && !id.equals(this.likedFor)) {
            try {
                List<Boolean> in = this.api.inLibrary(List.of(id));
                this.liked = !in.isEmpty() && in.get(0);
                this.likedFor = id;
            } catch (SpotifyError e) {
                this.likedFor = id; // don't ask again for this song; the + shows unknown
            }
        }
        boolean upNext = now - this.upNextSeen < PollPolicy.SEEN_MS;
        if (upNext && (!id.equals(this.queueFor) || now - this.queueAt > QUEUE_REFRESH_MS)) {
            try {
                this.queue = this.api.queue();
                this.queueFor = id;
                this.queueAt = now;
            } catch (SpotifyError e) {
                this.queueAt = now;
            }
        }
    }

    /** Sorts a failed call into a state and maybe a toast. Runs on the API thread. */
    private void handle(SpotifyError e, boolean command) {
        long now = this.clock.getAsLong();
        LOGGER.info("Spotify: {}", e.kind() + (e.status() > 0 ? " " + e.status() : ""));
        switch (e.kind()) {
            case SIGNED_OUT, BAD_APP -> {
                if (this.tokens != null) {
                    this.tokens.forget();
                }
                this.clearData();
                this.state = State.SIGNED_OUT;
                this.once(Notice.SIGNED_OUT, null, 0);
            }
            case PREMIUM_REQUIRED -> {
                this.viewOnly = true;
                SignIn s = this.signIn;
                if (s != null && s.step == SignIn.Step.CONNECTED) {
                    s.step = SignIn.Step.PREMIUM;
                }
                if (!this.premiumNoticed) {
                    this.premiumNoticed = true;
                    this.listener.notice(Notice.PREMIUM, null, 0);
                }
            }
            case RESTRICTED -> this.repeatable(Notice.RESTRICTED, now);
            case NO_DEVICE -> {
                this.state = State.NO_DEVICE;
                if (command) {
                    this.repeatable(Notice.NO_DEVICE, now);
                }
            }
            case BUSY -> {
                long wait = e.retryAfterMs() > 0 ? e.retryAfterMs() : BUSY_DEFAULT_MS;
                this.until = now + wait;
                if (this.state != State.BUSY) {
                    this.listener.notice(Notice.BUSY, null, (wait + 999) / 1000);
                }
                this.state = State.BUSY;
            }
            case QUOTA -> {
                long wait = e.retryAfterMs() > 0 ? e.retryAfterMs() : QUOTA_DEFAULT_MS;
                this.until = now + wait;
                if (this.state != State.QUOTA) {
                    this.listener.notice(Notice.QUOTA, null, (wait + 999) / 1000);
                }
                this.state = State.QUOTA;
            }
            case OFFLINE -> {
                this.failures++;
                this.backoffUntil = now + PollPolicy.backoff(this.failures);
                if (!command) {
                    this.state = State.OFFLINE;
                }
            }
            case REFUSED -> {
                // NO_NEXT_TRACK, ALREADY_PAUSED, ...: the next poll puts the screens right
            }
        }
        if (command) {
            this.forcedPollAt = now + PollPolicy.AFTER_COMMAND_MS;
        }
    }

    private void once(Notice notice, Track track, long seconds) {
        if (!this.noticed.containsKey(notice)) {
            this.noticed.put(notice, this.clock.getAsLong());
            this.listener.notice(notice, track, seconds);
        }
    }

    private void repeatable(Notice notice, long now) {
        Long last = this.noticed.get(notice);
        if (last == null || now - last > NOTICE_REPEAT_MS) {
            this.noticed.put(notice, now);
            this.listener.notice(notice, null, 0);
        }
    }

    private void clearData() {
        this.playback = Playback.EMPTY;
        this.devices = List.of();
        this.queue = new Queue(null, List.of());
        this.liked = null;
        this.likedFor = "";
        this.queueFor = "";
        this.lastTrackId = "";
        this.viewOnly = false;
        this.premiumNoticed = false;
    }

    // ---- commands (any thread; they run on the API thread) ----

    /** Runs {@code call} on the API thread, then polls ~400 ms later. False when it can't run now. */
    private boolean command(String name, SpotifyCall call) {
        if (!this.canControl() || !this.enabled.getAsBoolean() || !this.inFlight.add(name)) {
            return false;
        }
        this.exec.execute(() -> {
            try {
                if (this.api != null) {
                    call.run(this.api);
                    this.noticed.remove(Notice.NO_DEVICE);
                    if (this.state == State.NO_DEVICE) {
                        this.state = State.READY;
                    }
                    this.forcedPollAt = this.clock.getAsLong() + PollPolicy.AFTER_COMMAND_MS;
                }
            } catch (SpotifyError e) {
                this.handle(e, true);
            } catch (RuntimeException e) {
                LOGGER.warn("Spotify command failed: {}", e.getClass().getSimpleName());
            } finally {
                this.inFlight.remove(name);
            }
        });
        return true;
    }

    @FunctionalInterface
    interface SpotifyCall {
        void run(SpotifyWebApi api) throws SpotifyError;
    }

    public void setPlaying(boolean play) {
        long now = this.clock.getAsLong();
        Playback before = this.playback;
        if (this.command("play", play ? a -> a.play(null) : SpotifyWebApi::pause) && before.hasTrack()) {
            this.playback = before.withPlaying(play, now);
        }
    }

    public void next() {
        this.command("next", SpotifyWebApi::next);
    }

    public void previous() {
        this.command("previous", SpotifyWebApi::previous);
    }

    public void seek(long positionMs) {
        long now = this.clock.getAsLong();
        Playback before = this.playback;
        if (!before.disallows().seek() && this.command("seek", a -> a.seek(positionMs))) {
            this.playback = before.withProgress(positionMs, now);
        }
    }

    public void setVolume(int percent) {
        int v = Math.max(0, Math.min(100, percent));
        Playback before = this.playback;
        Device d = before.device();
        if (d != null && !d.supportsVolume()) {
            return;
        }
        this.playback = before.withVolume(v); // shown at once; the call goes when the last one is done
        this.pendingVolume = v;
        this.command("volume", a -> {
            int sent = -1;
            while (this.pendingVolume != sent) {
                sent = this.pendingVolume;
                a.volume(sent);
            }
        });
    }

    private volatile int pendingVolume = -1;

    public void setShuffle(boolean on) {
        Playback before = this.playback;
        if (!before.disallows().shuffle() && this.command("shuffle", a -> a.shuffle(on))) {
            this.playback = before.withShuffle(on);
        }
    }

    public void setRepeat(Repeat mode) {
        Playback before = this.playback;
        if (!before.disallows().repeat() && this.command("repeat", a -> a.repeat(mode))) {
            this.playback = before.withRepeat(mode);
        }
    }

    /** Moves playback to another device ("Play on"). */
    public void transfer(String deviceId) {
        boolean playing = this.playback.playing();
        if (this.command("transfer", a -> a.transfer(deviceId, playing))) {
            List<Device> moved = new ArrayList<>();
            for (Device d : this.devices) {
                moved.add(new Device(d.id(), d.name(), d.type(), d.id().equals(deviceId), d.restricted(), d.supportsVolume(), d.volumePercent()));
            }
            this.devices = moved;
        }
    }

    /** Plays a playlist or album, from {@code offsetUri} if given. */
    public void playContext(String contextUri, String offsetUri) {
        this.command("playContext", a -> a.playContext(contextUri, offsetUri, null));
    }

    /** Plays these songs (search results, recently played). */
    public void playTracks(List<String> uris) {
        this.command("playTracks", a -> a.playTracks(uris, null));
    }

    public void addToQueue(String uri) {
        this.command("queue:" + uri, a -> a.addToQueue(uri));
    }

    /** Pauses Spotify if it is playing (switching to Jello Music: one source plays at a time). */
    public void pauseIfPlaying() {
        if (this.playback.playing()) {
            this.setPlaying(false);
        }
    }

    /**
     * Adds a song to Liked Songs or takes it out (the "+" like). Allowed in view-only too: it changes the library,
     * not playback.
     */
    public void setLiked(Track track, boolean saved) {
        if (track == null || !this.connected() || !this.enabled.getAsBoolean() || !this.inFlight.add("like:" + track.uri())) {
            return;
        }
        Playback p = this.playback;
        boolean current = p.hasTrack() && p.track().uri().equals(track.uri());
        Boolean before = this.liked;
        if (current) {
            this.liked = saved;
        }
        this.exec.execute(() -> {
            try {
                this.api.setInLibrary(List.of(track.uri()), saved);
                this.listener.notice(saved ? Notice.LIKED : Notice.UNLIKED, track, 0);
            } catch (SpotifyError e) {
                if (current) {
                    this.liked = before;
                }
                this.handle(e, true);
            } finally {
                this.inFlight.remove("like:" + track.uri());
            }
        });
    }

    /** Asks for the device list again ("Refresh"). */
    public void refreshDevices() {
        if (!this.connected() || !this.enabled.getAsBoolean() || !this.inFlight.add("devices")) {
            return;
        }
        this.exec.execute(() -> {
            try {
                this.devices = this.api.devices();
            } catch (SpotifyError e) {
                this.handle(e, false);
            } finally {
                this.inFlight.remove("devices");
            }
        });
    }

    /** Runs a read on the API thread (the library's lists); {@code done} gets the answer or the error there. */
    public <T> void read(String name, SpotifyRead<T> call, Consumer<T> done, Consumer<SpotifyError> failed) {
        if (!this.connected() || !this.enabled.getAsBoolean() || !this.inFlight.add("read:" + name)) {
            return;
        }
        this.exec.execute(() -> {
            try {
                done.accept(call.read(this.api));
            } catch (SpotifyError e) {
                this.handle(e, false);
                failed.accept(e);
            } catch (RuntimeException e) {
                failed.accept(new SpotifyError(SpotifyError.Kind.REFUSED, e.getClass().getSimpleName()));
            } finally {
                this.inFlight.remove("read:" + name);
            }
        });
    }

    @FunctionalInterface
    public interface SpotifyRead<T> {
        T read(SpotifyWebApi api) throws SpotifyError;
    }

    // ---- sign-in and disconnect ----

    /**
     * Starts signing in with the player's own app: listens on 127.0.0.1, opens Spotify's page in the browser, then
     * trades the code for tokens. The returned {@link SignIn} is what the connect sheet shows.
     */
    public SignIn beginSignIn(String clientId) {
        SignIn old = this.signIn;
        if (old != null) {
            old.cancel();
        }
        String id = ClientIds.clean(clientId);
        this.config.setClientId(id);
        String verifier = Pkce.verifier();
        String state = Pkce.state();
        LoopbackReceiver receiver;
        try {
            receiver = LoopbackReceiver.start(SpotifyEndpoints.PREFERRED_PORT, state, SIGN_IN_TIMEOUT_MS);
        } catch (IOException e) {
            SignIn failed = new SignIn(id, null, "");
            failed.fail(SignIn.Failure.OTHER, "Jello couldn't listen on 127.0.0.1");
            this.signIn = failed;
            return failed;
        }
        String url = this.auth.authorizeUrl(id, receiver.redirectUri(), Pkce.challenge(verifier), state);
        SignIn s = new SignIn(id, receiver, url);
        this.signIn = s;
        this.exec.execute(() -> {
            this.useClient(id);
            this.clearData();
            this.state = State.SIGNING_IN;
        });
        receiver.result().thenAccept(result -> this.exec.execute(() -> this.finishSignIn(s, result, verifier)));
        this.opener.accept(url);
        return s;
    }

    private void finishSignIn(SignIn s, LoopbackReceiver.Result result, String verifier) {
        if (s.cancelled) {
            if (this.signIn == s) {
                this.state = this.tokens != null && this.tokens.signedIn() ? State.READY : State.SIGNED_OUT;
            }
            return;
        }
        if (result.timedOut()) {
            this.failSignIn(s, SignIn.Failure.TIMEOUT, "");
            return;
        }
        if (result.error() != null) {
            this.failSignIn(s, "access_denied".equals(result.error()) ? SignIn.Failure.DENIED : SignIn.Failure.OTHER, result.error());
            return;
        }
        if (!result.stateMatched()) {
            this.failSignIn(s, SignIn.Failure.OTHER, "the answer didn't match this sign-in");
            return;
        }
        try {
            SpotifyAuth.Tokens t = this.auth.exchange(s.clientId, result.code(), s.receiver.redirectUri(), verifier);
            this.tokens.accept(t);
        } catch (SpotifyError e) {
            String said = e.reason();
            SignIn.Failure f = switch (e.kind()) {
                case BAD_APP -> said.toLowerCase(java.util.Locale.ROOT).contains("redirect") ? SignIn.Failure.REDIRECT : SignIn.Failure.CLIENT;
                case OFFLINE, BUSY -> SignIn.Failure.OFFLINE;
                default -> SignIn.Failure.OTHER;
            };
            this.failSignIn(s, f, said);
            return;
        }
        String name = "";
        try {
            name = this.api.displayName();
        } catch (SpotifyError e) {
            if (e.kind() == SpotifyError.Kind.BAD_APP || e.status() == 403) {
                this.tokens.forget();
                this.failSignIn(s, SignIn.Failure.NOT_ON_LIST, e.reason());
                return;
            }
            // the name is only for "Connected as"; carry on without it
        }
        try {
            this.devices = this.api.devices();
        } catch (SpotifyError ignored) {
            // the device line just stays empty
        }
        this.config.setAccount(name);
        this.viewOnly = false;
        this.premiumNoticed = false;
        this.noticed.clear();
        this.state = State.READY;
        this.forcedPollAt = this.clock.getAsLong();
        s.step = SignIn.Step.CONNECTED;
    }

    private void failSignIn(SignIn s, SignIn.Failure failure, String said) {
        s.fail(failure, said);
        if (this.signIn == s) {
            this.state = this.tokens != null && this.tokens.signedIn() ? State.READY : State.SIGNED_OUT;
        }
    }

    /**
     * Captures only: shows a sign-in at {@code step} (and {@code failure}) without listening or calling Spotify, as the
     * connect sheet's boards draw it.
     */
    public SignIn showSignIn(SignIn.Step step, SignIn.Failure failure, String said) {
        SignIn s = new SignIn(this.config.clientId(), null, "");
        s.demoSeconds = 272;
        if (step == SignIn.Step.FAILED) {
            s.fail(failure, said);
        } else {
            s.step = step;
        }
        this.signIn = s;
        return s;
    }

    /** "Show what's playing only": the player accepts view-only after the Premium answer. */
    public void acceptViewOnly() {
        this.viewOnly = true;
        this.premiumNoticed = true;
    }

    /** Forgets the sign-in and everything Jello read from Spotify, at once. The Client ID stays. */
    public void disconnect() {
        SignIn s = this.signIn;
        if (s != null) {
            s.cancel();
        }
        this.signIn = null;
        this.exec.execute(() -> {
            if (this.tokens != null) {
                this.tokens.forget();
            }
            this.vault.delete(SpotifyTokens.target(this.config.clientId()));
            this.clearData();
            this.noticed.clear();
            this.config.setAccount("");
            this.state = this.config.clientId().isEmpty() ? State.NEEDS_SETUP : State.SIGNED_OUT;
        });
        // what the screens read goes now, not when the thread gets to it
        this.playback = Playback.EMPTY;
        this.devices = List.of();
        this.queue = new Queue(null, List.of());
        this.liked = null;
        this.state = this.config.clientId().isEmpty() ? State.NEEDS_SETUP : State.SIGNED_OUT;
    }

    /** Waits until the API thread has done everything queued before this call (tests). */
    void drain() throws InterruptedException {
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        this.exec.execute(latch::countDown);
        latch.await(5, TimeUnit.SECONDS);
    }

    /** One sign-in attempt, as the connect sheet shows it. */
    public final class SignIn {
        public enum Step {WAITING, CONNECTED, FAILED, PREMIUM}

        public enum Failure {
            /** Five minutes passed. Often Spotify refused the redirect URI on its own page. */
            TIMEOUT,
            /** The player pressed Cancel on Spotify's page. */
            DENIED,
            /** The redirect URI in the player's app doesn't match. */
            REDIRECT,
            /** Spotify doesn't know the Client ID. */
            CLIENT,
            /** The account isn't on the app's User Management list. */
            NOT_ON_LIST,
            OFFLINE,
            OTHER
        }

        final String clientId;
        final LoopbackReceiver receiver;
        private final String url;
        volatile Step step = Step.WAITING;
        private volatile Failure failure;
        private volatile String said = "";
        volatile boolean cancelled;
        long demoSeconds;

        SignIn(String clientId, LoopbackReceiver receiver, String url) {
            this.clientId = clientId;
            this.receiver = receiver;
            this.url = url;
        }

        public Step step() {
            return this.step;
        }

        public Failure failure() {
            return this.failure;
        }

        /** Spotify's own words, for "Spotify said: ...". */
        public String said() {
            return this.said;
        }

        /** The redirect URI this attempt registered (its port may differ from the one the sheet shows). */
        public String redirectUri() {
            return this.receiver == null ? SpotifyEndpoints.REDIRECT_URI : this.receiver.redirectUri();
        }

        public long secondsLeft() {
            return this.receiver == null ? this.demoSeconds : this.receiver.secondsLeft();
        }

        /** "Open the page again". */
        public void reopen() {
            if (this.step == Step.WAITING && this.url != null && !this.url.isEmpty()) {
                SpotifyRemote.this.opener.accept(this.url);
            }
        }

        public void cancel() {
            this.cancelled = true;
            if (this.receiver != null) {
                this.receiver.close();
            }
        }

        void fail(Failure failure, String said) {
            this.failure = failure;
            this.said = said == null ? "" : said;
            this.step = Step.FAILED;
        }
    }
}

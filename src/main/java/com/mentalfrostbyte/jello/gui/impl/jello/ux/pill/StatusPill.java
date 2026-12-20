package com.mentalfrostbyte.jello.gui.impl.jello.ux.pill;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainTrigger;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Routines;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.SpotifySource;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import com.mentalfrostbyte.jello.pathing.PathListener;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * A Dynamic Island-style status pill at the top centre of the HUD (C8 element {@value #ID}). It morphs between:
 * <ul>
 *   <li>Baritone progress: target, distance, ETA, a progress ring, Pause/Resume and Stop (clickable with chat open);</li>
 *   <li>Arrived / Failed results for a few seconds;</li>
 *   <li>the music mini player with live spectrum bars (click it, chat open, for Now Playing);</li>
 *   <li>short event popups from {@link #post} (module toggles and totem pops are posted by lane UX itself).</li>
 * </ul>
 * Hidden when idle and while the player list (Tab) shows; the HUD editor shows a preview. Size and content changes run
 * on springs. Drawn on UI 6 ({@code HudCanvas},
 * window pixels), as the dark Jello 5 pill.
 */
public final class StatusPill implements SigmaHudElement {
    public static final String ID = "ux.status-pill";
    public static final StatusPill INSTANCE = new StatusPill();

    /** Reported width: the pill is drawn centred inside, so its own width can animate without moving the anchor. */
    private static final int MAX_W = 460;
    private static final long RESULT_MS = 4500L;
    private static final long POPUP_MS = 2600L;
    private static final int BARS = 7;

    private enum Kind {NONE, POPUP, PATH, RESULT, MUSIC, PREVIEW, CHAIN, COUNTDOWN, TRIGGER}

    /** How long "Inventory full · running Unload" shows before the chain's own pills. */
    private static final long TRIGGER_MS = 3200L;

    /** A short message shown in the pill. */
    public record Popup(UxIcons icon, String title, @Nullable String detail, int color, long durationMs) {
    }

    private static final Deque<Popup> QUEUE = new ArrayDeque<>();
    private static Popup popup;
    private static long popupAt;
    private static PathStatus result;
    private static long resultAt;

    private final Spring width = new Spring(160, Spring.SOFT_OMEGA);
    private final Spring height = new Spring(32, Spring.SOFT_OMEGA);
    private final Spring visible = new Spring(0, Spring.DEFAULT_OMEGA);
    private final Spring fade = new Spring(1, Spring.FAST_OMEGA);
    private Kind kind = Kind.NONE;
    private String key = "";
    private Kind prevKind = Kind.NONE;
    private Popup prevPopup;
    private final float[] bands = new float[BARS];
    private final float[] shown = new float[BARS];

    /** Screen rectangles of the pill and its buttons, for clicks while chat is open. */
    private float drawX = -1;
    private float drawY;
    private float pillX;
    private float pillW;
    private float pillH;

    private StatusPill() {
    }

    // =====================================================================================================
    // Public API
    // =====================================================================================================

    /** Shows a short popup (about 2.6 s) in the accent colour. Safe from any thread. */
    public static void post(UxIcons icon, String title, @Nullable String detail) {
        post(icon, title, detail, UxRender.ACCENT, POPUP_MS);
    }

    /** Shows a short popup with a text-only body. */
    public static void post(String title, @Nullable String detail) {
        post(UxIcons.INFO, title, detail);
    }

    /**
     * Shows a popup. At most three wait; older waiting ones are dropped so the pill never lags behind events.
     *
     * @param color      tint of the icon chip (ARGB)
     * @param durationMs how long it stays, 1-10 s
     */
    public static void post(UxIcons icon, String title, @Nullable String detail, int color, long durationMs) {
        Popup p = new Popup(icon == null ? UxIcons.INFO : icon, title == null ? "" : title, detail, color, Math.max(1000L, Math.min(10000L, durationMs)));
        synchronized (QUEUE) {
            QUEUE.addLast(p);
            while (QUEUE.size() > 3) {
                QUEUE.removeFirst();
            }
        }
    }

    /** Registers the element with M6's HUD registry (idempotent). */
    public static void register() {
        if (HudRegistry.get(ID) != INSTANCE) {
            HudRegistry.register(INSTANCE);
        }
    }

    // =====================================================================================================
    // Sources
    // =====================================================================================================

    private static PathingService listenedService;
    private static final PathListener LISTENER = (previous, current) -> {
        if (current.state() == PathStatus.State.ARRIVED || current.state() == PathStatus.State.FAILED) {
            result = current;
            resultAt = SigmaClock.millis();
        } else if (previous.isActive() && current.state() == PathStatus.State.IDLE && arrivedAt(previous)
                && (result == null || SigmaClock.millis() - resultAt > 1000)) {
            // the service can go straight from PATHING to IDLE on arrival: infer it from where the player stands
            result = new PathStatus(PathStatus.State.ARRIVED, previous.process(), previous.goal(), previous.goalPos(), previous.goalDimension(),
                    -1, -1, 0, 1, previous.pathLength(), previous.pathIndex(), previous.leg(), previous.legs(), null, previous.startedAtMs());
            resultAt = SigmaClock.millis();
        }
    };

    /** True when the player stands within 4 blocks (horizontally) of the status's goal, in its dimension. */
    private static boolean arrivedAt(PathStatus status) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null || mc.level == null || status.goalPos() == null
                || (status.goalDimension() != null && !status.goalDimension().equals(mc.level.dimension()))) {
            return false;
        }
        double dx = mc.player.getX() - (status.goalPos().getX() + 0.5), dz = mc.player.getZ() - (status.goalPos().getZ() + 0.5);
        return dx * dx + dz * dz <= 16;
    }
    private static final Map<Module, Boolean> MODULE_STATES = new IdentityHashMap<>();
    private static Object moduleBaseline;

    /** Client tick: attaches the path listener and posts module toggles. */
    public static void tick() {
        PathingService service = PathingService.get();
        if (service != listenedService) {
            if (listenedService != null) {
                listenedService.removeListener(LISTENER);
            }
            service.addListener(LISTENER);
            listenedService = service;
        }
        pollModules();
    }

    private static void pollModules() {
        Client client = Client.getInstance();
        if (client.moduleManager == null || !UxRender.jello()) {
            return;
        }
        if (moduleBaseline != client.moduleManager.getModuleMap()) {
            moduleBaseline = client.moduleManager.getModuleMap();
            MODULE_STATES.clear();
        }
        int changes = 0;
        Module changed = null;
        for (Module module : client.moduleManager.getModules()) {
            Boolean before = MODULE_STATES.put(module, module.isEnabled());
            if (before != null && before != module.isEnabled()) {
                changes++;
                changed = module;
            }
        }
        // a profile load flips many at once: not worth a popup each
        if (!UxStore.pillToggles()) {
            return;
        }
        // Routed by M6's NotificationManager (kind MODULE, pill by default: unchanged look); CR-M6-8.
        if (changes == 1 && changed != null) {
            boolean on = changed.isEnabled();
            routeToggle(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.MODULE,
                            changed.getName(), on ? JelloText.t("pill.module.enabled", "Enabled") : JelloText.t("pill.module.disabled", "Disabled"))
                    .pill(UxIcons.POWER, on ? UxRender.ACCENT : UxRender.mix(UxRender.WHITE, 0xFF000000, 0.35F), 1800L).toastMs(1800));
        } else if (changes > 1) {
            routeToggle(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.MODULE,
                            JelloText.t("pill.module.changed", "{0} modules changed", changes), null)
                    .pill(UxIcons.POWER, UxRender.ACCENT, 1800L).toastMs(1800));
        }
    }

    private static void routeToggle(com.mentalfrostbyte.jello.managers.util.notifs.Notice notice) {
        com.mentalfrostbyte.jello.managers.NotificationManager notifications = Client.getInstance().notificationManager;
        if (notifications != null) {
            notifications.post(notice);
        } else {
            post(notice.pillIcon, notice.title, notice.detail.isEmpty() ? null : notice.detail, notice.pillColor, notice.pillMs);
        }
    }

    // =====================================================================================================
    // State
    // =====================================================================================================

    private static boolean editorOpen() {
        return Ui6HudEditorScreen.isOpen();
    }

    private void choose() {
        long now = SigmaClock.millis();
        if (popup != null && now - popupAt > popup.durationMs()) {
            popup = null;
        }
        if (popup == null) {
            synchronized (QUEUE) {
                popup = QUEUE.pollFirst();
            }
            if (popup != null) {
                popupAt = now;
            }
        }
        PathStatus status = W2Services.inWorld() ? PathingService.get().status() : PathStatus.IDLE;
        ChainRunner chain = ChainRunner.get();
        Kind next;
        String nextKey;
        if (chain.inCountdown()) {
            // a Disconnect or command is about to run: nothing may hide its Cancel
            next = Kind.COUNTDOWN;
            nextKey = "countdown:" + chain.key();
        } else if (chain.triggerReason() != null && now - chain.triggeredAt() < TRIGGER_MS) {
            // a routine just started on its own: say why, with Stop
            next = Kind.TRIGGER;
            nextKey = "trigger:" + chain.triggeredAt();
        } else if (popup != null) {
            next = Kind.POPUP;
            nextKey = "popup:" + System.identityHashCode(popup);
        } else if (status.isActive()) {
            next = Kind.PATH;
            nextKey = "path:" + status.goal() + ":" + status.state();
        } else if (result != null && now - resultAt < (chain.isRunning() ? 1500L : RESULT_MS)) {
            next = Kind.RESULT;
            nextKey = "result:" + resultAt;
        } else if (chain.isRunning()) {
            next = Kind.CHAIN;
            nextKey = "chain:" + chain.key();
        } else if (NowPlayingSource.get().showInPill()) {
            next = Kind.MUSIC;
            nextKey = "music";
        } else if (editorOpen()) {
            next = Kind.PREVIEW;
            nextKey = "preview";
        } else {
            next = Kind.NONE;
            nextKey = "none";
        }
        if (!nextKey.equals(this.key)) {
            if (next != Kind.NONE) {
                this.prevKind = this.kind;
                this.prevPopup = popupShown;
                this.fade.snap(this.visible.peek() < 0.05F ? 1 : 0).target(1);
            }
            this.kind = next == Kind.NONE ? this.kind : next;
            this.key = nextKey;
            this.visible.target(next == Kind.NONE ? 0 : 1);
            popupShown = popup;
        }
        if (next != Kind.NONE) {
            float[] size = this.sizeOf(next, status);
            this.width.target(size[0]);
            this.height.target(size[1]);
        }
    }

    private static Popup popupShown;

    private float[] sizeOf(Kind kind, PathStatus status) {
        return switch (kind) {
            case POPUP -> new float[]{textWidth(popup, 60), 46};
            case PATH -> new float[]{420, 70};
            case RESULT -> {
                Popup p = resultPopup();
                yield new float[]{textWidth(p, 60), 46};
            }
            case MUSIC -> new float[]{320, 44};
            case PREVIEW -> new float[]{240, 40};
            case CHAIN -> new float[]{380, 60};
            case COUNTDOWN -> new float[]{400, 64};
            case TRIGGER -> new float[]{440, 60};
            case NONE -> new float[]{160, 32};
        };
    }

    private static float textWidth(Popup p, float pad) {
        if (p == null) {
            return 200;
        }
        float w = Math.max(width(p.title(), 18), p.detail() == null ? 0 : width(p.detail(), 14));
        return Math.max(200, Math.min(MAX_W - 10, w + pad + 22));
    }

    private static Popup resultPopup() {
        PathStatus r = result;
        if (r == null) {
            return null;
        }
        String goal = r.goal() == null ? JelloText.t("pill.destination", "destination") : r.goal();
        return r.state() == PathStatus.State.ARRIVED
                ? new Popup(UxIcons.CHECK, JelloText.t("pill.arrived", "Arrived"), goal, UxRender.GREEN, RESULT_MS)
                : new Popup(UxIcons.ALERT, JelloText.t("pill.pathFailed", "Path failed"), r.message() != null ? r.message() : goal, UxRender.RED, RESULT_MS);
    }

    // =====================================================================================================
    // SigmaHudElement
    // =====================================================================================================

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("pill.statusPill", "Status pill");
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public int defaultOffsetY() {
        return 8;
    }

    @Override
    public int defaultLayer() {
        return 10;
    }

    @Override
    public boolean isVisible() {
        return UxRender.jello();
    }

    @Override
    public Size size() {
        return new Size(MAX_W, (int) Math.ceil(Math.max(32, this.height.peek())));
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.render(partialTicks);
    }

    @Override
    public void render(float partialTicks) {
        this.choose();
        float a = Math.max(0, Math.min(1, this.visible.get()));
        float w = this.width.get();
        float h = this.height.get();
        if (a < 0.01F || HudState.isPlayerListShown()) {
            this.drawX = -1;
            return;
        }
        float x = (MAX_W - w) / 2.0F;
        float r = Math.min(h / 2.0F, 24);
        float scale = 0.92F + 0.08F * a;
        this.rememberRect(x, w, h);
        float f = Math.max(0, Math.min(1, this.fade.get()));
        HudCanvas.draw(c -> {
            c.scaleAbout(scale, MAX_W / 2.0F, 0.0F);
            c.shadow(x, 0, w, h, r, new ShadowStyle(0.0F, 4.0F, 16.0F, 0.0F, alpha(0xFF000000, 0.22F * a)));
            c.roundRect(x, 0, w, h, r, alpha(UxRender.DARK, 0.94F * a));

            c.push();
            c.clip(x, 0, w, h);
            if (f < 1 && this.prevKind != Kind.NONE) {
                this.drawContent(c, this.prevKind, this.prevPopup, x, w, h, a * (1 - f) * (1 - f));
            }
            this.drawContent(c, this.kind, popupShown, x, w, h, a * f);
            c.pop();
        });
    }

    private void rememberRect(float x, float w, float h) {
        int screenW = HudState.width();
        int screenH = HudState.height();
        var layout = HudLayoutStore.get(this);
        Size size = this.size();
        this.drawX = layout.resolveX(screenW, size.width());
        this.drawY = layout.resolveY(screenH, size.height());
        this.pillX = x;
        this.pillW = w;
        this.pillH = h;
    }

    /** The pill's box {left, top, right, bottom} in Sigma units while it shows, else null. The compass and Look Info keep clear of it. */
    public float @Nullable [] shownBox() {
        var layout = HudLayoutStore.get(this);
        if (this.drawX < 0 || !layout.shown() || !this.isVisible()) {
            return null;
        }
        float s = layout.scale();
        return new float[]{this.drawX + this.pillX * s, this.drawY, this.drawX + (this.pillX + this.pillW) * s,
                this.drawY + this.pillH * s};
    }

    private void drawContent(Ui6Canvas c, Kind kind, Popup p, float x, float w, float h, float a) {
        if (a < 0.01F) {
            return;
        }
        switch (kind) {
            case POPUP -> this.drawPopup(c, p, x, w, h, a);
            case RESULT -> this.drawPopup(c, resultPopup(), x, w, h, a);
            case PATH -> this.drawPath(c, x, w, h, a);
            case MUSIC -> this.drawMusic(c, x, w, h, a, false);
            case PREVIEW -> this.drawMusic(c, x, w, h, a, true);
            case CHAIN -> this.drawChain(c, x, w, h, a);
            case COUNTDOWN -> this.drawCountdown(c, x, w, h, a);
            case TRIGGER -> this.drawTrigger(c, x, w, h, a);
            case NONE -> {
            }
        }
    }

    private void drawPopup(Ui6Canvas c, Popup p, float x, float w, float h, float a) {
        if (p == null) {
            return;
        }
        float cy = h / 2.0F;
        c.circle(x + 24, cy, 15, alpha(p.color(), 0.22F * a));
        p.icon().draw(c, x + 24, cy, 16, alpha(UxRender.mix(p.color(), UxRender.WHITE, 0.35F), a));
        float tx = x + 48;
        int maxW = (int) (w - 48 - 18);
        if (p.detail() == null || p.detail().isEmpty()) {
            fit(c, 18, tx, cy - height(18) / 2.0F, p.title(), maxW, alpha(UxRender.WHITE, a));
        } else {
            fit(c, 18, tx, cy - 17, p.title(), maxW, alpha(UxRender.WHITE, a));
            fit(c, 14, tx, cy + 2, p.detail(), maxW, alpha(UxRender.WHITE, 0.6F * a));
        }
    }

    private void drawPath(Ui6Canvas c, float x, float w, float h, float a) {
        PathStatus s = PathingService.get().status();
        float cy = h / 2.0F;
        float ringX = x + 36;
        boolean paused = s.state() == PathStatus.State.PAUSED;
        // Mining, a schematic build, a .b command...: no destination, and the goal already says what it does.
        boolean job = W2Services.isJob(s);
        BuildProgress build = job ? W2Services.buildProgress() : null;
        int ringColor = paused ? UxRender.ORANGE : UxRender.ACCENT;
        arc(c, ringX, cy, 20, 3.5F, 0, 360, alpha(UxRender.WHITE, 0.14F * a));
        float progress = build != null ? build.fraction() : s.progress();
        if (progress < 0 || s.state() == PathStatus.State.PLANNING) {
            float start = (SigmaClock.millis() % 1400L) / 1400.0F * 360.0F;
            arc(c, ringX, cy, 20, 3.5F, start, start + 80, alpha(ringColor, a));
        } else if (progress > 0) {
            arc(c, ringX, cy, 20, 3.5F, 0, 360 * Math.min(1, progress), alpha(ringColor, a));
        }
        if (build != null && !paused) {
            centred(c, 12, ringX, cy - height(12) / 2.0F,
                    Math.round(progress * 100) + "%", alpha(UxRender.WHITE, 0.9F * a));
        } else {
            (paused ? UxIcons.PAUSE : UxIcons.GO).draw(c, ringX, cy, 15, alpha(UxRender.WHITE, 0.9F * a));
        }

        float tx = x + 68;
        float buttons = 2 * 32 + 8 + 16;
        int maxW = (int) (w - 68 - buttons);
        String goal = s.goal() == null || s.goal().isEmpty() ? JelloText.t("pill.destination", "destination") : s.goal();
        String head = job ? (paused ? JelloText.t("pill.paused", "Paused: {0}", goal) : goal) : switch (s.state()) {
            case PLANNING -> JelloText.t("pill.finding", "Finding a route to {0}", goal);
            case PAUSED -> JelloText.t("pill.paused", "Paused: {0}", goal);
            case PORTAL_TRANSIT -> JelloText.t("pill.portal", "Through the portal to {0}", goal);
            case GUIDING -> JelloText.t("pill.guiding", "Guiding to {0}", goal);
            default -> JelloText.t("pill.going", "Going to {0}", goal);
        };
        if (job) {
            // a build counts blocks; other jobs show the ETA when Baritone has one, else just the phrase
            String detail = build != null ? JelloText.t("pill.buildBlocks", "{0} of {1} blocks", build.correct(), build.total())
                    : s.etaTicks() >= 0 ? JelloText.t("pill.etaLeft", "{0} left", W2Services.formatEta(s.etaTicks())) : null;
            if (ChainRunner.get().isRunning()) {
                detail = detail == null ? ChainRunner.get().progressLabel() : detail + "  ·  " + ChainRunner.get().progressLabel();
            }
            if (detail == null) {
                fit(c, 18, tx, cy - height(18) / 2.0F, head, maxW, alpha(UxRender.WHITE, a));
            } else {
                fit(c, 18, tx, cy - 19, head, maxW, alpha(UxRender.WHITE, a));
                fit(c, 14, tx, cy + 2, detail, maxW, alpha(UxRender.WHITE, 0.7F * a));
            }
        } else {
            this.drawGotoLine(c, s, tx, cy, head, maxW, a);
            if (ChainRunner.get().isRunning()) {
                String step = ChainRunner.get().progressLabel();
                text(c, 14, tx + maxW - width(step, 14), cy + 2, step, alpha(UxRender.WHITE, 0.5F * a));
            }
        }

        float bx = x + w - 16 - 32;
        this.button(c, bx, cy, UxIcons.STOP, UxRender.RED, a);
        this.button(c, bx - 40, cy, paused ? UxIcons.PLAY : UxIcons.PAUSE, UxRender.WHITE, a);
    }

    /** A goto's two lines: "Going to X", then distance and ETA. */
    private void drawGotoLine(Ui6Canvas c, PathStatus s, float tx, float cy, String head, int maxW, float a) {
        fit(c, 18, tx, cy - 19, head, maxW, alpha(UxRender.WHITE, a));
        String dist = s.distance() >= 0 ? W2Services.formatDistance(s.distance()) : "-";
        String eta = s.etaTicks() >= 0 ? W2Services.formatEta(s.etaTicks()) : "-";
        float lx = tx;
        UxIcons.WAYPOINT.draw(c, lx + 6, cy + 11, 12, alpha(UxRender.WHITE, 0.55F * a));
        lx += 16;
        text(c, 14, lx, cy + 2, dist, alpha(UxRender.WHITE, 0.7F * a));
        lx += Math.max(64, width(dist, 14) + 14);
        UxIcons.CLOCK.draw(c, lx + 6, cy + 11, 12, alpha(UxRender.WHITE, 0.55F * a));
        lx += 16;
        text(c, 14, lx, cy + 2, eta, alpha(UxRender.WHITE, 0.7F * a));
    }

    /** A chain between Baritone jobs: waiting, or about to start the next step. */
    private void drawChain(Ui6Canvas c, float x, float w, float h, float a) {
        ChainRunner chain = ChainRunner.get();
        float cy = h / 2.0F;
        float ringX = x + 34;
        arc(c, ringX, cy, 18, 3.5F, 0, 360, alpha(UxRender.WHITE, 0.14F * a));
        float progress = chain.stepFraction();
        if (progress >= 0) {
            arc(c, ringX, cy, 18, 3.5F, 0, 360 * progress, alpha(UxRender.ACCENT, a));
            UxIcons.CLOCK.draw(c, ringX, cy, 14, alpha(UxRender.WHITE, 0.9F * a));
        } else {
            float start = (SigmaClock.millis() % 1400L) / 1400.0F * 360.0F;
            arc(c, ringX, cy, 18, 3.5F, start, start + 80, alpha(UxRender.ACCENT, a));
            UxIcons.GO.draw(c, ringX, cy, 13, alpha(UxRender.WHITE, 0.9F * a));
        }
        float tx = x + 64;
        int maxW = (int) (w - 64 - 16 - 40);
        ChainRunner.Slot next = chain.next();
        String detail = chain.progressLabel() + (next != null ? JelloText.t("pill.then", "  ·  then {0}", lower(next.phrase())) : "");
        fit(c, 18, tx, cy - 18, chain.stepTitle(), maxW, alpha(UxRender.WHITE, a));
        fit(c, 14, tx, cy + 2, detail, maxW, alpha(UxRender.WHITE, 0.6F * a));
        this.button(c, x + w - 16 - 32, cy, UxIcons.STOP, UxRender.RED, a);
    }

    /** A routine started on its own: "Inventory full  ·  running Unload", its steps, and Stop. */
    private void drawTrigger(Ui6Canvas c, float x, float w, float h, float a) {
        ChainRunner chain = ChainRunner.get();
        String reason = chain.triggerReason();
        if (reason == null) {
            return;
        }
        float cy = h / 2.0F;
        ChainTrigger.Kind kind = chain.triggerKind();
        int color = kind == ChainTrigger.Kind.HEALTH_BELOW ? UxRender.RED : UxRender.ACCENT;
        c.circle(x + 30, cy, 17, alpha(color, 0.25F * a));
        (kind != null ? kind.icon() : UxIcons.PLAY).draw(c, x + 30, cy, 16, alpha(UxRender.mix(color, UxRender.WHITE, 0.35F), a));
        float tx = x + 58;
        int maxW = (int) (w - 58 - 16 - 40);
        String name = chain.name() != null ? chain.name() : JelloText.t("pill.routine", "a routine");
        java.util.List<com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainStep> steps = new java.util.ArrayList<>();
        chain.slots().forEach(slot -> steps.add(slot.step));
        fit(c, 18, tx, cy - 18, JelloText.t("pill.running", "{0}  ·  running {1}", reason, name), maxW, alpha(UxRender.WHITE, a));
        fit(c, 14, tx, cy + 2, Routines.sentence(steps), maxW, alpha(UxRender.WHITE, 0.6F * a));
        this.button(c, x + w - 16 - 32, cy, UxIcons.STOP, UxRender.RED, a);
    }

    /** "Disconnecting in 4…" with a draining ring and Cancel. */
    private void drawCountdown(Ui6Canvas c, float x, float w, float h, float a) {
        ChainRunner chain = ChainRunner.get();
        float cy = h / 2.0F;
        float ringX = x + 36;
        float left = chain.countdownFraction();
        arc(c, ringX, cy, 20, 3.5F, 0, 360, alpha(UxRender.WHITE, 0.14F * a));
        arc(c, ringX, cy, 20, 3.5F, 0, 360 * left, alpha(UxRender.mix(UxRender.RED, UxRender.ORANGE, left), a));
        String number = String.valueOf(chain.countdownLeft());
        centred(c, 20, ringX, cy - height(20) / 2.0F, number, alpha(UxRender.WHITE, a));
        float cancelW = width(JelloText.t("pill.cancel", "Cancel"), 14) + 30;
        float bx = x + w - 16 - cancelW;
        float tx = x + 68;
        int maxW = (int) (bx - tx - 10);
        fit(c, 18, tx, cy - 19, chain.countdownTitle(), maxW, alpha(UxRender.WHITE, a));
        fit(c, 14, tx, cy + 2, JelloText.t("pill.cancelHint", "Move or press Cancel to stay"), maxW, alpha(UxRender.WHITE, 0.6F * a));
        boolean hover = this.hover(bx, cy - 15, cancelW, 30);
        c.roundRect(bx, cy - 15, cancelW, 30, 15, alpha(UxRender.WHITE, (hover ? 1.0F : 0.92F) * a));
        centred(c, 14, bx + cancelW / 2, cy - height(14) / 2.0F, JelloText.t("pill.cancel", "Cancel"), alpha(UxRender.DARK, a));
    }

    private static String lower(String text) {
        return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }

    private void button(Ui6Canvas c, float x, float cy, UxIcons icon, int color, float a) {
        boolean hover = this.hover(x, cy - 16, 32, 32);
        c.circle(x + 16, cy, 16, alpha(UxRender.WHITE, (hover ? 0.22F : 0.12F) * a));
        icon.draw(c, x + 16, cy, 13, alpha(color, a));
    }

    private void drawMusic(Ui6Canvas c, float x, float w, float h, float a, boolean preview) {
        NowPlayingSource src = NowPlayingSource.get();
        float cy = h / 2.0F;
        float art = h - 14;
        // Spotify: art still, 4 px corners, nothing over it; the Spotify icon instead of the bars
        SpotifySource spotify = !preview && src instanceof SpotifySource s ? s : null;
        Texture texture = preview ? null : spotify != null ? spotify.smallArtwork() : src.artwork();
        if (texture != null) {
            HudLook.image(c, texture, x + 9, 7, art, art, spotify != null ? 4.0F : 0.0F, alpha(UxRender.WHITE, a));
        } else if (spotify != null) {
            c.roundRect(x + 9, 7, art, art, 4, alpha(UxRender.WHITE, 0.12F * a));
        } else {
            c.roundRect(x + 9, 7, art, art, 8, alpha(UxRender.ACCENT, 0.3F * a));
            UxIcons.MUSIC.draw(c, x + 9 + art / 2, cy, art * 0.55F, alpha(UxRender.WHITE, a));
        }
        float tx = x + 9 + art + 10;
        float barsW = spotify != null ? 22 : BARS * 5;
        int maxW = (int) (w - (tx - x) - barsW - 26);
        String title = preview ? JelloText.t("pill.statusPill", "Status pill") : src.title();
        String artist = preview ? JelloText.t("pill.previewHint", "Paths, music and events show here") : src.artist();
        if (spotify != null) {
            spotify.seen();
            String[] lines = spotify.pillLines();
            title = lines[0];
            artist = lines[1];
        }
        if (artist.isEmpty()) {
            fit(c, 14, tx, cy - 9, title, maxW, alpha(UxRender.WHITE, a));
        } else {
            fit(c, 14, tx, cy - 16, title, maxW, alpha(UxRender.WHITE, a));
            fit(c, 12, tx, cy + 1, artist, maxW, alpha(UxRender.WHITE, 0.55F * a));
        }
        if (spotify != null) {
            SpotifyMarks.drawIcon(c, x + w - 18 - 11, cy, 22, (spotify.stale() ? 0.5F : 1.0F) * a);
            return;
        }
        boolean live = !preview && src.spectrum(this.bands);
        long t = SigmaClock.millis();
        for (int i = 0; i < BARS; i++) {
            float target;
            if (live) {
                target = this.bands[i];
            } else {
                target = 0.25F + 0.2F * (float) Math.sin(t / 260.0 + i * 0.9);
            }
            this.shown[i] = target > this.shown[i] ? target : this.shown[i] * 0.88F + target * 0.12F;
            float bh = 4 + this.shown[i] * (h - 22);
            float bx = x + w - 18 - barsW + i * 5;
            c.roundRect(bx, cy - bh / 2, 3, bh, 1.5F, alpha(UxRender.mix(UxRender.ACCENT, UxRender.WHITE, (float) i / BARS * 0.6F), a));
        }
    }

    private static void fit(Ui6Canvas c, float size, float x, float y, String text, int maxWidth, int color) {
        Ui6Font font = HudLook.text();
        c.text(font, font.fit(text, size, maxWidth, HudLook.unit()), x, y, size, color);
    }

    private static void text(Ui6Canvas c, float size, float x, float y, String text, int color) {
        c.text(HudLook.text(), text, x, y, size, color);
    }

    private static void centred(Ui6Canvas c, float size, float x, float y, String text, int color) {
        c.text(HudLook.text(), text, x, y, size, color, Ui6Canvas.Align.CENTER);
    }

    private static float width(String text, float size) {
        return HudLook.text().width(text, size, HudLook.unit());
    }

    private static float height(float size) {
        return HudLook.text().lineHeight(size, HudLook.unit());
    }

    /** A stroke centred on {@code radius}, from and to angles clockwise from 12 o'clock. */
    private static void arc(Ui6Canvas c, float cx, float cy, float radius, float thickness, float from, float to, int color) {
        c.arc(cx, cy, radius + thickness / 2.0F, thickness, from, to - from, color);
    }

    // =====================================================================================================
    // Clicks (chat open)
    // =====================================================================================================

    private int mouseX = -1;
    private int mouseY = -1;

    /** The mouse in Sigma units while a vanilla screen with a cursor (chat) is open, else -1. */
    public void setMouse(int x, int y) {
        this.mouseX = x;
        this.mouseY = y;
    }

    private boolean hover(float lx, float ly, float lw, float lh) {
        if (this.drawX < 0 || this.mouseX < 0) {
            return false;
        }
        float sx = this.drawX + lx, sy = this.drawY + ly;
        return this.mouseX >= sx && this.mouseX <= sx + lw && this.mouseY >= sy && this.mouseY <= sy + lh;
    }

    /** A click at Sigma coordinates; true when the pill used it. */
    public boolean click(int x, int y) {
        this.setMouse(x, y);
        if (this.drawX < 0 || !this.hover(this.pillX, 0, this.pillW, this.pillH)) {
            return false;
        }
        if (this.kind == Kind.PATH) {
            float cy = this.pillH / 2.0F;
            float bx = this.pillX + this.pillW - 16 - 32;
            PathingService service = PathingService.get();
            if (this.hover(bx, cy - 16, 32, 32)) {
                boolean chained = ChainRunner.get().isRunning();
                W2Services.stopPathing();
                if (!chained) {
                    post(UxIcons.STOP, JelloText.t("pill.stopped", "Stopped"), null, UxRender.RED, 1500L);
                }
                return true;
            }
            if (this.hover(bx - 40, cy - 16, 32, 32)) {
                if (service.isPaused()) {
                    service.resume();
                } else {
                    service.pause();
                }
                return true;
            }
            return true;
        }
        if (this.kind == Kind.COUNTDOWN) {
            float cancelW = width(JelloText.t("pill.cancel", "Cancel"), 14) + 30;
            if (this.hover(this.pillX + this.pillW - 16 - cancelW, this.pillH / 2.0F - 15, cancelW, 30)) {
                ChainRunner.get().cancelCountdown();
            }
            return true;
        }
        if (this.kind == Kind.CHAIN || this.kind == Kind.TRIGGER) {
            if (this.hover(this.pillX + this.pillW - 16 - 32, this.pillH / 2.0F - 16, 32, 32)) {
                ChainRunner.get().cancel("Stopped", true);
            }
            return true;
        }
        if (this.kind == Kind.MUSIC) {
            NowPlayingScreen.open();
            return true;
        }
        return false;
    }
}

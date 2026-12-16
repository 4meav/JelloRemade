package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.SigmaHudPass;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.newdawn.slick.opengl.Texture;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bottom-right toasts (C7). F3's Phase 0 facade (constants, copy-on-write list, {@code send} overloads) plus the
 * upstream drawing, verbatim.
 * <p>
 * Changes from upstream {@code managers/NotificationManager} (f07acc6b):
 * <ul>
 *   <li>Drawn by {@code SigmaHudPass} after every {@code EventRender2DOffset} listener ({@link #render()}), not as a
 *       listener, so toasts stay on top; still skipped while the HUD is hidden (F1).</li>
 *   <li>Window size in Sigma units ({@code HudState}).</li>
 *   <li>The unused colour sampler {@code method31998} (never called upstream) is dropped.</li>
 *   <li>{@link #getAverageAnimation} returns 0 for no notifications (upstream NaN, cast to 0 by the caller).</li>
 * </ul>
 * One notification system: every sender goes through {@link #post(Notice)} with a {@link NoticeKind}. The kind's
 * route in Notifier's settings sends it to this toast, the UX status pill, or nowhere, plus a chat line when its
 * "in chat" switch is on (or the sender asked for one). Do Not Disturb holds back everything below
 * {@link Notice.Priority#HIGH}. The same event again within {@value #COLLAPSE_MS} ms bumps a ×N counter on the shown
 * toast (and is dropped on the pill) instead of stacking. Toasts: at most {@value #MAX_SHOWN} at once, newest at the
 * bottom with older ones sliding up; with chat open, hovering one pauses its timer and clicking it opens its screen.
 * A single toast looks and moves exactly as in 1.16.
 */
public class NotificationManager extends Manager {
    /** Upstream {@code field39922}: slide in/out time in ms. */
    public static final int ANIMATION_TIME = 200;
    /** Upstream {@code field39923}. */
    public static final int WIDTH = 340;
    /** Upstream {@code field39924}. */
    public static final int HEIGHT = 64;
    /** Upstream {@code field39925}. */
    public static final int BOTTOM_MARGIN = 10;
    /** Upstream {@code field39926}. */
    public static final int RIGHT_MARGIN = 10;
    /** Upstream {@code field39927}. */
    public static final int PADDING = 10;

    /** Same event again within this long: ×N on the shown toast instead of a new one. */
    public static final long COLLAPSE_MS = 1000L;
    /** Toasts shown at once; a fourth sends the oldest out. */
    public static final int MAX_SHOWN = 3;

    private final List<Notification> notifications = new CopyOnWriteArrayList<>();
    /** Pill posts by kind, title and detail, with when they were posted, for the pill's 1 s collapse. */
    private final java.util.Map<String, Long> recentPill = new java.util.concurrent.ConcurrentHashMap<>();
    /** Cursor in Sigma units while chat is open, else -1. */
    private int mouseX = -1;
    private int mouseY = -1;

    /**
     * Registers the tick listener and starts the HUD pass, which draws the notifications ({@link SigmaHudPass#init()}
     * is idempotent, so Client.start may call it too). Never throws.
     */
    @Override
    public void init() {
        super.init();
        try {
            SigmaHudPass.init();
        } catch (RuntimeException e) {
            Client.logger.error("Could not start the Sigma HUD pass", e);
        }
        try {
            this.registerChatMouse();
        } catch (RuntimeException | LinkageError e) {
            Client.logger.error("Could not hook toast clicks", e);
        }
        // M6: session stats (they post the end-of-session toast through this manager).
        com.mentalfrostbyte.jello.stats.StatsTracker.init();
    }

    // ---- routing ----

    /** Routes {@code notice} by its kind's settings. Safe from any thread. */
    public void post(Notice notice) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> this.post(notice));
            return;
        }
        if (dnd() && notice.priority != Notice.Priority.HIGH) {
            return;
        }
        NoticeKind.Route route = routeOf(notice.kind);
        if (route == NoticeKind.Route.TOAST) {
            Notification toast = new Notification(notice.title, notice.detail, notice.toastMs, notice.icon);
            toast.onClick = notice.onClick;
            this.show(toast);
        } else if (route == NoticeKind.Route.PILL && !notice.pillShowsItself && UxRender.jello()) {
            long now = SigmaClock.millis();
            String key = notice.kind + "\u0000" + notice.title + "\u0000" + notice.detail;
            Long last = this.recentPill.put(key, now);
            this.recentPill.values().removeIf(at -> now - at > COLLAPSE_MS * 10);
            if (last == null || now - last > COLLAPSE_MS) {
                StatusPill.post(notice.pillIcon, notice.title, notice.detail.isEmpty() ? null : notice.detail, notice.pillColor, notice.pillMs);
            }
        }
        if ((notice.chatRequested || chatOn(notice.kind)) && mc != null && mc.gui != null) {
            String line = notice.chatLine != null ? notice.chatLine
                    : "\u00a7f" + notice.title + (notice.detail.isEmpty() ? "" : "\u00a77: " + notice.detail);
            MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + line);
        }
    }

    /** The route Notifier's settings give {@code kind}, else its default. */
    public static NoticeKind.Route routeOf(NoticeKind kind) {
        Module settings = settings();
        if (settings == null) {
            return kind.defaultRoute;
        }
        try {
            return NoticeKind.Route.of(settings.getStringSettingValueByName(kind.label));
        } catch (RuntimeException e) {
            return kind.defaultRoute;
        }
    }

    private static boolean chatOn(NoticeKind kind) {
        return flag(kind.label + " in chat");
    }

    private static boolean dnd() {
        return flag("Do Not Disturb");
    }

    private static boolean flag(String name) {
        Module settings = settings();
        if (settings == null) {
            return false;
        }
        try {
            return settings.getBooleanValueFromSettingName(name);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The Notifier module, which holds the Notifications settings. */
    private static Module settings() {
        Client client = Client.getInstance();
        return client.moduleManager == null ? null : client.moduleManager.getModuleByName("Notifier");
    }

    /** A sender without a kind (modules' own toasts): routed as {@link NoticeKind#GENERAL}. */
    public void send(Notification notification) {
        Notice notice = Notice.of(NoticeKind.GENERAL, notification.title, notification.desc).icon(notification.icon).toastMs(notification.showTime);
        notice.onClick = notification.onClick;
        this.post(notice);
    }

    /**
     * Shows a toast, or refreshes the one already shown with the same title: its timer is rewound to just after the
     * slide-in and its text and icon are replaced; the same text again within {@link #COLLAPSE_MS} bumps its ×N.
     * A fourth toast sends the oldest one out.
     */
    private void show(Notification notification) {
        long now = SigmaClock.millis();
        for (Notification shown : this.notifications) {
            if (shown.equals(notification) && shown.time.getElapsedTime() < (long) shown.showTime - ANIMATION_TIME) {
                shown.time.setElapsedTime(Math.min(shown.time.getElapsedTime(), ANIMATION_TIME + 1));
                if (shown.desc.equals(notification.desc) && now - shown.lastSendAt <= COLLAPSE_MS) {
                    shown.repeatCount++;
                }
                shown.lastSendAt = now;
                shown.desc = notification.desc;
                shown.icon = notification.icon;
                if (notification.onClick != null) {
                    shown.onClick = notification.onClick;
                }
                return;
            }
        }
        int live = 0;
        for (Notification shown : this.notifications) {
            if (!leaving(shown)) {
                live++;
            }
        }
        for (Notification shown : this.notifications) {
            if (live < MAX_SHOWN) {
                break;
            }
            if (!leaving(shown)) {
                shown.time.setElapsedTime((long) shown.showTime - ANIMATION_TIME);
                live--;
            }
        }
        this.notifications.add(notification);
    }

    /** Already sliding out. */
    private static boolean leaving(Notification notification) {
        return notification.time.getElapsedTime() >= (long) notification.showTime - ANIMATION_TIME;
    }

    public void send(String title, String message) {
        this.send(new Notification(title, message));
    }

    public void send(String title, String message, int durationMs) {
        this.send(new Notification(title, message, durationMs));
    }

    /** C7: {@code send(title, message, icon, durationMs)}. */
    public void send(String title, String message, Texture icon, int durationMs) {
        this.send(new Notification(title, message, durationMs, icon));
    }

    public List<Notification> getNotifications() {
        return this.notifications;
    }

    /** 0 to 1: ease-out over the first {@code 1.4 * ANIMATION_TIME} ms, 1 while shown, ease-in over the last 200 ms. */
    public float getAnimation(Notification notification) {
        float elapsed = (float) Math.min(notification.time.getElapsedTime(), notification.showTime);
        if (!(elapsed < (float) ANIMATION_TIME * 1.4F)) {
            return !(elapsed > (float) notification.showTime - (float) ANIMATION_TIME)
                    ? 1.0F
                    : QuadraticEasing.easeInQuad(((float) notification.showTime - elapsed) / (float) ANIMATION_TIME, 0.0F, 1.0F, 1.0F);
        } else {
            return QuadraticEasing.easeOutQuad(elapsed / ((float) ANIMATION_TIME * 1.4F), 0.0F, 1.0F, 1.0F);
        }
    }

    /** Window pixels the toasts take up from the bottom edge, 0 when none show. The UI 6 toasts stack above this. */
    public int stackHeight() {
        if (HudState.isHudHidden()) {
            return 0;
        }

        List<Notification> stack = new java.util.ArrayList<>(this.notifications);
        java.util.Collections.reverse(stack);
        int top = 0;
        for (int i = 0; i < stack.size(); i++) {
            if (this.getAnimation(stack.get(i)) > 0.0F) {
                top = Math.max(top, BOTTOM_MARGIN + HEIGHT + i * (int) ((HEIGHT + PADDING) * this.averageAnimation(stack, i)));
            }
        }

        return top;
    }

    /** Upstream {@code method31994}: mean animation of the first {@code count} notifications, used to stack them. */
    public float getAverageAnimation(int count) {
        return this.averageAnimation(this.notifications, count);
    }

    private float averageAnimation(List<Notification> list, int count) {
        if (count <= 0) {
            return 0.0F;
        }
        float sum = 0.0F;
        for (int i = 0; i < count && i < list.size(); i++) {
            sum += this.getAnimation(list.get(i));
        }
        return sum / (float) count;
    }

    /**
     * The toasts, on UI 6; called by {@code SigmaHudPass} inside the HUD frame (and over menu screens).
     */
    public void render() {
        if (HudState.isHudHidden() || this.notifications.isEmpty()) {
            return;
        }
        // Newest at the bottom; older ones sit above it and slide up as a new one comes in (1.16: oldest at the
        // bottom). One toast is drawn exactly as in 1.16.
        List<Notification> stack = new java.util.ArrayList<>(this.notifications);
        java.util.Collections.reverse(stack);
        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        HudCanvas.draw(c -> {
            for (int var4 = 0; var4 < stack.size(); var4++) {
                Notification notif = stack.get(var4);
                this.holdIfHovered(notif);
                float var6 = this.getAnimation(notif);
                int var7 = screenWidth - RIGHT_MARGIN - (int) ((float) WIDTH * var6 * var6);
                int var8 = screenHeight
                        - HEIGHT
                        - BOTTOM_MARGIN
                        - var4 * (int) ((float) HEIGHT * this.averageAnimation(stack, var4) + (float) PADDING * this.averageAnimation(stack, var4));
                notif.drawnX = var7;
                notif.drawnY = var8;
                notif.drawnW = WIDTH;
                notif.drawnH = HEIGHT;
                if (HudLook.six()) {
                    drawCard(c, notif, var7, var8, Math.min(1.0F, var6));
                } else {
                    drawClassic(c, notif, var7, var8, var6);
                }
            }
        });
    }

    private static void drawClassic(Ui6Canvas c, Notification notif, int x, int y, float animation) {
        float alpha = Math.min(1.0F, animation);
        int fill = new Color(0.14F, 0.14F, 0.14F, alpha * 0.93F).getRGB();
        int edge = new Color(0.0F, 0.0F, 0.0F, Math.min(animation * 0.075F, 1.0F)).getRGB();
        int white = new Color(1.0F, 1.0F, 1.0F, alpha).getRGB();
        HudLook.softShadow(c, x, y, WIDTH, HEIGHT, 10.0F, alpha);
        c.rect(x, y, WIDTH, HEIGHT, fill);
        c.rect(x, y, WIDTH, 1, edge);
        c.rect(x, y + HEIGHT - 1, WIDTH, 1, edge);
        c.rect(x, y + 1, 1, HEIGHT - 2, edge);
        c.rect(x + WIDTH - 1, y + 1, 1, HEIGHT - 2, edge);
        c.push();
        c.clip(x, y, WIDTH - PADDING, HEIGHT);
        Ui6Font font = HudLook.text();
        float textX = x + HEIGHT + PADDING - 2;
        c.text(font, notif.title, textX, y + PADDING, 20, white);
        if (notif.repeatCount > 0) {
            // The same event again within a second: a dim ×N after the title.
            c.text(font, "\u00d7" + (notif.repeatCount + 1), textX + font.width(notif.title + " ", 20, HudLook.unit()), y + PADDING, 20,
                    new Color(1.0F, 1.0F, 1.0F, alpha * 0.5F).getRGB());
        }
        c.text(font, notif.desc, textX, y + PADDING + 25, 14, white);
        c.pop();
        HudLook.image(c, notif.icon, x + PADDING / 2, y + PADDING / 2, HEIGHT - PADDING, HEIGHT - PADDING, 0.0F, 0xFFFFFFFF);
    }

    /** The Jello 6 toast: the same layout on a glass card, with the time it has left as a bar along the bottom. */
    private static void drawCard(Ui6Canvas c, Notification notif, int x, int y, float alpha) {
        c.push();
        c.opacity(alpha);
        HudLook.card(c, x, y, WIDTH, HEIGHT);
        HudLook.image(c, notif.icon, x + PADDING / 2, y + PADDING / 2, HEIGHT - PADDING, HEIGHT - PADDING, 0.0F, 0xFFFFFFFF);
        Ui6Font title = HudLook.strong();
        Ui6Font body = HudLook.text();
        float textX = x + HEIGHT + PADDING - 2;
        float room = x + WIDTH - PADDING - textX;
        String count = notif.repeatCount > 0 ? "  \u00d7" + (notif.repeatCount + 1) : "";
        c.text(title, title.fit(notif.title + count, 20, room, HudLook.unit()), textX, y + PADDING, 20, 0xFFFFFFFF);
        // SF is wider than the classic face: a line that fitted there is set a little smaller before it is cut
        float size = Math.max(12.0F, Math.min(14.0F,
                (float) Math.floor(14.0F * room / body.width(notif.desc, 14, HudLook.unit())))); // glyph sizes are whole pixels
        c.text(body, body.fit(notif.desc, size, room, HudLook.unit()), textX, y + PADDING + 25, size, 0xB8FFFFFF);
        float left = 1.0F - Math.min(1.0F, (float) notif.time.getElapsedTime() / Math.max(1, notif.showTime));
        float bar = WIDTH - 28.0F;
        c.roundRect(x + 14, y + HEIGHT - 6, bar, 2.0F, 1.0F, 0x26FFFFFF);
        c.roundRect(x + 14, y + HEIGHT - 6, bar * left, 2.0F, 1.0F, Ui6Theme.accent());
        c.pop();
    }

    /** Upstream {@code onTick(EventUpdate)}: drops expired notifications. Registered on the bus by {@code init()}. */
    @EventTarget
    public void onTick(EventUpdate event) {
        this.tick();
    }

    public void tick() {
        this.notifications.removeIf(notification -> notification.time.getElapsedTime() > (long) notification.showTime);
    }

    // ---- hover and click (chat open) ----

    private Notification hovered() {
        if (this.mouseX < 0) {
            return null;
        }
        for (Notification notification : this.notifications) {
            if (notification.drawnW > 0 && this.mouseX >= notification.drawnX && this.mouseX <= notification.drawnX + notification.drawnW
                    && this.mouseY >= notification.drawnY && this.mouseY <= notification.drawnY + notification.drawnH) {
                return notification;
            }
        }
        return null;
    }

    /** A hovered toast that is fully in stops its clock where it is. */
    private void holdIfHovered(Notification notification) {
        if (notification == this.hovered() && !leaving(notification)) {
            long elapsed = notification.time.getElapsedTime();
            if (elapsed > ANIMATION_TIME * 2L) {
                notification.time.setElapsedTime(Math.min(elapsed, notification.heldAt < 0 ? elapsed : notification.heldAt));
                notification.heldAt = notification.time.getElapsedTime();
                return;
            }
        }
        notification.heldAt = -1L;
    }

    /** A click at Sigma coordinates: opens the clicked toast's screen; true when a toast used it. */
    public boolean click(int x, int y) {
        this.mouseX = x;
        this.mouseY = y;
        Notification notification = this.hovered();
        if (notification == null || notification.onClick == null) {
            return false;
        }
        Runnable action = notification.onClick;
        notification.time.setElapsedTime((long) notification.showTime - ANIMATION_TIME);
        try {
            action.run();
        } catch (RuntimeException e) {
            Client.logger.error("Toast click failed", e);
        }
        return true;
    }

    /** Chat screens forward the cursor and clicks (Fabric screen events, like the UX pill's). */
    private void registerChatMouse() {
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (mc.level == null) {
                // Menus (after leaving a world): toasts draw over the screen and take clicks, so the end-of-session
                // card shows where you land. The in-world HUD pass does not run here.
                ScreenEvents.afterExtract(screen).register((s, graphics, mx, my, delta) -> {
                    if (Minecraft.getInstance().level != null || this.notifications.isEmpty()) {
                        return;
                    }
                    this.mouseX = sigmaX(mc);
                    this.mouseY = sigmaY(mc);
                    this.tick();
                    SigmaFrame.begin(graphics, false);
                    try {
                        this.render();
                    } finally {
                        SigmaFrame.end();
                    }
                });
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> Minecraft.getInstance().level != null || !this.click(sigmaX(mc), sigmaY(mc)));
                ScreenEvents.remove(screen).register(s -> {
                    this.mouseX = -1;
                    this.mouseY = -1;
                });
                return;
            }
            if (screen instanceof ChatScreen) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !this.click(sigmaX(mc), sigmaY(mc)));
                ScreenEvents.afterExtract(screen).register((s, graphics, mx, my, delta) -> {
                    this.mouseX = sigmaX(mc);
                    this.mouseY = sigmaY(mc);
                });
                ScreenEvents.remove(screen).register(s -> {
                    this.mouseX = -1;
                    this.mouseY = -1;
                });
            }
        });
    }

    private static int sigmaX(Minecraft mc) {
        return (int) (mc.mouseHandler.xpos() * SigmaFrame.getWindowWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
    }

    private static int sigmaY(Minecraft mc) {
        return (int) (mc.mouseHandler.ypos() * SigmaFrame.getWindowHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
    }

    public boolean isRenderingNotification() {
        for (Notification notification : this.notifications) {
            if (this.getAnimation(notification) > 0) {
                return true;
            }
        }
        return false;
    }
}

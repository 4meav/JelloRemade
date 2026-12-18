package com.mentalfrostbyte.jello.managers.util.notifs;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import org.jetbrains.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

/**
 * One event for {@code NotificationManager.post}: what it is about ({@link NoticeKind}), how much it matters, and how
 * it looks on each route. Build with {@link #of} and the chained setters.
 */
public final class Notice {
    public enum Priority {
        LOW, NORMAL,
        /** Shown even with Do Not Disturb on (deaths, your own totem pop). */
        HIGH
    }

    public final NoticeKind kind;
    public final String title;
    public final String detail;
    public Priority priority = Priority.NORMAL;
    /** Toast icon. */
    public Texture icon = Resources.infoIconPNG;
    public int toastMs = Notification.DEFAULT_SHOW_TIME;
    /** Pill look. */
    public UxIcons pillIcon = UxIcons.INFO;
    public int pillColor = UxRender.ACCENT;
    public long pillMs = 2600L;
    /** Chat line (after the Sigma prefix); null: "title: detail". */
    public @Nullable String chatLine;
    /** The sender asked for a chat line itself (a module's own "Chat" switch). */
    public boolean chatRequested;
    /** The pill already shows this event by itself (a goto's result), so the pill route adds nothing. */
    public boolean pillShowsItself;
    /** What a click on the toast opens (chat open), or null. */
    public @Nullable Runnable onClick;
    /** A mark drawn at the toast's right (the Spotify icon beside Spotify content), or null. */
    public Notification.@Nullable Badge badge;

    private Notice(NoticeKind kind, String title, @Nullable String detail) {
        this.kind = kind;
        this.title = title == null ? "" : title;
        this.detail = detail == null ? "" : detail;
    }

    public static Notice of(NoticeKind kind, String title, @Nullable String detail) {
        return new Notice(kind, title, detail);
    }

    public Notice priority(Priority priority) {
        this.priority = priority;
        return this;
    }

    public Notice icon(Texture icon) {
        if (icon != null) {
            this.icon = icon;
        }
        return this;
    }

    public Notice toastMs(int ms) {
        this.toastMs = ms;
        return this;
    }

    public Notice pill(UxIcons icon, int color, long ms) {
        this.pillIcon = icon;
        this.pillColor = color;
        this.pillMs = ms;
        return this;
    }

    public Notice chat(@Nullable String line, boolean requested) {
        this.chatLine = line;
        this.chatRequested = requested;
        return this;
    }

    public Notice pillShowsItself(boolean shows) {
        this.pillShowsItself = shows;
        return this;
    }

    public Notice onClick(@Nullable Runnable action) {
        this.onClick = action;
        return this;
    }
}

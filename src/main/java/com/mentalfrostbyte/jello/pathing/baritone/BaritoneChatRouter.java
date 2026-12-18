package com.mentalfrostbyte.jello.pathing.baritone;

import com.mentalfrostbyte.jello.i18n.JelloText;
import baritone.api.Settings;
import com.mentalfrostbyte.jello.pathing.impl.PathingNotifier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Util;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Routes Baritone's chat output into Jello notifications (W1 card item 4, research 07 §C.3 "Silencing").
 * <p>
 * {@code logger}, {@code toaster} and {@code notifier} are {@code @JavaOnly}: never saved, so they are replaced on
 * every launch. Output of a command the user ran ({@code #...} in chat or {@code .b ...}) still goes to chat for a
 * short window, because multi-line output such as {@code #help} is unreadable as toasts.
 */
final class BaritoneChatRouter {
    /** How long after a command its output keeps going to chat. */
    private static final long COMMAND_WINDOW_MS = 3000L;
    /** Identical messages inside this window are dropped (Baritone repeats "Pausing", "Calculating" a lot). */
    private static final long DEDUPE_MS = 2000L;

    private final Settings settings;
    private Consumer<Component> chatLogger;
    private final Consumer<Component> logger = this::onLog;
    private final BiConsumer<Component, Component> toaster = (title, message) -> PathingNotifier.send("Baritone", message.getString());
    private final BiConsumer<String, Boolean> notifier = (message, error) -> PathingNotifier.send("Baritone", message);
    private long commandWindowUntil;
    private String lastMessage = "";
    private long lastMessageAt;

    BaritoneChatRouter(Settings settings) {
        this.settings = settings;
    }

    void install() {
        if (this.settings.logger.value != this.logger) {
            this.chatLogger = this.settings.logger.value;
            this.settings.logger.value = this.logger;
        }
        this.settings.toaster.value = this.toaster;
        this.settings.notifier.value = this.notifier;
    }

    /** Re-installs if something (a settings reload) put Baritone's defaults back. */
    void ensureInstalled() {
        if (this.settings.logger.value != this.logger) {
            this.install();
        }
    }

    void openCommandWindow() {
        this.commandWindowUntil = Util.getMillis() + COMMAND_WINDOW_MS;
    }

    private void onLog(Component message) {
        long now = Util.getMillis();
        if (now < this.commandWindowUntil && this.chatLogger != null) {
            this.chatLogger.accept(message);
            return;
        }
        String text = stripPrefix(message.getString());
        if (text.isBlank() || (text.equals(this.lastMessage) && now - this.lastMessageAt < DEDUPE_MS)) {
            return;
        }
        this.lastMessage = text;
        this.lastMessageAt = now;
        PathingNotifier.send(isError(message) ? PathingNotifier.baritoneErrorTitle() : "Baritone", text);
    }

    /** Baritone prefixes "[Baritone] " (or a message tag); the notification title already says it. */
    private static String stripPrefix(String text) {
        String trimmed = text.strip();
        int close = trimmed.startsWith("[") ? trimmed.indexOf(']') : -1;
        return close > 0 ? trimmed.substring(close + 1).strip() : trimmed;
    }

    /** Baritone colours errors red ({@code logDirect(msg, ChatFormatting.RED)}). */
    private static boolean isError(Component message) {
        TextColor red = TextColor.fromLegacyFormat(ChatFormatting.RED);
        boolean[] found = {false};
        message.visitUnbounded((style, part) -> {
            if (red != null && red.equals(style.getColor()) && !part.isBlank()) {
                found[0] = true;
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return found[0];
    }
}

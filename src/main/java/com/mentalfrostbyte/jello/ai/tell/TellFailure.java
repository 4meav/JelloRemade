package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.i18n.JelloText;

/**
 * Why a request ended without cards (PLAN.md sections 8 and 15). The line under the box shows {@link #title()} and
 * {@link #detail()} (boards t03, t05e); {@link #getMessage()} is both on one line. None of it holds the key or a
 * stack of causes, so it is safe to log.
 */
public final class TellFailure extends Exception {
    public enum Kind {
        /** Tell Jello is switched off. */
        OFF,
        /** No key saved (Anthropic). */
        NO_KEY,
        /** No model picked, or no address (OpenAI-compatible, Ollama). */
        NOT_SET_UP,
        /** This session's spending cap is reached. */
        CAP_REACHED,
        /** Jello AI can't take jobs now (not in a world, engine not running). */
        NOT_AVAILABLE,
        /** A request is already running. */
        BUSY_SENDING,
        /** Nothing typed. */
        EMPTY,
        /** 401. */
        BAD_KEY,
        /** 402. */
        BILLING,
        /** 403 or 404: the key can't use this model, or there is no such model. */
        NOT_ALLOWED,
        /** 429. */
        RATE_LIMIT,
        /** 500, 502, 503, 504, 529. */
        BUSY,
        /** 400 and anything else. */
        BAD_REQUEST,
        /** No connection, DNS, Ollama not running. */
        OFFLINE,
        /** No answer in time. */
        TIMEOUT,
        /** The model declined. */
        REFUSAL,
        /** The answer hit the output limit. */
        CUT_OFF,
        /** An answer that isn't valid JSON or lacks its parts. */
        UNREADABLE
    }

    private final Kind kind;
    private final String title;
    private final String detail;
    private final int retryAfterSeconds;

    public TellFailure(Kind kind, String title, String detail) {
        this(kind, title, detail, -1);
    }

    public TellFailure(Kind kind, String title, String detail, int retryAfterSeconds) {
        super(join(TellKey.redact(title), TellKey.redact(detail)), null, false, false);
        this.kind = kind;
        this.title = TellKey.redact(title);
        this.detail = TellKey.redact(detail);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    private static String join(String title, String detail) {
        return detail.isEmpty() ? title : title + ". " + detail;
    }

    public Kind kind() {
        return this.kind;
    }

    /** "Anthropic didn't accept your key". */
    public String title() {
        return this.title;
    }

    /** "Check it in Settings › Tell Jello. Nothing was charged.", or "". */
    public String detail() {
        return this.detail;
    }

    /** Seconds the provider asked to wait (429), or -1. */
    public int retryAfterSeconds() {
        return this.retryAfterSeconds;
    }

    /** True when trying again later may work (rate limit, busy, offline, too slow). */
    public boolean temporary() {
        return switch (this.kind) {
            case RATE_LIMIT, BUSY, OFFLINE, TIMEOUT, BUSY_SENDING -> true;
            default -> false;
        };
    }

    // ---- The player's lines ----------------------------------------------------------------------------------

    static TellFailure off() {
        return new TellFailure(Kind.OFF, JelloText.t("ai.tell.error.off", "Tell Jello is off"),
                JelloText.t("ai.tell.error.off.detail", "Turn it on to send what you type to the AI model you picked."));
    }

    static TellFailure noKey() {
        return new TellFailure(Kind.NO_KEY, JelloText.t("ai.tell.error.noKey", "Add your Anthropic API key"),
                JelloText.t("ai.tell.error.noKey.detail", "Or pick another provider in Settings › Tell Jello."));
    }

    static TellFailure noModel() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noModel", "Pick a model"),
                JelloText.t("ai.tell.error.inSettings", "In Settings › Tell Jello."));
    }

    /** Jello's own reader is picked, and this takes a model (Build a module, goals it can't plan). */
    static TellFailure needsModel() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.needsModel", "This needs an AI model"),
                JelloText.t("ai.tell.error.needsModel.detail", "Tell Jello uses its built-in reader. Pick a provider in Settings › Tell Jello."));
    }

    static TellFailure noAddress() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noAddress", "Enter the service's address"),
                JelloText.t("ai.tell.error.noAddress.detail", "In Settings › Tell Jello: https://, or http:// only for this computer."));
    }

    static TellFailure noOllamaModels() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noOllamaModels", "No models installed"),
                JelloText.t("ai.tell.error.noOllamaModels.detail",
                        "Run “ollama pull llama3.1” (or another model with tool calls), then Refresh."));
    }

    static TellFailure capReached(String cap) {
        return new TellFailure(Kind.CAP_REACHED, JelloText.t("ai.tell.error.cap", "You've reached this session's {0} spending cap", cap),
                JelloText.t("ai.tell.error.cap.detail", "Nothing was sent. Raise cap… or wait for the next session."));
    }

    static TellFailure notAvailable(String reason) {
        return new TellFailure(Kind.NOT_AVAILABLE, reason, JelloText.t("ai.tell.error.nothingSent", "Nothing was sent."));
    }

    static TellFailure sending() {
        return new TellFailure(Kind.BUSY_SENDING, JelloText.t("ai.tell.error.sending", "Jello is still reading your last request"), "");
    }

    static TellFailure empty() {
        return new TellFailure(Kind.EMPTY, JelloText.t("ai.tell.error.empty", "Type what Jello should do"), "");
    }

    static TellFailure badKey(String service) {
        return new TellFailure(Kind.BAD_KEY, JelloText.t("ai.tell.error.badKey", "{0} didn't accept your key", service),
                JelloText.t("ai.tell.error.badKey.detail", "Check it in Settings › Tell Jello. Nothing was charged."));
    }

    static TellFailure billing(String service) {
        return new TellFailure(Kind.BILLING, JelloText.t("ai.tell.error.billing", "Your {0} account needs credit", service),
                "Anthropic".equals(service) ? JelloText.t("ai.tell.error.billing.anthropic", "console.anthropic.com › Billing.") : "");
    }

    static TellFailure notAllowed(String modelName) {
        return new TellFailure(Kind.NOT_ALLOWED, JelloText.t("ai.tell.error.notAllowed", "Your key can't use {0}", modelName),
                JelloText.t("ai.tell.error.otherModel", "Pick another model in Settings."));
    }

    static TellFailure noSuchModel(String service, String model) {
        return new TellFailure(Kind.NOT_ALLOWED, JelloText.t("ai.tell.error.noSuchModel", "{0} has no model called {1}", service,
                TellText.oneLine(model, 60)), JelloText.t("ai.tell.error.otherModel", "Pick another model in Settings."));
    }

    static TellFailure rateLimit(int seconds) {
        String detail = seconds > 0
                ? JelloText.t("ai.tell.error.rateLimit.wait", "Try again in {0} s.", seconds)
                : JelloText.t("ai.tell.error.moment", "Try again in a moment.");
        return new TellFailure(Kind.RATE_LIMIT, JelloText.t("ai.tell.error.rateLimit", "Too many requests on your key"), detail, seconds);
    }

    static TellFailure busy(String service) {
        return new TellFailure(Kind.BUSY, JelloText.t("ai.tell.error.busy", "{0} is busy", service),
                JelloText.t("ai.tell.error.moment", "Try again in a moment."));
    }

    static TellFailure badRequest(String service, String providerMessage) {
        return new TellFailure(Kind.BAD_REQUEST, JelloText.t("ai.tell.error.badRequest", "{0} turned the request down", service),
                TellText.oneLine(providerMessage, 120));
    }

    static TellFailure offline(String service) {
        return new TellFailure(Kind.OFFLINE, JelloText.t("ai.tell.error.offline", "Can't reach {0}", service),
                JelloText.t("ai.tell.error.offline.detail", "Check your connection, then try again."));
    }

    static TellFailure ollamaOffline(String address) {
        return new TellFailure(Kind.OFFLINE, JelloText.t("ai.tell.error.ollamaOffline", "Ollama isn't running at {0}", address),
                JelloText.t("ai.tell.error.ollamaOffline.detail", "Start Ollama, then try again."));
    }

    public static TellFailure timeout(String service) {
        return new TellFailure(Kind.TIMEOUT, JelloText.t("ai.tell.error.timeout", "{0} took too long to answer", service),
                JelloText.t("ai.tell.error.again", "Try again."));
    }

    static TellFailure refusal() {
        return new TellFailure(Kind.REFUSAL, JelloText.t("ai.tell.error.refusal", "The model declined this request"),
                JelloText.t("ai.tell.error.refusal.detail", "Try other words."));
    }

    static TellFailure cutOff() {
        return new TellFailure(Kind.CUT_OFF, JelloText.t("ai.tell.error.cutOff", "The answer was cut off"),
                JelloText.t("ai.tell.error.cutOff.detail", "Try a shorter request."));
    }

    public static TellFailure unreadable() {
        return new TellFailure(Kind.UNREADABLE, JelloText.t("ai.tell.error.unreadable", "Jello couldn't read the answer"),
                JelloText.t("ai.tell.error.again", "Try again."));
    }
}

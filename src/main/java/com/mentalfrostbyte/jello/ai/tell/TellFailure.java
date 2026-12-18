package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.i18n.JelloText;

/**
 * Why a request ended without cards (PLAN.md section 8). The message is the line the player reads; it never holds
 * the key or a stack of causes, so it is safe to log.
 */
public final class TellFailure extends Exception {
    public enum Kind {
        /** Tell Jello is switched off. */
        OFF,
        /** No key saved. */
        NO_KEY,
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
        /** 403 or 404: the key can't use this model. */
        NOT_ALLOWED,
        /** 429. */
        RATE_LIMIT,
        /** 500, 504, 529. */
        BUSY,
        /** 400 and anything else. */
        BAD_REQUEST,
        /** No connection, DNS. */
        OFFLINE,
        /** No answer in 30 seconds. */
        TIMEOUT,
        /** stop_reason "refusal". */
        REFUSAL,
        /** stop_reason "max_tokens". */
        CUT_OFF,
        /** An answer that isn't valid JSON or lacks its parts. */
        UNREADABLE
    }

    private final Kind kind;
    private final int retryAfterSeconds;

    public TellFailure(Kind kind, String message) {
        this(kind, message, -1);
    }

    public TellFailure(Kind kind, String message, int retryAfterSeconds) {
        super(TellKey.redact(message), null, false, false);
        this.kind = kind;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Kind kind() {
        return this.kind;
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
        return new TellFailure(Kind.OFF, JelloText.t("ai.tell.error.off", "Tell Jello is off"));
    }

    static TellFailure noKey() {
        return new TellFailure(Kind.NO_KEY, JelloText.t("ai.tell.error.noKey", "Add your Anthropic API key"));
    }

    static TellFailure notAvailable(String reason) {
        return new TellFailure(Kind.NOT_AVAILABLE, reason);
    }

    static TellFailure sending() {
        return new TellFailure(Kind.BUSY_SENDING, JelloText.t("ai.tell.error.sending", "Jello is still reading your last request"));
    }

    static TellFailure empty() {
        return new TellFailure(Kind.EMPTY, JelloText.t("ai.tell.error.empty", "Type what Jello should do"));
    }

    static TellFailure badKey() {
        return new TellFailure(Kind.BAD_KEY, JelloText.t("ai.tell.error.badKey", "Anthropic didn't accept your key. Check it in Settings."));
    }

    static TellFailure billing() {
        return new TellFailure(Kind.BILLING, JelloText.t("ai.tell.error.billing", "Your Anthropic account needs credit (console.anthropic.com › Billing)."));
    }

    static TellFailure notAllowed(String modelName) {
        return new TellFailure(Kind.NOT_ALLOWED, JelloText.t("ai.tell.error.notAllowed", "Your key can't use {0}. Pick another model in Settings.", modelName));
    }

    static TellFailure rateLimit(int seconds) {
        String text = seconds > 0
                ? JelloText.t("ai.tell.error.rateLimitWait", "Too many requests on your key. Try again in {0} s.", seconds)
                : JelloText.t("ai.tell.error.rateLimit", "Too many requests on your key. Try again in a moment.");
        return new TellFailure(Kind.RATE_LIMIT, text, seconds);
    }

    static TellFailure busy() {
        return new TellFailure(Kind.BUSY, JelloText.t("ai.tell.error.busy", "Anthropic is busy. Try again in a moment."));
    }

    static TellFailure badRequest(String providerMessage) {
        String said = TellText.oneLine(providerMessage, 120);
        return new TellFailure(Kind.BAD_REQUEST, said.isEmpty()
                ? JelloText.t("ai.tell.error.badRequestPlain", "Anthropic turned the request down.")
                : JelloText.t("ai.tell.error.badRequest", "Anthropic turned the request down: {0}", said));
    }

    static TellFailure offline() {
        return new TellFailure(Kind.OFFLINE, JelloText.t("ai.tell.error.offline", "Can't reach Anthropic. Check your connection."));
    }

    static TellFailure timeout() {
        return new TellFailure(Kind.TIMEOUT, JelloText.t("ai.tell.error.timeout", "Anthropic took too long to answer. Try again."));
    }

    static TellFailure refusal() {
        return new TellFailure(Kind.REFUSAL, JelloText.t("ai.tell.error.refusal", "The model declined this request."));
    }

    static TellFailure cutOff() {
        return new TellFailure(Kind.CUT_OFF, JelloText.t("ai.tell.error.cutOff", "The answer was cut off. Try a shorter request."));
    }

    static TellFailure unreadable() {
        return new TellFailure(Kind.UNREADABLE, JelloText.t("ai.tell.error.unreadable", "Jello couldn't read the answer."));
    }
}

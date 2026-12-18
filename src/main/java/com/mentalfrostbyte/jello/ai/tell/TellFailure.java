package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.i18n.JelloText;

/**
 * Why a request ended without cards (PLAN.md sections 8 and 15). The message is the line the player reads; it never
 * holds the key or a stack of causes, so it is safe to log.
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

    static TellFailure noModel() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noModel", "Pick a model in Settings"));
    }

    static TellFailure noAddress() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noAddress",
                "Enter the service's address in Settings: https://, or http:// only for this computer"));
    }

    static TellFailure noOllamaModels() {
        return new TellFailure(Kind.NOT_SET_UP, JelloText.t("ai.tell.error.noOllamaModels",
                "No models installed. Run “ollama pull <model>” with a model that supports tools (for example "
                        + "llama3.1), then press Refresh."));
    }

    static TellFailure capReached(String cap) {
        return new TellFailure(Kind.CAP_REACHED, JelloText.t("ai.tell.error.cap",
                "You've reached this session's {0} spending cap", cap));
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

    static TellFailure badKey(String service) {
        return new TellFailure(Kind.BAD_KEY, JelloText.t("ai.tell.error.badKey", "{0} didn't accept your key. Check it in Settings.", service));
    }

    static TellFailure billing(String service) {
        return new TellFailure(Kind.BILLING, "Anthropic".equals(service)
                ? JelloText.t("ai.tell.error.billingAnthropic", "Your Anthropic account needs credit (console.anthropic.com › Billing).")
                : JelloText.t("ai.tell.error.billing", "Your {0} account needs credit.", service));
    }

    static TellFailure notAllowed(String modelName) {
        return new TellFailure(Kind.NOT_ALLOWED, JelloText.t("ai.tell.error.notAllowed", "Your key can't use {0}. Pick another model in Settings.", modelName));
    }

    static TellFailure noSuchModel(String service, String model) {
        return new TellFailure(Kind.NOT_ALLOWED, JelloText.t("ai.tell.error.noSuchModel",
                "{0} has no model called {1}. Pick another model in Settings.", service, TellText.oneLine(model, 60)));
    }

    static TellFailure rateLimit(int seconds) {
        String text = seconds > 0
                ? JelloText.t("ai.tell.error.rateLimitWait", "Too many requests on your key. Try again in {0} s.", seconds)
                : JelloText.t("ai.tell.error.rateLimit", "Too many requests on your key. Try again in a moment.");
        return new TellFailure(Kind.RATE_LIMIT, text, seconds);
    }

    static TellFailure busy(String service) {
        return new TellFailure(Kind.BUSY, JelloText.t("ai.tell.error.busy", "{0} is busy. Try again in a moment.", service));
    }

    static TellFailure badRequest(String service, String providerMessage) {
        String said = TellText.oneLine(providerMessage, 120);
        return new TellFailure(Kind.BAD_REQUEST, said.isEmpty()
                ? JelloText.t("ai.tell.error.badRequestPlain", "{0} turned the request down.", service)
                : JelloText.t("ai.tell.error.badRequest", "{0} turned the request down: {1}", service, said));
    }

    static TellFailure offline(String service) {
        return new TellFailure(Kind.OFFLINE, JelloText.t("ai.tell.error.offline", "Can't reach {0}. Check your connection.", service));
    }

    static TellFailure ollamaOffline(String address) {
        return new TellFailure(Kind.OFFLINE, JelloText.t("ai.tell.error.ollamaOffline",
                "Ollama isn't running at {0}. Start Ollama, then try again.", address));
    }

    static TellFailure timeout(String service) {
        return new TellFailure(Kind.TIMEOUT, JelloText.t("ai.tell.error.timeout", "{0} took too long to answer. Try again.", service));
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

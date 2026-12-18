package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Tell Jello: typed words to Jello AI jobs through the player's own AI key (PLAN.md). One request at a time on the
 * "Jello Tell" thread; everything else (reading the world, parsing, checking, starting jobs) on the client thread.
 * Nothing starts without a click: {@link #send} only makes cards, and {@link #run}, {@link #enqueue}, {@link #runAll}
 * and {@link #enqueueAll} are the clicks.
 */
public final class TellJello {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Tell");
    private static @Nullable TellJello instance;

    /** What the Hub box shows before anything is typed. */
    public enum State {
        /** Switched off (default): "Tell Jello is off" with Turn on…. */
        OFF,
        /** No key saved: "Add your Anthropic API key" with Set up…. */
        NO_KEY,
        /** Jello AI can't take jobs: {@link #unavailableReason()}. */
        NOT_AVAILABLE,
        READY,
        /** A request is out. */
        SENDING
    }

    /** What came of {@link #send}: a plan, or why there is none. */
    public record Answer(@Nullable TellPlan plan, @Nullable TellFailure failure) {
    }

    /** What came of {@link #checkKey}: accepted or not, or why the provider couldn't say. */
    public record KeyCheck(boolean accepted, @Nullable TellFailure failure) {
    }

    private final TellSettings settings;
    private final SecretStore secrets;
    private final TellModel model;
    private final TellWorld world;
    private final Supplier<JelloAi> ai;
    private final Executor worker;
    private final Executor client;

    private boolean sending;
    private int sessionRequests;
    private double sessionCost;

    public TellJello(TellSettings settings, SecretStore secrets, TellModel model, TellWorld world, Supplier<JelloAi> ai,
                     Executor worker, Executor client) {
        this.settings = settings;
        this.secrets = secrets;
        this.model = model;
        this.world = world;
        this.ai = ai;
        this.worker = worker;
        this.client = client;
    }

    /** The game's Tell Jello. Client thread. */
    public static TellJello get() {
        if (instance == null) {
            TellSettings settings = TellSettings.load(FabricLoader.getInstance().getGameDir()
                    .resolve("sigma5").resolve("ai").resolve("tell.json"));
            ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "Jello Tell");
                thread.setDaemon(true);
                return thread;
            });
            // The OS credential store arrives with b5-spotify's vault (PLAN.md section 9); memory until then.
            instance = new TellJello(settings, new MemorySecretStore(),
                    new AnthropicModel(new HttpTransport(), settings::refusalFallback),
                    new GameTellWorld(), JelloAi::get, worker, Minecraft.getInstance()::execute);
        }
        return instance;
    }

    public TellSettings settings() {
        return this.settings;
    }

    public String provider() {
        return this.model.provider();
    }

    // ---- State -------------------------------------------------------------------------------------------------

    public State state() {
        if (!this.settings.enabled()) {
            return State.OFF;
        } else if (!this.hasKey()) {
            return State.NO_KEY;
        } else if (this.sending) {
            return State.SENDING;
        } else if (!this.ai.get().available()) {
            return State.NOT_AVAILABLE;
        }
        return State.READY;
    }

    /** Why Jello AI can't take jobs now ("Not in a world"), or null. */
    public @Nullable String unavailableReason() {
        JelloAi ai = this.ai.get();
        if (ai.available()) {
            return null;
        }
        String reason = ai.unavailableReason();
        return reason != null ? reason : JelloText.t("ai.engine.notRunning", "Jello AI is not running");
    }

    public boolean sending() {
        return this.sending;
    }

    /** Requests answered this session. */
    public int sessionRequests() {
        return this.sessionRequests;
    }

    /** Dollars this session, at list prices ("about"). */
    public double sessionCost() {
        return this.sessionCost;
    }

    // ---- Sending -----------------------------------------------------------------------------------------------

    /**
     * Sends what the player typed. Returns why nothing was sent (off, no key, Jello AI not available, a request
     * already out, nothing typed), or null when the request went out; then {@code done} gets the answer on the client
     * thread. Client thread.
     */
    public @Nullable TellFailure send(String typed, Consumer<Answer> done) {
        String text = TellRequest.cleanText(typed == null ? "" : typed);
        if (text.isEmpty()) {
            return TellFailure.empty();
        }
        if (!this.settings.enabled()) {
            return TellFailure.off();
        }
        if (this.sending) {
            return TellFailure.sending();
        }
        JelloAi ai = this.ai.get();
        if (!ai.available()) {
            String reason = ai.unavailableReason();
            return TellFailure.notAvailable(reason != null ? reason : JelloText.t("ai.engine.notRunning", "Jello AI is not running"));
        }
        String key = this.secrets.read(TellKey.TARGET);
        if (key == null || key.isEmpty()) {
            return TellFailure.noKey();
        }
        TellModels.Model chosen = this.settings.model();
        String message = TellRequest.userMessage(text, GameFacts.of(this.world, this.settings.inventory()));
        this.sending = true;
        try {
            this.worker.execute(() -> {
                Answer answer;
                ModelReply reply = null;
                TellFailure failure = null;
                try {
                    reply = this.model.ask(key, chosen, message);
                } catch (TellFailure e) {
                    failure = e;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failure = TellFailure.timeout();
                } catch (RuntimeException e) {
                    LOG.warn("Tell Jello request failed: {}", e.getClass().getSimpleName());
                    failure = TellFailure.unreadable();
                }
                ModelReply finalReply = reply;
                TellFailure finalFailure = failure;
                this.client.execute(() -> this.finish(text, chosen, finalReply, finalFailure, done));
            });
        } catch (RuntimeException e) {
            this.sending = false;
            return TellFailure.busy();
        }
        return null;
    }

    private void finish(String text, TellModels.Model asked, @Nullable ModelReply reply, @Nullable TellFailure failure,
                        Consumer<Answer> done) {
        this.sending = false;
        if (reply == null) {
            done.accept(new Answer(null, failure != null ? failure : TellFailure.unreadable()));
            return;
        }
        TellModels.Model served = TellModels.byId(reply.model());
        TellModels.Model priced = served != null ? served : asked;
        double cost = TellModels.cost(priced, reply.usage());
        this.sessionRequests++;
        this.sessionCost += cost;

        JelloAi ai = this.ai.get();
        TellParser.Result parsed = new TellParser(this.world, ai).parse(reply);
        List<TellCard> cards = TellChecker.check(parsed.drafts(), ai);
        done.accept(new Answer(new TellPlan(text, cards, parsed.mode(), parsed.notUnderstood(), parsed.leftOut(),
                priced, reply.usage(), cost), null));
    }

    // ---- Clicks ------------------------------------------------------------------------------------------------

    /** Run on card {@code index}: starts it now (the queue stays). Null when the card can't run or already ran. */
    public @Nullable StartResult run(TellPlan plan, int index) {
        return this.click(plan, index, false);
    }

    /** Add to queue on card {@code index}. */
    public @Nullable StartResult enqueue(TellPlan plan, int index) {
        return this.click(plan, index, true);
    }

    /**
     * Run all: the first ready card starts now and the others go in the queue after it; when the player said to wait
     * for the running job, everything goes in the queue. Stops at the first job Jello AI doesn't take (a refusal, or a
     * question about the server's rules), so later jobs never run without the earlier ones. Returns that answer, or
     * null when all were taken.
     */
    public @Nullable StartResult runAll(TellPlan plan) {
        return this.all(plan, plan.mode() == TellParser.StartMode.AFTER_CURRENT_JOB);
    }

    /** Add all to queue. */
    public @Nullable StartResult enqueueAll(TellPlan plan) {
        return this.all(plan, true);
    }

    private @Nullable StartResult all(TellPlan plan, boolean queueAll) {
        boolean first = true;
        for (int i = 0; i < plan.cards().size(); i++) {
            if (!plan.cards().get(i).ready() || plan.done(i)) {
                continue;
            }
            StartResult result = this.click(plan, i, queueAll || !first);
            first = false;
            if (result != null && !result.accepted()) {
                return result;
            }
        }
        return null;
    }

    private @Nullable StartResult click(TellPlan plan, int index, boolean queue) {
        if (index < 0 || index >= plan.cards().size()) {
            return null;
        }
        TellCard card = plan.cards().get(index);
        if (!card.ready() || plan.done(index)) {
            return null;
        }
        JelloAi ai = this.ai.get();
        JobSpec spec = card.spec();
        if (ai.previewSpec() == spec) {
            ai.cancelPreview();
        }
        StartResult result = queue ? ai.enqueue(spec) : ai.start(spec);
        plan.setResult(index, result);
        return result;
    }

    /** The card in focus shows its route: plans it without moving (the facade keeps one preview). */
    public void focus(TellPlan plan, int index) {
        if (index < 0 || index >= plan.cards().size()) {
            return;
        }
        TellCard card = plan.cards().get(index);
        if (card.ready() && !plan.done(index)) {
            this.ai.get().preview(card.spec());
        }
    }

    /** The cards closed: drops their preview, if one is showing. */
    public void close(TellPlan plan) {
        JelloAi ai = this.ai.get();
        JobSpec previewed = ai.previewSpec();
        if (previewed != null && plan.cards().stream().anyMatch(card -> card.spec() == previewed)) {
            ai.cancelPreview();
        }
    }

    // ---- The key -----------------------------------------------------------------------------------------------

    public boolean hasKey() {
        String key = this.secrets.read(TellKey.TARGET);
        return key != null && !key.isEmpty();
    }

    /** "sk-ant-…7e21", or "" with no key. */
    public String maskedKey() {
        return TellKey.mask(this.secrets.read(TellKey.TARGET));
    }

    /** True when the key is kept across restarts. */
    public boolean keyPersistent() {
        return this.secrets.persistent();
    }

    /** Saves a pasted key after the local format check; false when it doesn't look right or the store refused it. */
    public boolean setKey(String pasted) {
        String key = TellKey.clean(pasted);
        return TellKey.looksRight(key) && this.secrets.write(TellKey.TARGET, key);
    }

    public void removeKey() {
        this.secrets.delete(TellKey.TARGET);
    }

    /**
     * "Check key": asks the provider whether it takes the saved key (free). {@code done} gets the answer on the
     * client thread. False when there is no key or a request is out.
     */
    public boolean checkKey(Consumer<KeyCheck> done) {
        String key = this.secrets.read(TellKey.TARGET);
        if (key == null || key.isEmpty() || this.sending) {
            return false;
        }
        this.sending = true;
        this.worker.execute(() -> {
            Boolean ok = null;
            TellFailure failure = null;
            try {
                ok = this.model.checkKey(key);
            } catch (TellFailure e) {
                failure = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failure = TellFailure.timeout();
            } catch (RuntimeException e) {
                failure = TellFailure.unreadable();
            }
            Boolean finalOk = ok;
            TellFailure finalFailure = failure;
            this.client.execute(() -> {
                this.sending = false;
                done.accept(new KeyCheck(finalOk != null && finalOk, finalOk != null ? null : finalFailure));
            });
        });
        return true;
    }
}

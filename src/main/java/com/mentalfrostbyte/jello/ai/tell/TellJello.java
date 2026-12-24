package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.vault.TokenVault;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Tell Jello: typed words to Jello AI jobs through the player's own model: Anthropic, an OpenAI-compatible service or
 * Ollama on this computer (PLAN.md section 15). One request at a time on the
 * "Jello Tell" thread; everything else (reading the world, parsing, checking, starting jobs) on the client thread.
 * Nothing starts without a click: {@link #send} only makes cards, and {@link #run}, {@link #enqueue}, {@link #runAll}
 * and {@link #enqueueAll} are the clicks.
 */
public final class TellJello {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Tell");
    private static @Nullable TellJello instance;
    private static volatile @Nullable Consumer<String> opener;

    /** What the Hub box shows before anything is typed. */
    public enum State {
        /** Switched off (default): "Tell Jello is off" with Turn on…. */
        OFF,
        /** Anthropic with no key saved: "Add your Anthropic API key" with Set up…. */
        NO_KEY,
        /** No model picked (OpenAI-compatible, Ollama): "Pick a model" with Settings…. */
        NOT_SET_UP,
        /** This session's spending cap is reached: "You've reached this session's $1.00 cap" with Raise cap. */
        CAP_REACHED,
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

    /** What came of {@link #refreshOllamaModels}: the installed models, or why there are none. */
    public record ModelList(List<String> models, @Nullable TellFailure failure) {
        public ModelList {
            models = List.copyOf(models);
        }
    }

    private final TellSettings settings;
    private final TokenVault secrets;
    private final Map<TellProvider, TellModel> models;
    private final TellWorld world;
    private final Supplier<JelloAi> ai;
    private final Executor worker;
    private final Executor client;

    private boolean sending;
    /** Guards the session's request count and cost: Build a module counts from its own thread. */
    private final Object costLock = new Object();
    private int sessionRequests;
    private int sessionUnpriced;
    private double sessionCost;
    private List<String> ollamaModels = List.of();

    /** One provider (tests). */
    public TellJello(TellSettings settings, TokenVault secrets, TellModel model, TellWorld world, Supplier<JelloAi> ai,
                     Executor worker, Executor client) {
        this(settings, secrets, Map.of(model.provider(), model), world, ai, worker, client);
    }

    public TellJello(TellSettings settings, TokenVault secrets, Map<TellProvider, TellModel> models, TellWorld world,
                     Supplier<JelloAi> ai, Executor worker, Executor client) {
        this.settings = settings;
        this.secrets = secrets;
        this.models = new EnumMap<>(TellProvider.class);
        this.models.putAll(models);
        this.world = world;
        this.ai = ai;
        this.worker = worker;
        this.client = client;
    }

    /** The game's Tell Jello. Client thread. */
    public static TellJello get() {
        if (instance == null) {
            TellSettings settings = TellSettings.load(JelloFolder.dir().resolve("ai").resolve("tell.json"));
            ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "Jello Tell");
                thread.setDaemon(true);
                return thread;
            });
            Transport transport = new HttpTransport();
            Map<TellProvider, TellModel> models = new EnumMap<>(TellProvider.class);
            models.put(TellProvider.ANTHROPIC, new AnthropicModel(transport, settings::refusalFallback));
            models.put(TellProvider.OPENAI, new OpenAiModel(transport, settings::openaiBase));
            models.put(TellProvider.OLLAMA, new OllamaModel(transport, settings::ollamaBase));
            // Keys live in the shared vault: Windows Credential Manager, or memory where there is none yet.
            TokenVault vault = TokenVault.open("Jello Tell", "Jello: Tell Jello API key");
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()) {
                vault = devKey(vault);
            }
            instance = new TellJello(settings, vault, models, new GameTellWorld(), JelloAi::get,
                    worker, Minecraft.getInstance()::execute);
        }
        return instance;
    }

    /**
     * Development runs only (never a shipped client): with no key saved, the Anthropic key comes from the
     * {@code JELLO_DEV_ANTHROPIC_KEY} environment variable, which {@code tests/visual/new-client-run.sh} loads from the
     * repository's git-ignored {@code .env}. It is never written to the vault, a log or the screen.
     */
    private static TokenVault devKey(TokenVault vault) {
        return new TokenVault() {
            @Override
            public String read(String target) {
                String saved = vault.read(target);
                if (saved == null && TellKey.TARGET.equals(target)) {
                    String env = System.getenv("JELLO_DEV_ANTHROPIC_KEY");
                    return env == null || env.isBlank() ? null : env.strip();
                }
                return saved;
            }

            @Override
            public boolean write(String target, String secret) {
                return vault.write(target, secret);
            }

            @Override
            public boolean delete(String target) {
                return vault.delete(target);
            }

            @Override
            public boolean persistent() {
                return vault.persistent();
            }

            @Override
            public String displayName() {
                return vault.displayName();
            }
        };
    }

    /** Puts {@code tell} in place of the game's Tell Jello (the capture harness's canned model); null goes back. */
    public static void install(@Nullable TellJello tell) {
        instance = tell;
    }

    /**
     * Opens the Jello AI Hub with {@code text} already typed in Tell Jello's box, the caret after it. Nothing is sent
     * until the player presses Enter. When Tell Jello is off or not set up, the box shows what is missing and its
     * button (Turn on…, Set up…) instead, and the words wait in it. For other screens' "Tell Jello: “…”" rows (Spotlight
     * Go to, boards g7/g8). Client thread; does nothing before the client has started.
     */
    public static void openWith(String text) {
        Consumer<String> open = opener;
        if (open != null) {
            open.accept(text.strip());
        }
    }

    /** How {@link #openWith} opens the box: installed by Tell Jello's UI when the client starts. */
    public static void setOpener(@Nullable Consumer<String> open) {
        opener = open;
    }

    public TellSettings settings() {
        return this.settings;
    }

    public TellProvider provider() {
        return this.settings.provider();
    }

    /** "Anthropic", "openrouter.ai", "Ollama": how lines name the service. */
    public String serviceName() {
        TellModel model = this.models.get(this.provider());
        return model != null ? model.serviceName() : this.provider().displayName();
    }

    /** "Haiku 5.5", "llama3.1:8b", or "" when none is picked. */
    public String modelName() {
        String id = this.settings.modelId();
        return id.isEmpty() ? "" : TellModels.displayName(this.provider(), id);
    }

    // ---- State -------------------------------------------------------------------------------------------------

    public State state() {
        if (!this.settings.enabled()) {
            return State.OFF;
        } else if (this.provider().needsKey() && !this.hasKey()) {
            return State.NO_KEY;
        } else if (this.provider() != TellProvider.BUILT_IN
                && (this.settings.modelId().isBlank() || !this.models.containsKey(this.provider()))) {
            return State.NOT_SET_UP;
        } else if (this.sending) {
            return State.SENDING;
        } else if (this.capReached()) {
            return State.CAP_REACHED;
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
        synchronized (this.costLock) {
            return this.sessionRequests;
        }
    }

    /** Requests this session whose cost is unknown (an OpenAI-compatible service without prices). */
    public int sessionUnpriced() {
        synchronized (this.costLock) {
            return this.sessionUnpriced;
        }
    }

    /** Dollars this game session ("about"); what the spending cap counts. Unknown costs count 0. */
    public double sessionCost() {
        synchronized (this.costLock) {
            return this.sessionCost;
        }
    }

    /** True when the provider costs money, there is a cap, and this session has reached it (PLAN.md 15.4). */
    public boolean capReached() {
        Double cap = this.settings.spendCap();
        return this.provider().paid() && cap != null && this.sessionCost() >= cap;
    }

    /** "$1.00", or "No cap". */
    public static String capText(@Nullable Double cap) {
        return cap == null ? JelloText.t("ai.tell.cap.none", "No cap") : String.format(Locale.ROOT, "$%.2f", cap);
    }

    // ---- Sending -----------------------------------------------------------------------------------------------

    /**
     * Sends what the player typed. Returns why nothing was sent (off, not set up, the cap, Jello AI not available, a
     * request already out, nothing typed), or null when the request went out; then {@code done} gets the answer on the
     * client thread. Client thread.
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
        TellProvider provider = this.provider();
        TellModel model = this.models.get(provider);
        String key = this.key(provider);
        if (provider.needsKey() && key == null) {
            return TellFailure.noKey();
        }
        String modelId = this.settings.modelId();
        boolean builtIn = provider == TellProvider.BUILT_IN;
        if (!builtIn && (model == null || modelId.isBlank())) {
            return TellFailure.noModel();
        }
        if (this.capReached()) {
            return TellFailure.capReached(capText(this.settings.spendCap()));
        }
        JelloAi ai = this.ai.get();
        if (!ai.available()) {
            String reason = ai.unavailableReason();
            return TellFailure.notAvailable(reason != null ? reason : JelloText.t("ai.engine.notRunning", "Jello AI is not running"));
        }
        if (builtIn) { // no model, no network, no wait
            this.client.execute(() -> this.finish(text, provider, modelId, new PlainReader(this.world, !ai.legit()).read(text), null, done));
            return null;
        }
        String message = TellRequest.userMessage(text, GameFacts.of(this.world, this.settings.inventory()));
        this.sending = true;
        try {
            this.worker.execute(() -> {
                ModelReply reply = null;
                TellFailure failure = null;
                try {
                    reply = model.ask(key, modelId, message);
                } catch (TellFailure e) {
                    failure = e;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failure = TellFailure.timeout(model.serviceName());
                } catch (RuntimeException e) {
                    LOG.warn("Tell Jello request failed: {}", e.getClass().getSimpleName());
                    failure = TellFailure.unreadable();
                }
                ModelReply finalReply = reply;
                TellFailure finalFailure = failure;
                this.client.execute(() -> this.finish(text, provider, modelId, finalReply, finalFailure, done));
            });
        } catch (RuntimeException e) {
            this.sending = false;
            return TellFailure.busy(model.serviceName());
        }
        return null;
    }

    private void finish(String text, TellProvider provider, String asked, @Nullable ModelReply reply,
                        @Nullable TellFailure failure, Consumer<Answer> done) {
        this.sending = false;
        if (reply == null) {
            done.accept(new Answer(null, failure != null ? failure : TellFailure.unreadable()));
            return;
        }
        TellModels.Cost cost = TellModels.cost(provider, reply.model(), asked, reply.usage(), this.settings);
        String served = reply.model().isBlank() ? asked : reply.model();
        if (provider == TellProvider.ANTHROPIC) {
            TellModels.Model known = TellModels.byId(served);
            served = (known != null ? known : TellModels.orDefault(asked)).id();
        }
        if (provider != TellProvider.BUILT_IN) {
            this.count(cost);
        }

        JelloAi ai = this.ai.get();
        TellParser.Result parsed = new TellParser(this.world, ai).parse(reply);
        List<TellCard> cards = TellChecker.check(parsed.drafts(), ai);
        done.accept(new Answer(new TellPlan(text, cards, parsed.mode(), parsed.notUnderstood(), parsed.leftOut(),
                provider, served, reply.usage(), cost), null));
    }

    private void count(TellModels.Cost cost) {
        synchronized (this.costLock) {
            this.sessionRequests++;
            this.sessionCost += cost.dollars();
            if (!cost.known()) {
                this.sessionUnpriced++;
            }
        }
    }

    // ---- Other features' calls (Build a module) ----------------------------------------------------------------

    /** What came of {@link #call}: the answer, what it cost, and who answered. */
    public record Called(ModelReply reply, TellModels.Cost cost, TellProvider provider, String model) {
    }

    /**
     * Why a {@link #call} can't go out now: Tell Jello off, no key, no model picked, or the spending cap reached; null
     * when it can. Any thread.
     */
    public @Nullable TellFailure callBlocked() {
        if (!this.settings.enabled()) {
            return TellFailure.off();
        }
        TellProvider provider = this.provider();
        if (provider.needsKey() && this.key(provider) == null) {
            return TellFailure.noKey();
        }
        if (provider == TellProvider.BUILT_IN) {
            return TellFailure.needsModel();
        }
        if (!this.models.containsKey(provider) || this.settings.modelId().isBlank()) {
            return TellFailure.noModel();
        }
        if (this.capReached()) {
            return TellFailure.capReached(capText(this.settings.spendCap()));
        }
        return null;
    }

    /**
     * Sends {@code call} through the provider, key and model picked for Tell Jello, and counts its cost toward this
     * session's spending cap like the box's requests. Blocks: call it on a worker thread, never the client thread.
     */
    public Called call(ModelCall call) throws TellFailure, InterruptedException {
        TellFailure blocked = this.callBlocked();
        if (blocked != null) {
            throw blocked;
        }
        TellProvider provider = this.provider();
        TellModel model = this.models.get(provider);
        String modelId = this.settings.modelId();
        ModelReply reply;
        try {
            reply = model.call(this.key(provider), modelId, call);
        } catch (RuntimeException e) {
            LOG.warn("Jello AI request failed: {}", e.getClass().getSimpleName());
            throw TellFailure.unreadable();
        }
        TellModels.Cost cost = TellModels.cost(provider, reply.model(), modelId, reply.usage(), this.settings);
        this.count(cost);
        return new Called(reply, cost, provider, reply.model().isBlank() ? modelId : reply.model());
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

    // ---- Keys --------------------------------------------------------------------------------------------------

    /** True when the current provider has a key saved. */
    public boolean hasKey() {
        return this.hasKey(this.provider());
    }

    public boolean hasKey(TellProvider provider) {
        return this.key(provider) != null;
    }

    /** "sk-ant-…7e21", or "" with no key. */
    public String maskedKey() {
        return this.maskedKey(this.provider());
    }

    public String maskedKey(TellProvider provider) {
        return TellKey.mask(this.key(provider));
    }

    /** True when keys are kept across restarts. */
    public boolean keyPersistent() {
        return this.secrets.persistent();
    }

    /** Where keys are kept, for "kept in Windows Credential Manager". */
    public String keyStoreName() {
        return this.secrets.displayName();
    }

    /** Saves a pasted key for the current provider; false when it doesn't look right or the store refused it. */
    public boolean setKey(String pasted) {
        return this.setKey(this.provider(), pasted);
    }

    public boolean setKey(TellProvider provider, String pasted) {
        String target = TellKey.target(provider);
        String key = TellKey.clean(pasted);
        return target != null && TellKey.looksRight(provider, key) && this.secrets.write(target, key);
    }

    public void removeKey() {
        this.removeKey(this.provider());
    }

    public void removeKey(TellProvider provider) {
        String target = TellKey.target(provider);
        if (target != null) {
            this.secrets.delete(target);
        }
    }

    /** Takes every saved key, and anything that looks like one, out of a text: what a page may show of a request. */
    public UnaryOperator<String> keyHider() {
        List<String> keys = new ArrayList<>();
        for (TellProvider provider : TellProvider.values()) {
            String key = this.key(provider);
            if (key != null) {
                keys.add(key);
            }
        }
        return text -> {
            String out = text;
            for (String key : keys) {
                out = out.replace(key, "…");
            }
            return TellKey.redact(out);
        };
    }

    private @Nullable String key(TellProvider provider) {
        String target = TellKey.target(provider);
        String key = target == null ? null : this.secrets.read(target);
        return key == null || key.isEmpty() ? null : key;
    }

    /**
     * "Check key" (Ollama: "Check"): asks the current provider whether it takes the saved key, or for Ollama whether it
     * is running. Free. {@code done} gets the answer on the client thread. False when Anthropic has no key or a request
     * is out.
     */
    public boolean checkKey(Consumer<KeyCheck> done) {
        TellProvider provider = this.provider();
        TellModel model = this.models.get(provider);
        String key = this.key(provider);
        if (model == null || (provider.needsKey() && key == null) || this.sending) {
            return false;
        }
        this.sending = true;
        this.worker.execute(() -> {
            Boolean ok = null;
            TellFailure failure = null;
            try {
                ok = model.checkKey(key);
            } catch (TellFailure e) {
                failure = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failure = TellFailure.timeout(model.serviceName());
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

    // ---- Ollama's models ---------------------------------------------------------------------------------------

    /** The models Ollama listed at the last Refresh. */
    public List<String> ollamaModels() {
        return this.ollamaModels;
    }

    /**
     * Refresh: asks Ollama which models are installed ({@code GET /api/tags}); never pulls one. When none is picked
     * yet, the first installed model is picked. With none installed, the failure says how to get one. False when a
     * request is out.
     */
    public boolean refreshOllamaModels(Consumer<ModelList> done) {
        if (!(this.models.get(TellProvider.OLLAMA) instanceof OllamaModel ollama) || this.sending) {
            return false;
        }
        this.sending = true;
        this.worker.execute(() -> {
            List<String> found = List.of();
            TellFailure failure = null;
            try {
                found = ollama.installedModels();
                if (found.isEmpty()) {
                    failure = TellFailure.noOllamaModels();
                }
            } catch (TellFailure e) {
                failure = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failure = TellFailure.timeout(OllamaModel.SERVICE);
            } catch (RuntimeException e) {
                failure = TellFailure.unreadable();
            }
            List<String> finalFound = found;
            TellFailure finalFailure = failure;
            this.client.execute(() -> {
                this.sending = false;
                this.ollamaModels = List.copyOf(finalFound);
                if (!finalFound.isEmpty() && this.settings.ollamaModel().isBlank()) {
                    this.settings.setOllamaModel(finalFound.get(0));
                }
                done.accept(new ModelList(finalFound, finalFailure));
            });
        });
        return true;
    }
}

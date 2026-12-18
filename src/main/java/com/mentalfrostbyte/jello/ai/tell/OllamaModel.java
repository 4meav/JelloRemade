package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A model on this computer through Ollama (PLAN.md section 15.1): no key, no cost. Requests go to Ollama's
 * OpenAI-compatible endpoint ({@code {base}/v1/chat/completions}) with 120 s to answer, since local models on a CPU are
 * slow. The model is picked from the installed ones ({@code GET {base}/api/tags}); Jello never pulls a model.
 */
public final class OllamaModel implements TellModel {
    public static final String DEFAULT_BASE = "http://127.0.0.1:11434";
    static final String SERVICE = "Ollama";
    static final Duration TIMEOUT = Duration.ofSeconds(120);
    static final Duration TAGS_TIMEOUT = Duration.ofSeconds(10);

    private final Supplier<@Nullable String> base;
    private final OpenAiModel chat;

    public OllamaModel(Transport transport, Supplier<@Nullable String> base) {
        this(transport, base, Thread::sleep);
    }

    public OllamaModel(Transport transport, Supplier<@Nullable String> base, AnthropicModel.Sleeper sleeper) {
        this.base = base;
        this.chat = new OpenAiModel(transport, () -> {
            String clean = TellAddress.clean(base.get());
            return clean == null ? null : clean + "/v1";
        }, sleeper, TellProvider.OLLAMA, TIMEOUT, () -> SERVICE,
                service -> TellFailure.ollamaOffline(TellAddress.shown(base.get())));
    }

    @Override
    public TellProvider provider() {
        return TellProvider.OLLAMA;
    }

    @Override
    public String serviceName() {
        return SERVICE;
    }

    @Override
    public ModelReply ask(@Nullable String key, String model, String userMessage) throws TellFailure, InterruptedException {
        return this.chat.ask(null, model, userMessage);
    }

    @Override
    public ModelReply call(@Nullable String key, String model, ModelCall call) throws TellFailure, InterruptedException {
        return this.chat.call(null, model, call);
    }

    /** True when Ollama answers; there is no key. */
    @Override
    public boolean checkKey(@Nullable String key) throws TellFailure, InterruptedException {
        this.installedModels();
        return true;
    }

    /** The installed models' names, as Ollama lists them ("llama3.1:8b"). Empty when none are installed. */
    public List<String> installedModels() throws TellFailure, InterruptedException {
        URI uri = TellAddress.resolve(this.base.get(), "/api/tags");
        if (uri == null) {
            throw TellFailure.noAddress();
        }
        Transport.Response response = this.exchangeTags(uri);
        if (response.status() != 200) {
            throw TellFailure.busy(SERVICE);
        }
        try {
            JsonElement root = JsonParser.parseString(response.body());
            JsonElement models = root.isJsonObject() ? root.getAsJsonObject().get("models") : null;
            if (models == null || !models.isJsonArray()) {
                throw TellFailure.unreadable();
            }
            return OpenAiModel.stringsAt(models.getAsJsonArray(), "name").stream().sorted().distinct().toList();
        } catch (JsonParseException | IllegalStateException e) {
            throw TellFailure.unreadable();
        }
    }

    private Transport.Response exchangeTags(URI uri) throws TellFailure, InterruptedException {
        return this.chat.exchangeWith(uri, TAGS_TIMEOUT, Map.of());
    }
}

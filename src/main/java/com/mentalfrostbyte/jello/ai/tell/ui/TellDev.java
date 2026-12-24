package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.tell.GameTellWorld;
import com.mentalfrostbyte.jello.ai.tell.OllamaModel;
import com.mentalfrostbyte.jello.ai.tell.TellDevModel;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellKey;
import com.mentalfrostbyte.jello.ai.tell.TellModel;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.ai.tell.TellWorld;
import com.mentalfrostbyte.jello.ai.tell.Transport;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tell Jello's capture harness, driven by the capture runner's {@code tell} command. Nothing here reaches a provider or
 * uses a real key:
 * <ul>
 *   <li>{@code tell fake [player…]}: Tell Jello on, with {@link TellDevModel}'s canned answers, a made-up key in
 *       memory, and the named players counted as online.</li>
 *   <li>{@code tell off}: Tell Jello off (the box says so).</li>
 *   <li>{@code tell text <words>}: the words in the box with the caret after them (board t01).</li>
 *   <li>{@code tell send <words>}: the words sent as if Enter was pressed (boards t02 and t03).</li>
 *   <li>{@code tell real}: back to the game's own Tell Jello.</li>
 *   <li>{@code tell open <words>}: {@link TellJello#openWith}, as another screen's "Tell Jello: “…”" row calls it.</li>
 *   <li>{@code tell nokey}: the Anthropic key taken out again.</li>
 *   <li>{@code tell provider anthropic|openai|ollama}: that provider, filled in as boards t05b–d show it.</li>
 *   <li>{@code tell noprices}: the OpenAI-compatible service's prices taken out (cost unknown).</li>
 *   <li>{@code tell ollama up|down}: whether the made-up Ollama answers; {@code tell refresh} asks it for models.</li>
 *   <li>{@code tell firstuse [paste]}: the first-use sheet, optionally with the made-up key pasted (board t04b).</li>
 *   <li>{@code tell settings}: Settings › Tell Jello; {@code tell check} checks the key there (boards t05b–d).</li>
 *   <li>{@code tell capmenu}: Raise cap…'s menu; {@code tell clear}: the cards or the line closed (board t05e).</li>
 *   <li>{@code tell build [words]}: Build a module, sending the words if given (board mb01); {@code tell build
 *       say <words>} sends to the one showing; {@code tell build on|script|sent|copy|done|change|notnow} presses that
 *       card button or link, {@code rest|again|keep|rules|setup} one of board mb02's; {@code tell build new} forgets the last build;
 *       {@code tell build fault slow|check|tests|none} makes the scripts after it go wrong.</li>
 * </ul>
 */
public final class TellDev {
    /** A made-up key in the right shape, so the box counts as set up. It reaches no provider. */
    private static final String DEV_KEY = "sk-ant-dev-" + "0".repeat(40);
    /** The same for the OpenAI-compatible service. */
    private static final String DEV_OPENAI_KEY = "sk-or-dev-" + "0".repeat(24);
    /** The made-up Ollama's models (board t05d). */
    private static final String TAGS = "{\"models\":[{\"name\":\"llama3.1:8b\"},{\"name\":\"qwen3:8b\"},{\"name\":\"mistral-nemo:12b\"}]}";
    private static boolean ollamaUp = true;

    private TellDev() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        switch (a[0]) {
            case "fake" -> fake(rest.isBlank() ? List.of() : List.of(rest.trim().split("\\s+")));
            case "home" -> { // "home x y z": a Home waypoint in the overworld (goal tests that end with Go home)
                String[] p = rest.trim().split("\\s+");
                var store = com.mentalfrostbyte.jello.waypoint.WaypointStore.current();
                // The only home: the boards' sample places carry one too.
                for (var w : List.copyOf(store.all())) {
                    if (w.name().equalsIgnoreCase("home") || com.mentalfrostbyte.jello.waypoint.WaypointIcons.HOME.equals(w.icon())) {
                        store.remove(w.id());
                    }
                }
                store.add(com.mentalfrostbyte.jello.waypoint.Waypoint.create("Home",
                        new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])), Level.OVERWORLD,
                        com.mentalfrostbyte.jello.util.client.render.theme.WaypointColors.GRAY.color, com.mentalfrostbyte.jello.waypoint.WaypointIcons.HOME,
                        com.mentalfrostbyte.jello.waypoint.Waypoint.Type.MANUAL));
            }
            case "off" -> TellJello.get().settings().setEnabled(false);
            case "on" -> TellJello.get().settings().setEnabled(true);
            case "text" -> TellBox.get().type(rest);
            case "send" -> TellBox.get().send(rest);
            case "open" -> TellJello.openWith(rest);
            case "real" -> TellJello.install(null);
            case "nokey" -> TellJello.get().removeKey(TellProvider.ANTHROPIC);
            case "provider" -> provider(rest.trim());
            case "noprices" -> TellJello.get().settings().setOpenaiPrices(null, null);
            case "ollama" -> ollamaUp = !"down".equals(rest.trim());
            case "refresh" -> TellJello.get().refreshOllamaModels(list -> {
            });
            case "firstuse" -> {
                TellFirstUse.open();
                if ("paste".equals(rest.trim())) {
                    TellFirstUse.pasteForCapture(DEV_KEY);
                }
            }
            case "settings" -> TellSettingsPage.open();
            case "check" -> TellSettingsPage.get().checkKey();
            case "capmenu" -> TellCapMenu.open();
            case "clear" -> TellBox.get().clearSheet();
            case "rungoal" -> { // Run overnight on the goal card of the last answer
                com.mentalfrostbyte.jello.ai.tell.TellPlan plan = TellBox.get().lastPlan();
                int goal = plan == null ? -1 : TellGoalCard.goalIndex(plan, java.util.Set.of());
                org.slf4j.LoggerFactory.getLogger("Jello").info("[tell] rungoal: {}", goal < 0 ? "no goal card" : TellJello.get().run(plan, goal));
            }
            case "build" -> build(rest);
            default -> {
            }
        }
    }

    private static void build(String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        BuildScreen screen = Minecraft.getInstance().gui.screen() instanceof BuildScreen b ? b : null;
        switch (a[0]) {
            case "say" -> {
                if (screen != null) {
                    screen.devSend(rest);
                }
            }
            case "on" -> press(screen, BuildStage.Action.SWITCH_ON);
            case "script" -> press(screen, BuildStage.Action.SHOW_SCRIPT);
            case "sent" -> press(screen, BuildStage.Action.SHOW_SENT);
            case "copy" -> {
                if (screen != null) {
                    screen.devCopied();
                }
            }
            case "done" -> press(screen, BuildStage.Action.DONE);
            case "change" -> press(screen, BuildStage.Action.CHANGE);
            case "notnow" -> press(screen, BuildStage.Action.NOT_NOW);
            case "rest" -> press(screen, BuildStage.Action.BUILD_REST);
            case "again" -> press(screen, BuildStage.Action.TRY_AGAIN);
            case "keep" -> press(screen, BuildStage.Action.KEEP_OFF);
            case "rules" -> press(screen, BuildStage.Action.SEE_RULES);
            case "setup" -> {
                if (screen != null) {
                    screen.devSetUp();
                }
            }
            case "fault" -> TellDevModel.fault(TellDevModel.Fault.valueOf(rest.trim().toUpperCase(Locale.ROOT)));
            case "new" -> BuildScreen.forget();
            default -> BuildScreen.open(arg.isBlank() ? null : arg.trim());
        }
    }

    private static void press(@Nullable BuildScreen screen, BuildStage.Action action) {
        if (screen != null) {
            screen.devPress(action);
        }
    }

    private static void fake(List<String> players) {
        TellSettings settings = new TellSettings(null);
        settings.setEnabled(true);
        MemoryVault vault = new MemoryVault();
        vault.write(TellKey.TARGET, DEV_KEY);
        Map<TellProvider, TellModel> models = new EnumMap<>(TellProvider.class);
        models.put(TellProvider.ANTHROPIC, new TellDevModel());
        models.put(TellProvider.OPENAI, new TellDevModel(TellProvider.OPENAI, "openrouter.ai"));
        models.put(TellProvider.OLLAMA, new OllamaModel(new DevOllama(), settings::ollamaBase, millis -> {
        }));
        ollamaUp = true;
        TellJello tell = new TellJello(settings, vault, models, new DevWorld(new GameTellWorld(), players),
                JelloAi::get, Runnable::run, Minecraft.getInstance()::execute);
        TellJello.install(tell);
    }

    private static void provider(String name) {
        TellJello tell = TellJello.get();
        TellSettings settings = tell.settings();
        switch (name) {
            case "openai" -> {
                settings.setProvider(TellProvider.OPENAI);
                settings.setOpenaiBase("https://openrouter.ai/api/v1");
                settings.setOpenaiModel("meta-llama/llama-3.3-70b-instruct");
                settings.setOpenaiPrices(0.12, 0.30);
                tell.setKey(TellProvider.OPENAI, DEV_OPENAI_KEY);
            }
            case "ollama" -> {
                settings.setProvider(TellProvider.OLLAMA);
                settings.setOllamaModel("");
            }
            case "builtin" -> settings.setProvider(TellProvider.BUILT_IN);
            default -> settings.setProvider(TellProvider.ANTHROPIC);
        }
    }

    /** A made-up Ollama on this computer: lists three models, or isn't running. Nothing goes over the network. */
    private static final class DevOllama implements Transport {
        @Override
        public Response send(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout)
                throws IOException {
            if (!ollamaUp) {
                throw new ConnectException("not running");
            }
            if (uri.getPath().endsWith("/api/tags")) {
                return new Response(200, Map.of(), TAGS);
            }
            return new Response(503, Map.of(), "{}");
        }
    }

    /** The game's world, with a few more players online (the capture world has nobody else in it). */
    private record DevWorld(TellWorld game, List<String> players) implements TellWorld {
        @Override
        public @Nullable Place chest(boolean take, List<String> items) {
            return this.game.chest(take, items);
        }

        @Override
        public ResourceKey<Level> dimension() {
            return this.game.dimension();
        }

        @Override
        public List<Place> places() {
            return this.game.places();
        }

        @Override
        public List<String> recentPlaces() {
            return this.game.recentPlaces();
        }

        @Override
        public BlockKind blockKind(String blockId) {
            return this.game.blockKind(blockId);
        }

        @Override
        public String blockName(String blockId) {
            return this.game.blockName(blockId);
        }

        @Override
        public EntityKind entityKind(String entityId) {
            return this.game.entityKind(entityId);
        }

        @Override
        public String entityName(String entityId) {
            return this.game.entityName(entityId);
        }

        @Override
        public List<String> onlinePlayers() {
            List<String> online = new ArrayList<>(this.game.onlinePlayers());
            online.addAll(this.players);
            return online;
        }

        @Override
        public String selfName() {
            return this.game.selfName();
        }

        @Override
        public int minY() {
            return this.game.minY();
        }

        @Override
        public int maxY() {
            return this.game.maxY();
        }

        @Override
        public BlockPos feet() {
            return this.game.feet();
        }

        @Override
        public Direction facing() {
            return this.game.facing();
        }

        @Override
        public @Nullable String inventorySummary() {
            return this.game.inventorySummary();
        }
    }
}

package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The installed scripts: the files in Jello's config folder ({@code sigma5/modules/*.jello}) and their modules. Watches
 * the folder once a second: a change to a script's blocks reloads it in place; a new script, a removed one, or a changed
 * name, category or setting rebuilds Jello's module list as a plugin change does. Client thread only.
 */
public final class ScriptLibrary implements ScriptEngine.Store {
    private static final ScriptLibrary INSTANCE = new ScriptLibrary();
    private static final int MAX_FILES = 64;
    private static final long MAX_BYTES = 64 * 1024;
    private static final int SCAN_TICKS = 20;

    /** One script file: its last good version runs while a newer one has problems. */
    private static final class Entry {
        final String id;
        final Path file;
        String source;
        ScriptChecker.@Nullable Program program;
        @Nullable String problem;
        String name;
        String category;

        Entry(String id, Path file, String source, String name, String category) {
            this.id = id;
            this.file = file;
            this.source = source;
            this.name = name;
            this.category = category;
        }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, ScriptModule> live = new LinkedHashMap<>();
    private final Map<String, Integer> slots = new HashMap<>();
    private final Set<String> huds = new HashSet<>();
    private Map<Path, String> seen = Map.of();
    private boolean listening;
    private boolean scanned;
    private int tick;

    private ScriptLibrary() {
    }

    static ScriptLibrary get() {
        return INSTANCE;
    }

    /**
     * The registry hook ({@code ModuleRegistry.create}): the script modules for {@code mode}, new instances each time.
     * None in No Addons. A script whose name an {@code others} module has is left out, with that as its problem.
     */
    public static List<Module> modulesFor(ClientMode mode, Collection<Module> others) {
        return INSTANCE.build(mode, others);
    }

    private List<Module> build(ClientMode mode, Collection<Module> others) {
        this.listen();
        if (!this.scanned) {
            this.scan();
        }
        this.live.clear();
        Set<String> hudsNow = new HashSet<>();
        List<Module> out = new ArrayList<>();
        if (mode == ClientMode.JELLO || mode == ClientMode.LEGIT) {
            Set<String> taken = new HashSet<>();
            for (Module m : others) {
                taken.add(m.getName().toLowerCase(Locale.ROOT));
            }
            for (Entry e : this.entries.values()) {
                if (e.program == null) {
                    continue;
                }
                if (taken.contains(e.program.name().toLowerCase(Locale.ROOT))) {
                    e.problem = nameTaken(e.program.name());
                    continue;
                }
                Integer slot = this.slot(e.id);
                if (slot == null) {
                    e.problem = tooMany();
                    continue;
                }
                ScriptModule module = ScriptSlots.create(slot, e.program);
                taken.add(e.program.name().toLowerCase(Locale.ROOT));
                this.live.put(e.id, module);
                out.add(module);
                ScriptHud hud = new ScriptHud(module);
                HudRegistry.register(hud);
                hudsNow.add(hud.id());
            }
        }
        for (String old : this.huds) {
            if (!hudsNow.contains(old)) {
                HudRegistry.unregister(old);
            }
        }
        this.huds.clear();
        this.huds.addAll(hudsNow);
        return out;
    }

    private @Nullable Integer slot(String id) {
        Integer have = this.slots.get(id);
        if (have != null) {
            return have;
        }
        Set<Integer> used = new HashSet<>(this.slots.values());
        for (int i = 0; i < ScriptSlots.COUNT; i++) {
            if (!used.contains(i)) {
                this.slots.put(id, i);
                return i;
            }
        }
        return null;
    }

    private void listen() {
        if (this.listening) {
            return;
        }
        this.listening = true;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++this.tick % SCAN_TICKS == 0) {
                this.watch();
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                this.chat(message.getString());
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, timestamp) -> this.chat(message.getString()));
    }

    private void chat(String message) {
        for (ScriptModule m : List.copyOf(this.live.values())) {
            m.onChat(message);
        }
    }

    // ---- files -----------------------------------------------------------------------------------------------------

    static Path folder() {
        return Client.getInstance().file.toPath().resolve("modules");
    }

    /** What the folder holds now: each file's size and time, to tell when something changed. */
    private static Map<Path, String> signature() {
        Path folder = folder();
        if (!Files.isDirectory(folder)) {
            return Map.of();
        }
        Map<Path, String> out = new HashMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path p : files.filter(ScriptLibrary::isScript).limit(MAX_FILES).toList()) {
                out.put(p, Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis());
            }
        } catch (IOException e) {
            Client.logger.warn("Could not list {}", folder, e);
        }
        return out;
    }

    private static boolean isScript(Path p) {
        return Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jello");
    }

    private void watch() {
        Map<Path, String> now = signature();
        if (!now.equals(this.seen)) {
            this.reload();
        }
    }

    /** Reads the folder again; rebuilds the module list when the set of modules or their shape changed. */
    private void reload() {
        Map<String, String> before = this.shapes();
        this.scan();
        Map<String, String> after = this.shapes();
        ClientMode mode = Client.getInstance().clientMode;
        boolean running = Client.getInstance().moduleManager != null && (mode == ClientMode.JELLO || mode == ClientMode.LEGIT);
        if (!before.equals(after) && running) {
            Client client = Client.getInstance();
            client.saveClientData();
            client.setupClient(mode);
            return;
        }
        for (Map.Entry<String, ScriptModule> m : this.live.entrySet()) {
            Entry e = this.entries.get(m.getKey());
            if (e != null && e.program != null && e.program != m.getValue().program) {
                m.getValue().reload(e.program);
            }
        }
    }

    /** What makes a module itself, per script: a change here needs a new module (name, category, settings). */
    private Map<String, String> shapes() {
        Map<String, String> out = new HashMap<>();
        for (Entry e : this.entries.values()) {
            if (e.program == null) {
                continue;
            }
            StringBuilder s = new StringBuilder(e.program.name()).append('|').append(e.program.category());
            for (ScriptChecker.SettingInfo info : e.program.settings().values()) {
                ScriptModules.Setting v = info.view();
                s.append('|').append(v.id()).append(':').append(v.kind()).append(':').append(v.label()).append(':').append(v.defaultValue())
                        .append(':').append(v.min()).append(':').append(v.max()).append(':').append(v.step()).append(':').append(v.choices());
            }
            out.put(e.id, s.toString());
        }
        return out;
    }

    private void scan() {
        this.scanned = true;
        this.seen = signature();
        Map<Path, Entry> previous = new HashMap<>();
        for (Entry e : this.entries.values()) {
            previous.put(e.file, e);
        }
        this.entries.clear();
        List<Path> files = new ArrayList<>(this.seen.keySet());
        files.sort(null);
        for (Path file : files) {
            String source;
            try {
                if (Files.size(file) > MAX_BYTES) {
                    continue;
                }
                source = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Could not read script {}", file.getFileName(), e);
                continue;
            }
            List<ScriptModules.Problem> problems = new ArrayList<>();
            ScriptChecker.Partial partial = ScriptChecker.partial(source, problems);
            Entry old = previous.get(file);
            ScriptChecker.Program program = problems.isEmpty() ? ScriptChecker.check(source, new ArrayList<>()) : null;
            String stem = file.getFileName().toString();
            stem = stem.substring(0, stem.length() - ".jello".length());
            String id = program != null ? program.id() : old != null && old.program != null ? old.id : partial.id() != null ? partial.id() : ScriptChecker.id(stem);
            if (this.entries.containsKey(id)) {
                Client.logger.warn("Script {} names a module another script already has", file.getFileName());
                continue;
            }
            String name = program != null ? program.name() : partial.name() != null ? partial.name() : stem;
            String category = program != null ? program.category() : partial.category() != null ? partial.category() : "Misc";
            Entry e = new Entry(id, file, source, name, category);
            if (program != null) {
                e.program = program;
            } else {
                // The last good version keeps running; the problem says why the new one doesn't.
                e.program = old != null && old.id.equals(id) ? old.program : null;
                ScriptModules.Problem first = problems.get(0);
                e.problem = JelloText.t("script.library.problem", "Line {0}: {1}", first.line(), first.message());
            }
            this.entries.put(id, e);
        }
        this.slots.keySet().retainAll(this.entries.keySet());
    }

    void problem(String id, @Nullable String problem) {
        Entry e = this.entries.get(id);
        if (e != null) {
            e.problem = problem;
        }
    }

    // ---- the store -------------------------------------------------------------------------------------------------

    @Override
    public ScriptModules.Install install(ScriptChecker.Program program, String source) {
        if (!this.scanned) {
            this.scan();
        }
        Client client = Client.getInstance();
        if (client.moduleManager != null) {
            for (Module m : client.moduleManager.getModules()) {
                if (!(m instanceof ScriptModule) && m.getName().equalsIgnoreCase(program.name())) {
                    return new ScriptModules.Install(null, List.of(), nameTaken(program.name()));
                }
            }
        }
        Entry existing = this.entries.get(program.id());
        if (existing == null && this.entries.size() >= ScriptSlots.COUNT) {
            return new ScriptModules.Install(null, List.of(), tooMany());
        }
        Path file = existing != null ? existing.file : folder().resolve(program.id() + ".jello");
        String text = source.replace("\r\n", "\n");
        if (!text.endsWith("\n")) {
            text += "\n";
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Client.logger.warn("Could not save script {}", file.getFileName(), e);
            return new ScriptModules.Install(null, List.of(), JelloText.t("script.install.writeFailed", "Couldn't save the script: {0}",
                    Objects.toString(e.getMessage(), e.getClass().getSimpleName())));
        }
        this.reload();
        return new ScriptModules.Install(program.id(), List.of(), null);
    }

    @Override
    public boolean remove(String id) {
        if (!this.scanned) {
            this.scan();
        }
        Entry e = this.entries.get(id);
        if (e == null) {
            return false;
        }
        ScriptModule module = this.live.get(id);
        if (module != null && module.isEnabled()) {
            module.setState(false);
        }
        try {
            Files.deleteIfExists(e.file);
        } catch (IOException ex) {
            Client.logger.warn("Could not delete script {}", e.file.getFileName(), ex);
            return false;
        }
        this.reload();
        return true;
    }

    @Override
    public List<ScriptModules.Installed> installed() {
        if (!this.scanned) {
            this.scan();
        }
        List<ScriptModules.Installed> out = new ArrayList<>();
        for (Entry e : this.entries.values()) {
            ScriptModule module = this.live.get(e.id);
            String problem = e.problem;
            if (module == null && problem == null) {
                problem = Client.getInstance().clientMode == ClientMode.NOADDONS ? noAddons() : null;
            }
            if (module != null && problem == null && ServerLocks.locked(module)) {
                problem = module.offHere();
            }
            out.add(new ScriptModules.Installed(e.id, e.name, e.category, module != null && module.isEnabled(), e.source, problem));
        }
        out.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return List.copyOf(out);
    }

    @Override
    public boolean setEnabled(String id, boolean on) {
        ScriptModule module = this.live.get(id);
        if (module == null) {
            if (Client.getInstance().clientMode == ClientMode.NOADDONS) {
                this.problem(id, noAddons());
            }
            return false;
        }
        if (on) {
            // installed() says why, while the player is on that server.
            if (module.offHere() != null) {
                return false;
            }
            this.problem(id, null);
        }
        module.setEnabled(on);
        return module.isEnabled() == on;
    }

    private static String nameTaken(String name) {
        return JelloText.t("script.install.nameTaken", "Jello already has a module called {0}: give this one another name", name);
    }

    private static String tooMany() {
        return JelloText.t("script.install.tooMany", "Jello runs at most {0} script modules: remove one first", ScriptSlots.COUNT);
    }

    private static String noAddons() {
        return JelloText.t("script.install.noAddons", "Script modules are off in No Addons");
    }
}

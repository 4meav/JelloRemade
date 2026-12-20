package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Jello Legit on a server whose rules ban a module ({@link ServerRules}): the module is off while you are there and cannot be
 * turned on, and comes back when you leave. The profile is not changed: a locked module the player had on is saved as on.
 * Unclear modules stay on (the ClickGUI marks them). The first join of a server with rules on file shows a toast, again only
 * when its entry changes. Jello mode ignores all of this, but for script modules ({@link Ruled}). Client thread only.
 */
public final class ServerLocks {
    private static final String MARKS = "legitRuleMarks";
    private static final String SEEN = "legitRulesSeen";

    private static boolean installed;
    /** True from a multiplayer join in Jello Legit until the connection closes. */
    private static boolean active;
    private static ServerRules.@Nullable Server here;
    private static final Map<Module, ServerRules.@Nullable Verdict> VERDICTS = new HashMap<>();
    /** Locked modules the player has on: switched back on as they leave. */
    private static final Set<Module> WANTED = new LinkedHashSet<>();
    private static boolean toastPending;

    private ServerLocks() {
    }

    /** Registers the join and leave listeners once (from the profile manager, with the profile switcher's). */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> onClientThread(mc, () -> onJoin(mc)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> onClientThread(mc, ServerLocks::onLeave));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (toastPending && mc.level != null && mc.player != null && !(mc.gui.screen() instanceof LevelLoadingScreen)) {
                toastPending = false;
                toast();
            }
        });
    }

    private static void onClientThread(Minecraft mc, Runnable action) {
        if (mc.isSameThread()) {
            action.run();
        } else {
            mc.execute(action);
        }
    }

    static void onJoin(Minecraft mc) {
        ServerData server = mc.getCurrentServer();
        join(mc.hasSingleplayerServer() || server == null ? null : server.ip);
    }

    /** For dev shots: acts as if the player joined {@code address} (no connection); null leaves. Shows the toast again. */
    public static void devJoin(@Nullable String address) {
        forgetSeen();
        join(address);
    }

    private static void join(@Nullable String address) {
        onLeave();
        here = address == null ? null : ServerRules.server(address);
        if (Client.getInstance().clientMode != ClientMode.LEGIT || address == null) {
            return;
        }
        active = true;
        for (Module module : modules()) {
            if (module.enabled && !(module instanceof Ruled) && locked(module)) {
                module.setState(false);
                WANTED.add(module);
            }
        }
        toastPending = here != null && seenRevision(here.id()) != ServerRules.book().revision;
    }

    static void onLeave() {
        List<Module> back = new ArrayList<>(WANTED);
        active = false;
        here = null;
        VERDICTS.clear();
        WANTED.clear();
        toastPending = false;
        for (Module module : back) {
            module.setState(true);
        }
    }

    private static List<Module> modules() {
        return Client.getInstance().moduleManager == null ? List.of() : Client.getInstance().moduleManager.getModules();
    }

    /** The server on file for this connection, while in Jello Legit on a server. */
    public static ServerRules.@Nullable Server here() {
        return active ? here : null;
    }

    public static boolean active() {
        return active;
    }

    /**
     * A module its rules cover by what it does, not by its class, in Jello as in Jello Legit: a script module. It switches
     * itself off with {@link #lock}; the rest (the ClickGUI's lock, coming back on as the player leaves) is as for any other.
     */
    public interface Ruled {
        /** What {@code server}'s rules say about the module as it is now, or null when nothing is to be shown. */
        ServerRules.@Nullable Verdict serverVerdict(ServerRules.Server server);
    }

    /** The server on file for this connection, in either client mode: the one a {@link Ruled} module's verdict is about. */
    public static ServerRules.@Nullable Server joined() {
        return here;
    }

    /** Switches {@code module}, on until now, off while the player is here: it comes back on as they leave, and is saved as on. */
    public static void lock(Module module) {
        module.setState(false);
        WANTED.add(module);
    }

    /** What this server's rules say about the module, or null when nothing is to be shown. */
    public static ServerRules.@Nullable Verdict verdict(Module module) {
        if (module instanceof Ruled ruled) {
            return here == null ? null : ruled.serverVerdict(here);
        }
        if (!active) {
            return null;
        }
        return VERDICTS.computeIfAbsent(module, m -> ServerRules.book().verdict(here, m.getClass().getSimpleName(), LocalDate.now()));
    }

    public static boolean locked(Module module) {
        ServerRules.Verdict v = verdict(module);
        return v != null && v.locks();
    }

    /**
     * Called as something turns {@code module} on: false lets it, true holds it off (it is locked here) and remembers that
     * the player wants it, so it comes back on as they leave.
     */
    public static boolean hold(Module module) {
        if (!locked(module)) {
            return false;
        }
        WANTED.add(module);
        return true;
    }

    /** The player turned the module off (or a profile load reset it): it stays off after leaving. */
    public static void release(Module module) {
        WANTED.remove(module);
    }

    /** On for the profile: either on, or held off here. */
    public static boolean wanted(Module module) {
        return WANTED.contains(module);
    }

    /** The modules this server's rules lock, in ClickGUI order. */
    public static List<Module> lockedHere() {
        List<Module> out = new ArrayList<>();
        for (Module module : modules()) {
            if (locked(module)) {
                out.add(module);
            }
        }
        return out;
    }

    /**
     * What joining {@code address} would mean in Jello Legit, for the server list: the modules you have on that its rules
     * ban, how many they don't cover, and whether it publishes no list. Null outside Jello Legit or for a server not on file.
     */
    public record Summary(ServerRules.Server server, List<String> off, int unclear, boolean noList) {
    }

    private static final Map<String, Summary> SUMMARIES = new HashMap<>();
    private static long summariesAt;

    public static @Nullable Summary summary(String address) {
        if (Client.getInstance().clientMode != ClientMode.LEGIT || address.isEmpty()) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now - summariesAt > 1000L) {
            SUMMARIES.clear();
            summariesAt = now;
        }
        String host = ServerRules.host(address);
        if (SUMMARIES.containsKey(host)) {
            return SUMMARIES.get(host);
        }
        ServerRules.Book book = ServerRules.book();
        ServerRules.Server server = book.server(host);
        Summary summary = null;
        if (server != null) {
            List<String> off = new ArrayList<>();
            int unclear = 0;
            LocalDate today = LocalDate.now();
            for (Module module : modules()) {
                if (!module.isEnabled() && !WANTED.contains(module)) {
                    continue;
                }
                ServerRules.Verdict v = book.verdict(server, module.getClass().getSimpleName(), today);
                if (v != null && v.locks()) {
                    off.add(module.getName());
                } else if (v != null && v.warns()) {
                    unclear++;
                }
            }
            summary = new Summary(server, off, unclear, noList(server));
        }
        SUMMARIES.put(host, summary);
        return summary;
    }

    static boolean noList(ServerRules.Server server) {
        return !server.unchecked() && server.modules().isEmpty()
                && server.rules().values().stream().allMatch(v -> v.kind() == ServerRules.Kind.UNCLEAR);
    }

    /** "Amber dots on modules a server's rules don't mention": on until the player turns it off. */
    public static boolean marks() {
        return NetJson.bool(Client.getInstance().config, MARKS, true);
    }

    public static void setMarks(boolean on) {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.addProperty(MARKS, on);
        }
    }

    private static long seenRevision(String id) {
        return NetJson.num(NetJson.obj(Client.getInstance().config, SEEN), id, -1L);
    }

    private static void markSeen(String id) {
        JsonObject config = Client.getInstance().config;
        if (config == null) {
            return;
        }
        JsonObject seen = NetJson.obj(config, SEEN);
        if (seen == null) {
            seen = new JsonObject();
            config.add(SEEN, seen);
        }
        seen.addProperty(id, ServerRules.book().revision);
    }

    /** Once per server and file revision: what is off here, or that its rules say nothing or were not checked. */
    private static void toast() {
        ServerRules.Server server = here();
        if (server == null) {
            return;
        }
        markSeen(server.id());
        List<String> off = new ArrayList<>();
        int unclear = 0;
        for (Module module : modules()) {
            ServerRules.Verdict v = verdict(module);
            if (WANTED.contains(module)) {
                off.add(module.getName());
            } else if (module.isEnabled() && v != null && v.warns()) {
                unclear++;
            }
        }
        Toasts.serverRules(server, off, unclear, noList(server));
    }

    // ---- B5-AI begin: Jello AI's rule groups (G21 auto walking, G22 auto mining, G25 auto farming) --------------------

    /**
     * What the rules of the server the player is on say about a Jello AI activity ("JelloAiWalk", "JelloAiMine",
     * "JelloAiFarm"), in either client mode: null in singleplayer, on a server not on file, or for a name no group lists. The player's
     * ask-once answers are the engine's ({@code JelloAi.answerServer}, {@code AiSettings.serverAnswers}).
     */
    public static ServerRules.@Nullable Verdict aiVerdict(String name) {
        Minecraft mc = Minecraft.getInstance();
        ServerData data = mc.getCurrentServer();
        if (data == null || mc.isLocalServer()) {
            return null;
        }
        ServerRules.Server server = ServerRules.server(data.ip);
        return server == null ? null : ServerRules.book().verdict(server, name, LocalDate.now());
    }

    // ---- B5-AI end -------------------------------------------------------------------------------------------------

    /** For dev shots: show the toast of this server again. */
    public static void forgetSeen() {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.remove(SEEN);
        }
    }
}

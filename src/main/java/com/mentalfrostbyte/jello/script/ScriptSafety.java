package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.script.ScriptModules.Safety;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The safety checks a script gets before it runs: what the language can reach, the server's rules (the same rule groups
 * Jello AI and Tell Jello check), Jello Legit's limits, and chat sent to the server.
 */
final class ScriptSafety {
    /** Rule groups of {@code server-rules.json} that script actions fall under. */
    static final String CHAT_GROUP = "G14";
    /** "Bots and auto walking": a server that bans these bans any automation, so every acting action falls under it. */
    static final String ACT_GROUP = "G21";

    /** Actions that do something for the player. {@link #SHOWING} has the rest: the two cover every action there is. */
    static final Set<String> ACTING = Set.of("inventory.eat", "inventory.use", "hotbar.select", "module.on", "module.off",
            "chat.send", "ai.go_to", "ai.stop");
    /** Actions that only show the player something: no server's rules keep them off. */
    static final Set<String> SHOWING = Set.of("chat.local", "toast", "hud.text", "hud.clear");

    /** What a server's rules say about a group: {@code locks} bans it, {@code warns} is unclear or old. */
    record Rule(boolean locks, boolean warns, String why) {
    }

    /** What to say where the rules ban something, by the server's name: the check's line, and the blocked card's. */
    record Ban(Function<String, String> off, Function<String, String> ban, Function<String, String> reason, Supplier<String> elsewhere) {
    }

    /**
     * Actions a server's rules cover: their rule group, what to say when the rules ban it, which keeps the module off
     * there, and the check's line when they may not allow it ({@code unclear}, with the rules' reason). A rule the server
     * doesn't list counts as its default.
     */
    record Covered(Set<String> actions, String group, Ban ban, BiFunction<String, String, String> unclear) {
    }

    private static final Ban CHAT = new Ban(
            server -> JelloText.t("script.safety.server.chatBanned", "{0}'s rules ban automatic chat, so it stays off there.", server),
            server -> JelloText.t("script.blocked.chat.ban", "{0}'s rules ban automatic chat", server),
            server -> JelloText.t("script.blocked.chat.reason", "{0}'s rules ban automatic chat. Modules you build can't send chat for you here.", server),
            () -> JelloText.t("script.blocked.chat.elsewhere", "It can run where automatic chat is allowed."));
    private static final Ban ACT = new Ban(
            server -> JelloText.t("script.safety.server.actBanned", "{0}'s rules ban automation, so it stays off there.", server),
            server -> JelloText.t("script.blocked.act.ban", "{0}'s rules ban automation", server),
            server -> JelloText.t("script.blocked.act.reason", "{0}'s rules ban automation. Modules you build can't act for you here.", server),
            () -> JelloText.t("script.blocked.act.elsewhere", "It can run where automation is allowed."));

    /**
     * Which actions the server's rules cover (the user's "yes on ban on servers", 2026-12-18: a module that acts for the
     * player stays off where the rules ban automation, in Jello and Jello Legit). Any ban keeps the module off; what is
     * said comes from the first ban that covers everything banned, or the first unclear rule. An action not here is not
     * checked against server rules. The one place to change when that changes.
     */
    static final List<Covered> COVERED = List.of(
            new Covered(Set.of("chat.send"), CHAT_GROUP, CHAT,
                    (server, why) -> JelloText.t("script.safety.server.chatUnclear", "{0}'s rules may not allow automatic chat: {1}", server, why)),
            new Covered(Set.of("ai.go_to"), ACT_GROUP, ACT,
                    (server, why) -> JelloText.t("script.safety.server.walk", "{0}'s rules may not allow bots that walk; Jello AI asks before it walks there.", server)),
            new Covered(ACTING, ACT_GROUP, ACT,
                    (server, why) -> JelloText.t("script.safety.server.actUnclear", "{0}'s rules may not allow modules that act for you: {1}", server, why)));

    /** Where the module would run. */
    interface Context {
        boolean legit();

        /** On a multiplayer server now. */
        boolean onServer();

        /** The server's name for the player, "" when not on one. */
        String server();

        /** Its rules on file have a {@code server-rules.json} entry. */
        boolean rulesOnFile();

        /** What its rules say about a group, or null when they say nothing. */
        @Nullable Rule rule(String group);
    }

    private ScriptSafety() {
    }

    static List<Safety> check(List<String> actions, Context context) {
        List<Safety> out = new ArrayList<>();
        out.add(new Safety("sandbox", JelloText.t("script.safety.sandbox.title", "Only Jello's hooks"), Safety.Status.PASS,
                JelloText.t("script.safety.sandbox", "It can't touch your files, the network or other programs.")));
        out.add(server(actions, context));
        out.add(legit(actions, context));
        if (actions.contains("chat.send")) {
            out.add(new Safety("chat", JelloText.t("script.safety.chat.title", "Sends chat"), Safety.Status.FLAG,
                    JelloText.t("script.safety.chat", "It sends chat for everyone to see, at most once every 3 seconds.")));
        }
        return List.copyOf(out);
    }

    private static Safety server(List<String> actions, Context context) {
        String title = JelloText.t("script.safety.server.title", "Server rules");
        if (!context.onServer()) {
            return new Safety("server", title, Safety.Status.PASS,
                    JelloText.t("script.safety.server.none", "No server rules apply here; checked again when you join a server."));
        }
        String server = context.server();
        Covered banned = banned(actions, context);
        if (banned != null) {
            return new Safety("server", title, Safety.Status.FAIL, banned.ban().off().apply(server));
        }
        for (Covered c : COVERED) {
            Rule rule = c.actions().stream().anyMatch(actions::contains) ? context.rule(c.group()) : null;
            if (rule != null && rule.warns()) {
                return new Safety("server", title, Safety.Status.FLAG, c.unclear().apply(server, rule.why()));
            }
        }
        if (!context.rulesOnFile()) {
            return new Safety("server", title, Safety.Status.PASS,
                    JelloText.t("script.safety.server.noFile", "Jello has no rules on file for {0}.", server));
        }
        return new Safety("server", title, Safety.Status.PASS, JelloText.t("script.safety.server.ok", "Allowed on {0}.", server));
    }

    private static Safety legit(List<String> actions, Context context) {
        String title = JelloText.t("script.safety.legit.title", "Jello Legit");
        boolean items = actions.contains("inventory.eat") || actions.contains("inventory.use");
        if (context.legit() && items) {
            return new Safety("legit", title, Safety.Status.PASS,
                    JelloText.t("script.safety.legit.items", "Within Jello Legit's limits: it uses items from your hotbar only, never with a menu open."));
        }
        return new Safety("legit", title, Safety.Status.PASS, JelloText.t("script.safety.legit.ok", "Within Jello Legit's limits."));
    }

    /** What to say about the rules that keep a module with these actions off here, or null when none do. */
    static @Nullable Ban ban(Collection<String> actions, Context context) {
        Covered banned = banned(actions, context);
        return banned == null ? null : banned.ban();
    }

    /** The ban that keeps a module with these actions off here, or null: the first that covers everything banned. */
    private static @Nullable Covered banned(Collection<String> actions, Context context) {
        if (!context.onServer()) {
            return null;
        }
        Set<String> off = new HashSet<>();
        for (String action : actions) {
            if (bannedHere(action, () -> context)) {
                off.add(action);
            }
        }
        if (off.isEmpty()) {
            return null;
        }
        Covered first = null;
        for (Covered c : COVERED) {
            if (c.actions().stream().noneMatch(off::contains) || !locks(context.rule(c.group()))) {
                continue;
            }
            if (c.actions().containsAll(off)) {
                return c;
            }
            first = first == null ? c : first;
        }
        return first;
    }

    private static boolean locks(@Nullable Rule rule) {
        return rule != null && rule.locks();
    }

    /**
     * Why a module can't run on this server, for its card, or null when it can. {@code rowActions} has the action of each
     * row that does one, by the row's index ({@link ScriptWords.Rows}).
     */
    static ScriptModules.@Nullable Blocked blocked(Map<Integer, String> rowActions, Context context) {
        Ban ban = ban(rowActions.values(), context);
        if (ban == null) {
            return null;
        }
        List<Integer> rows = new ArrayList<>();
        rowActions.forEach((row, action) -> {
            if (bannedHere(action, () -> context)) {
                rows.add(row);
            }
        });
        String server = context.server();
        return new ScriptModules.Blocked(server, ban.ban().apply(server), ban.reason().apply(server), ban.elsewhere().get(), rows);
    }

    /**
     * True when the server's rules ban {@code action}: checked again as the action runs, in case the rules changed after
     * the module came on. The context is only made for an action {@link #COVERED} has.
     */
    static boolean bannedHere(String action, Supplier<Context> context) {
        Context here = null;
        for (Covered c : COVERED) {
            if (!c.actions().contains(action)) {
                continue;
            }
            if (here == null) {
                here = context.get();
            }
            if (locks(here.rule(c.group()))) {
                return true;
            }
        }
        return false;
    }

    /** The first check that keeps the module off here, or null. */
    static @Nullable Safety failing(List<Safety> checks) {
        for (Safety s : checks) {
            if (s.status() == Safety.Status.FAIL) {
                return s;
            }
        }
        return null;
    }

    /** For tests and for check() outside a game: no server, Jello. */
    static final Context OFFLINE = off(false);

    /** Not on a server. */
    static Context off(boolean legit) {
        return new Where(legit, false, "", null, LocalDate.EPOCH);
    }

    /** On a server: its name, and its rules on file or null. */
    static Context on(String name, ServerRules.@Nullable Server rules, boolean legit, LocalDate today) {
        return new Where(legit, true, name, rules, today);
    }

    private record Where(boolean legit, boolean onServer, String server, ServerRules.@Nullable Server rules, LocalDate today) implements Context {
        @Override
        public boolean rulesOnFile() {
            return this.rules != null && !this.rules.unchecked();
        }

        @Override
        public @Nullable Rule rule(String group) {
            if (this.rules == null) {
                return null;
            }
            if (this.rules.unchecked()) {
                return new Rule(false, true, JelloText.t("script.safety.unchecked", "its rules on client mods weren't checked"));
            }
            ServerRules.Verdict v = this.rules.rules().get(group);
            if (v == null) {
                if (this.rules.fallback() == ServerRules.Kind.ALLOWED) {
                    return null;
                }
                v = new ServerRules.Verdict(this.rules.fallback(), JelloText.t("script.safety.notListed", "its rules don't list this"), false);
            }
            boolean stale = v.kind() == ServerRules.Kind.BANNED && ServerRules.book().stale(this.rules, this.today);
            ServerRules.Verdict w = stale ? new ServerRules.Verdict(v.kind(), v.why(), true) : v;
            return w.locks() || w.warns() ? new Rule(w.locks(), w.warns(), w.why()) : null;
        }
    }
}

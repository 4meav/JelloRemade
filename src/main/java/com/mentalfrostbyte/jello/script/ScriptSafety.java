package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.script.ScriptModules.Safety;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The safety checks a script gets before it runs: what the language can reach, the server's rules (the same rule groups
 * Jello AI and Tell Jello check), Jello Legit's limits, and chat sent to the server.
 */
final class ScriptSafety {
    /** Rule groups of {@code server-rules.json} that script actions fall under. */
    static final String CHAT_GROUP = "G14";
    static final String WALK_GROUP = "G21";

    /** What a server's rules say about a group: {@code locks} bans it, {@code warns} is unclear or old. */
    record Rule(boolean locks, boolean warns, String why) {
    }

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
        if (actions.contains("chat.send")) {
            Rule rule = context.rule(CHAT_GROUP);
            if (rule != null && rule.locks()) {
                return new Safety("server", title, Safety.Status.FAIL,
                        JelloText.t("script.safety.server.chatBanned", "{0}'s rules ban automatic chat, so it stays off there.", server));
            }
            if (rule != null && rule.warns()) {
                return new Safety("server", title, Safety.Status.FLAG,
                        JelloText.t("script.safety.server.chatUnclear", "{0}'s rules may not allow automatic chat: {1}", server, rule.why()));
            }
        }
        if (actions.contains("ai.go_to")) {
            Rule rule = context.rule(WALK_GROUP);
            if (rule != null && (rule.locks() || rule.warns())) {
                return new Safety("server", title, Safety.Status.FLAG,
                        JelloText.t("script.safety.server.walk", "{0}'s rules may not allow bots that walk; Jello AI asks before it walks there.", server));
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
    static final Context OFFLINE = new Context() {
        @Override
        public boolean legit() {
            return false;
        }

        @Override
        public boolean onServer() {
            return false;
        }

        @Override
        public String server() {
            return "";
        }

        @Override
        public boolean rulesOnFile() {
            return false;
        }

        @Override
        public @Nullable Rule rule(String group) {
            return null;
        }
    };
}

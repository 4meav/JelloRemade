package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.data.JelloData;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What large servers' own rules say about client mods, from {@code assets/sigma/jello/server-rules.json} (shipped with each
 * release; bump its {@code revision} with every change), or the Jello data's {@code server_rules} part when its revision is
 * newer, so the rules change without a new release. Verdicts sit on rule groups ("minimaps"), with a line for a module
 * a server names; modules are matched by class simple name. Jello Legit locks a banned module while on that server
 * ({@link ServerLocks}). The group {@code partyGroup} is party positions: banned keeps them off in both Jello flavours,
 * unless the player turns sharing on in Jello (kept in {@code jello/config.json} as {@code "networkPositionServers"}).
 * A server's {@code versionMods} is what its rules say about multi-version mods (ViaFabricPlus); Jello Legit warns before
 * joining a server that bans them while ViaFabricPlus is loaded ({@link ViaJoinWarning}).
 */
public final class ServerRules {
    private static final String KEY = "networkPositionServers";
    private static final String RESOURCE = "/assets/sigma/jello/server-rules.json";
    private static volatile @Nullable Book book;

    private ServerRules() {
    }

    /** What a server's rules say about one module. */
    public enum Kind {
        ALLOWED, BANNED, UNCLEAR, UNCHECKED
    }

    /** One verdict and its reason. {@code stale}: a ban from rules not re-checked for too long, shown as a warning. */
    public record Verdict(Kind kind, String why, boolean stale) {
        /** Off and locked while on the server. */
        public boolean locks() {
            return this.kind == Kind.BANNED && !this.stale;
        }

        /** Stays on, with an amber mark: the rules don't say, or the ban is from rules not checked for too long. */
        public boolean warns() {
            return this.kind == Kind.UNCLEAR || this.kind == Kind.BANNED && this.stale;
        }
    }

    public record Source(String url, String title) {
    }

    /**
     * One server on file. {@code unchecked}: its rules were not read, so it locks nothing. {@code versionMods}: what its rules
     * say about multi-version mods such as ViaFabricPlus, or null when they don't say.
     */
    public record Server(String id, String name, List<String> hosts, LocalDate checked, boolean unchecked, List<Source> sources,
                         String policy, @Nullable String wholeClient, @Nullable Verdict versionMods, List<String> notes,
                         Map<String, Verdict> rules, Map<String, Verdict> modules, Kind fallback) {
        public boolean matches(String host) {
            return this.hosts.stream().anyMatch(domain -> host.equals(domain) || host.endsWith("." + domain));
        }

        /** Its rules ban multi-version mods (ViaFabricPlus). Unchecked servers ban nothing. */
        public boolean bansVersionMods() {
            return !this.unchecked && this.versionMods != null && this.versionMods.kind() == Kind.BANNED;
        }
    }

    /** The whole file. */
    public static final class Book {
        public final int revision;
        public final int staleDays;
        public final String partyGroup;
        public final Map<String, String> groupNames = new LinkedHashMap<>();
        public final Map<String, String> groupOf = new HashMap<>();
        public final Set<String> allowOnly = new HashSet<>();
        public final List<Server> servers = new ArrayList<>();

        Book(int revision, int staleDays, String partyGroup) {
            this.revision = revision;
            this.staleDays = staleDays;
            this.partyGroup = partyGroup;
        }

        public @Nullable Server server(String host) {
            for (Server server : this.servers) {
                if (server.matches(host)) {
                    return server;
                }
            }
            return null;
        }

        public boolean stale(Server server, LocalDate today) {
            return server.checked().plusDays(this.staleDays).isBefore(today);
        }

        /**
         * The verdict for module class {@code module} on {@code server} (null: no server on file, or singleplayer), or null
         * when nothing is to be said: an unknown server, or a module no group lists (a plugin's).
         */
        public @Nullable Verdict verdict(@Nullable Server server, String module, LocalDate today) {
            boolean only = this.allowOnly.contains(module);
            String group = this.groupOf.get(module);
            if (group == null && !only) {
                return null;
            }

            if (server == null) {
                return only ? new Verdict(Kind.BANNED, JelloText.t("orbit.rules.verdict.noneOnFile", "Only on servers whose rules allow it, and this server has none on file"), false) : null;
            }

            if (server.unchecked()) {
                return only ? new Verdict(Kind.BANNED, JelloText.t("orbit.rules.verdict.notChecked", "Only on servers whose rules allow it, and this server's rules were not checked"), false)
                        : new Verdict(Kind.UNCHECKED, JelloText.t("orbit.rules.verdict.modsNotChecked", "Its rules on client mods were not checked"), false);
            }

            Verdict v = server.modules().get(module);
            if (v == null && group != null) {
                v = server.rules().get(group);
            }
            if (v == null) {
                v = server.fallback() == Kind.BANNED ? new Verdict(Kind.BANNED, JelloText.t("orbit.rules.verdict.notListed", "Not in its list of allowed mods"), false)
                        : new Verdict(server.fallback(), JelloText.t("orbit.rules.verdict.dontSay", "Its rules don't say"), false);
            }

            if (only) {
                return v.kind() == Kind.ALLOWED ? v
                        : new Verdict(Kind.BANNED, v.kind() == Kind.BANNED ? v.why() : JelloText.t("orbit.rules.verdict.onlyWhereAllowed", "Only on servers whose rules allow it"), false);
            }

            return v.kind() == Kind.BANNED && this.stale(server, today) ? new Verdict(Kind.BANNED, v.why(), true) : v;
        }

        /** Party positions stay off on this host (its rules ban minimaps or player positions). */
        public boolean partyBanned(String host) {
            Server server = this.server(host);
            if (server == null || server.unchecked()) {
                return false;
            }
            Verdict v = server.rules().get(this.partyGroup);
            return v != null && v.kind() == Kind.BANNED;
        }
    }

    /**
     * The rules in use, read once: the shipped file, or the Jello data's copy when its revision is newer. An unreadable
     * file gives an empty book: nothing is locked.
     */
    public static Book book() {
        Book b = book;
        if (b == null) {
            Book shipped;
            try (InputStream in = ServerRules.class.getResourceAsStream(RESOURCE)) {
                shipped = in == null ? new Book(0, 183, "G4")
                        : parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (Exception e) {
                Client.logger.warn("Could not read {}", RESOURCE, e);
                shipped = new Book(0, 183, "G4");
            }
            b = newest(shipped, JelloData.part("server_rules", p -> true));
            book = b;
        }
        return b;
    }

    /** {@code shipped}, or the data part's rules when that part is in the cache and its revision is newer. */
    static Book newest(Book shipped, JelloData.@Nullable Part part) {
        if (part == null || part.num("revision", 0L) <= shipped.revision) {
            return shipped;
        }
        byte[] bytes = JelloData.cached(part);
        if (bytes == null) {
            return shipped;
        }
        try {
            Book online = parse(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject());
            return online.revision > shipped.revision ? online : shipped;
        } catch (RuntimeException e) {
            Client.logger.warn("Jello data: the server rules part couldn't be read; using the shipped rules", e);
            return shipped;
        }
    }

    /** The Jello data changed: the rules are read again when next needed. */
    public static void dataChanged() {
        book = null;
    }

    static Book parse(JsonObject root) {
        Book b = new Book((int) NetJson.num(root, "revision", 0L), (int) NetJson.num(root, "staleDays", 183L),
                NetJson.str(root, "partyGroup", "G4"));
        JsonObject groups = NetJson.obj(root, "groups");
        if (groups != null) {
            for (Map.Entry<String, JsonElement> e : groups.entrySet()) {
                JsonObject g = e.getValue().getAsJsonObject();
                b.groupNames.put(e.getKey(), NetJson.str(g, "name", e.getKey()));
                for (String module : strings(g.get("modules"))) {
                    b.groupOf.put(module, e.getKey());
                }
            }
        }
        b.allowOnly.addAll(strings(root.get("allowOnly")));

        JsonElement servers = root.get("servers");
        if (servers != null && servers.isJsonArray()) {
            for (JsonElement el : servers.getAsJsonArray()) {
                JsonObject s = el.getAsJsonObject();
                List<Source> sources = new ArrayList<>();
                JsonElement src = s.get("sources");
                if (src != null && src.isJsonArray()) {
                    for (JsonElement x : src.getAsJsonArray()) {
                        JsonObject o = x.getAsJsonObject();
                        sources.add(new Source(NetJson.str(o, "url", ""), NetJson.str(o, "title", "")));
                    }
                }
                String whole = NetJson.str(s, "wholeClient", "");
                JsonObject versionMods = NetJson.obj(s, "versionMods");
                b.servers.add(new Server(NetJson.str(s, "id", ""), NetJson.str(s, "name", ""), strings(s.get("hosts")),
                        date(NetJson.str(s, "checked", "")), "unchecked".equals(NetJson.str(s, "status", "checked")), sources,
                        NetJson.str(s, "policy", ""), whole.isEmpty() ? null : whole,
                        versionMods == null ? null : verdict(versionMods), strings(s.get("notes")),
                        verdicts(NetJson.obj(s, "rules")), verdicts(NetJson.obj(s, "modules")),
                        kind(NetJson.str(s, "default", "unclear"))));
            }
        }
        return b;
    }

    private static Map<String, Verdict> verdicts(@Nullable JsonObject o) {
        Map<String, Verdict> out = new HashMap<>();
        if (o != null) {
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                out.put(e.getKey(), verdict(e.getValue().getAsJsonObject()));
            }
        }
        return out;
    }

    private static Verdict verdict(JsonObject v) {
        return new Verdict(kind(NetJson.str(v, "v", "unclear")), NetJson.str(v, "why", ""), false);
    }

    private static Kind kind(String v) {
        return switch (v) {
            case "allowed" -> Kind.ALLOWED;
            case "banned" -> Kind.BANNED;
            default -> Kind.UNCLEAR;
        };
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return LocalDate.MIN.plusYears(1);
        }
    }

    private static List<String> strings(@Nullable JsonElement el) {
        List<String> out = new ArrayList<>();
        if (el != null && el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            for (JsonElement x : a) {
                out.add(x.getAsString());
            }
        }
        return out;
    }

    public static String host(String address) {
        String host = ServerAddress.parseString(address).getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    /** The server on file for this address, or null. */
    public static @Nullable Server server(String address) {
        return book().server(host(address));
    }

    /** Party positions are off here by the server's rules (Jello: unless the player turned them on). */
    public static boolean restricted(String address) {
        return book().partyBanned(host(address));
    }

    public static boolean allowsPosition(String address) {
        JsonObject overrides = NetJson.obj(Client.getInstance().config, KEY);
        return NetJson.bool(overrides, host(address), !restricted(address));
    }

    public static void setAllowsPosition(String address, boolean allowed) {
        JsonObject config = Client.getInstance().config;
        if (config == null) {
            return;
        }

        JsonObject overrides = NetJson.obj(config, KEY);
        if (overrides == null) {
            overrides = new JsonObject();
            config.add(KEY, overrides);
        }

        overrides.addProperty(host(address), allowed);
    }
}

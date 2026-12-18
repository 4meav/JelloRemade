package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.preview.ContainerMemory;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Chat Tabs (beta 5, board 05): tabs over the chat (All, Party, Private, Server and your own word tabs, from
 * {@code sigma5/chat-tabs.json}, which the + tab and a tab's right-click menu edit: board 05b), unread counts, a search, a peek key that shows recent chat without opening it, and
 * coordinates in chat as links (Add waypoint, Show on Atlas, Copy, Go there in Jello). Only this client's chat window
 * changes: what reaches the chat history is untouched, and a tab shows the lines that match it.
 * <p>Muted players ({@link ChatMutes}) are left out of every tab whether or not this module is on.
 */
public class ChatTabs extends Module {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Built-in tab rules; a tab with words matches lines holding one of them. */
    public enum Rule { ALL, PARTY, PRIVATE, SERVER, WORDS }

    public record Tab(String name, Rule rule, List<String> words) {
    }

    private static @Nullable List<Tab> tabs;
    private static int active;
    private static int[] unread = new int[0];
    private static String query = "";

    private final KeybindSetting peek;
    private final BooleanSetting links;

    public ChatTabs() {
        super(ModuleCategory.MISC, "ChatTabs", "Tabs, search and coordinate links for the chat");
        this.registerSetting(this.peek = new KeybindSetting("Peek", "Hold to see recent chat without opening it"));
        this.registerSetting(this.links = new BooleanSetting("Coordinate links", "Coordinates in chat open a menu when clicked", true));
        ChatScreenUi.install();
    }

    @Override
    public void onEnable() {
        refresh();
    }

    @Override
    public void onDisable() {
        active = 0;
        query = "";
        refresh();
    }

    // ------------------------------------------------------------------------------------------------ state

    public static @Nullable ChatTabs on() {
        ChatTabs module = Client.getInstance().getModule(ChatTabs.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static boolean linksOn() {
        ChatTabs module = on();
        return module != null && module.links.getCurrentValue();
    }

    /** True while the peek key is held with no screen open. */
    public static boolean peeking() {
        ChatTabs module = on();
        return module != null && Minecraft.getInstance().gui.screen() == null && ContainerMemory.isHeld(module.peek);
    }

    public static List<Tab> tabs() {
        if (tabs == null) {
            tabs = load();
            unread = new int[tabs.size()];
        }
        return tabs;
    }

    public static int active() {
        return Math.min(active, tabs().size() - 1);
    }

    public static int unread(int tab) {
        tabs();
        return tab < unread.length ? unread[tab] : 0;
    }

    public static void select(int tab) {
        tabs();
        active = Math.max(0, Math.min(tab, tabs.size() - 1));
        unread[active] = 0;
        refresh();
    }

    public static String query() {
        return query;
    }

    public static void search(String text) {
        if (!text.equals(query)) {
            query = text;
            refresh();
        }
    }

    /** The tab's name; a built-in rule's own English name is shown in the player's language. */
    public static String label(Tab tab) {
        if (tab.rule() != Rule.ALL && tab.rule() != Rule.WORDS && !tab.name().equals(english(tab.rule()))) {
            return tab.name();
        }
        return ruleLabel(tab.rule(), tab.name());
    }

    /** What a rule is called in the tab editor's "Shows" choice. */
    public static String ruleLabel(Rule rule) {
        return ruleLabel(rule, JelloText.t("b5chat.editor.words", "Words"));
    }

    private static String english(Rule rule) {
        return switch (rule) {
            case ALL -> "All";
            case PARTY -> "Party";
            case PRIVATE -> "Private";
            case SERVER -> "Server";
            case WORDS -> "";
        };
    }

    private static String ruleLabel(Rule rule, String words) {
        return switch (rule) {
            case ALL -> JelloText.t("b5chat.tab.all", "All");
            case PARTY -> JelloText.t("b5chat.tab.party", "Party");
            case PRIVATE -> JelloText.t("b5chat.tab.private", "Private");
            case SERVER -> JelloText.t("b5chat.tab.server", "Server");
            case WORDS -> words;
        };
    }

    // ------------------------------------------------------------------------------------------------ editing (05b)

    /** Adds {@code tab} after the others, opens it and saves the file. */
    public static void add(Tab tab) {
        List<Tab> list = new ArrayList<>(tabs());
        list.add(tab);
        unread = Arrays.copyOf(unread, list.size());
        tabs = List.copyOf(list);
        save();
        select(list.size() - 1);
    }

    /** Puts {@code tab} in place of tab {@code index} (not All) and saves the file. */
    public static void replace(int index, Tab tab) {
        List<Tab> list = new ArrayList<>(tabs());
        if (index < 1 || index >= list.size()) {
            return;
        }
        list.set(index, tab);
        unread[index] = 0;
        tabs = List.copyOf(list);
        save();
        refresh();
    }

    /** Whether tab {@code index} can move one place by {@code step} (-1 or 1): All stays first. */
    public static boolean canMove(int index, int step) {
        return canMove(tabs().size(), index, step);
    }

    static boolean canMove(int size, int index, int step) {
        int to = index + step;
        return index >= 1 && index < size && to >= 1 && to < size;
    }

    /** Moves tab {@code index} one place by {@code step}, with its unread count, and saves the file. */
    public static void move(int index, int step) {
        if (!canMove(index, step)) {
            return;
        }
        int to = index + step;
        List<Tab> list = new ArrayList<>(tabs());
        list.set(index, list.set(to, list.get(index)));
        int count = unread[index];
        unread[index] = unread[to];
        unread[to] = count;
        if (active == index) {
            active = to;
        } else if (active == to) {
            active = index;
        }
        tabs = List.copyOf(list);
        save();
    }

    /** Removes tab {@code index} (never All) and saves the file. */
    public static void remove(int index) {
        List<Tab> list = new ArrayList<>(tabs());
        if (index < 1 || index >= list.size()) {
            return;
        }
        list.remove(index);
        int[] counts = new int[list.size()];
        for (int i = 0, j = 0; i < unread.length && j < counts.length; i++) {
            if (i != index) {
                counts[j++] = unread[i];
            }
        }
        unread = counts;
        if (active == index) {
            active = 0;
        } else if (active > index) {
            active--;
        }
        tabs = List.copyOf(list);
        save();
        refresh();
    }

    /** The words typed in the editor: split at commas, trimmed, each once (any case), in order. */
    public static List<String> words(String typed) {
        Map<String, String> words = new LinkedHashMap<>();
        for (String part : typed.split(",")) {
            String word = part.trim();
            if (!word.isEmpty()) {
                words.putIfAbsent(word.toLowerCase(Locale.ROOT), word);
            }
        }
        return List.copyOf(words.values());
    }

    /** How many lines of the chat history a tab would show, and the newest of them. */
    public record Preview(int count, @Nullable String latest) {
    }

    /** The editor's preview: the history's lines (newest first) that {@code tab} matches, muted players left out. */
    public static Preview preview(Tab tab, List<GuiMessage> history) {
        return preview(tab, history, ChatTabs::muted);
    }

    static Preview preview(Tab tab, List<GuiMessage> history, BiPredicate<GuiMessage, String> muted) {
        int count = 0;
        String latest = null;
        for (GuiMessage message : history) {
            String text = message.content().getString();
            if (!muted.test(message, text) && matches(tab, message, text)) {
                if (latest == null) {
                    latest = text;
                }
                count++;
            }
        }
        return new Preview(count, latest);
    }

    /** Rebuilds the chat's visible lines (after a tab, search or mute change). */
    public static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() instanceof ChatView view) {
            view.sigma$refresh();
        }
    }

    // ------------------------------------------------------------------------------------------------ filter

    /** Whether the chat shows this line now: not muted, and in the open tab and search while the module is on. */
    public static boolean visible(GuiMessage message) {
        String text = message.content().getString();
        if (muted(message, text)) {
            return false;
        }
        if (on() == null) {
            return true;
        }
        List<Tab> all = tabs();
        if (!matches(all.get(active()), message, text)) {
            return false;
        }
        return query.isBlank() || text.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
    }

    /** A new line arrived: counts it as unread on the other tabs it belongs to; whether the open tab shows it. */
    public static boolean arrived(GuiMessage message) {
        boolean shown = visible(message);
        if (on() != null && !muted(message, message.content().getString())) {
            List<Tab> all = tabs();
            String text = message.content().getString();
            for (int i = 1; i < all.size(); i++) {
                if (i != active() && matches(all.get(i), message, text)) {
                    unread[i]++;
                }
            }
        }
        return shown;
    }

    static boolean matches(Tab tab, GuiMessage message, String text) {
        return switch (tab.rule()) {
            case ALL -> true;
            case PARTY -> ChatRules.party(text);
            case PRIVATE -> whisper(message) || ChatRules.privateMessage(text);
            case SERVER -> message.source() == GuiMessageSource.SYSTEM_SERVER && ChatRules.sender(text) == null
                    && !ChatRules.party(text) && !ChatRules.privateMessage(text);
            case WORDS -> ChatRules.anyWord(text, tab.words());
        };
    }

    private static boolean whisper(GuiMessage message) {
        return message.content().getContents() instanceof TranslatableContents t && t.getKey().startsWith("commands.message.display.");
    }

    private static boolean muted(GuiMessage message, String text) {
        if (ChatMutes.none() || message.source() == GuiMessageSource.SYSTEM_CLIENT) {
            return false;
        }
        String sender = null;
        if (message.content().getContents() instanceof TranslatableContents t && t.getArgs().length > 0
                && (t.getKey().startsWith("chat.type.") || t.getKey().startsWith("commands.message.display.incoming"))) {
            Object first = t.getArgs()[0];
            sender = first instanceof net.minecraft.network.chat.Component c ? c.getString() : String.valueOf(first);
        }
        if (sender == null) {
            sender = ChatRules.sender(text);
        }
        return sender != null && ChatMutes.isMuted(sender);
    }

    // ------------------------------------------------------------------------------------------------ tabs file

    static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("chat-tabs.json");
    }

    /**
     * All, then the file's tabs; without a file Party, Private, Server and Trade. File: {@code {"tabs":[{"name":"Party",
     * "rule":"party"}, {"name":"Trade","words":["wts","wtb"]}]}} (rule is party, private or server; otherwise words).
     */
    private static List<Tab> load() {
        List<Tab> list = new ArrayList<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                return parse(Files.readString(file, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("[ChatTabs] could not read {}", file, exception);
            }
        }
        list.add(new Tab("All", Rule.ALL, List.of()));
        list.add(new Tab("Party", Rule.PARTY, List.of()));
        list.add(new Tab("Private", Rule.PRIVATE, List.of()));
        list.add(new Tab("Server", Rule.SERVER, List.of()));
        list.add(new Tab(JelloText.t("b5chat.tab.trade", "Trade"), Rule.WORDS, List.of("trade", "trading", "wts", "wtb", "selling", "buying")));
        return list;
    }

    /** All, then the file's tabs; a tab with no name, or words without any word, is skipped. */
    static List<Tab> parse(String json) {
        List<Tab> list = new ArrayList<>();
        list.add(new Tab("All", Rule.ALL, List.of()));
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        for (JsonElement element : root.getAsJsonArray("tabs")) {
            JsonObject o = element.getAsJsonObject();
            String name = o.has("name") ? o.get("name").getAsString() : "";
            String rule = o.has("rule") ? o.get("rule").getAsString().toUpperCase(Locale.ROOT) : "WORDS";
            List<String> words = new ArrayList<>();
            if (o.has("words")) {
                JsonArray array = o.getAsJsonArray("words");
                array.forEach(w -> words.add(w.getAsString()));
            }
            Rule kind = switch (rule) {
                case "PARTY" -> Rule.PARTY;
                case "PRIVATE" -> Rule.PRIVATE;
                case "SERVER" -> Rule.SERVER;
                default -> Rule.WORDS;
            };
            if (!name.isBlank() && (kind != Rule.WORDS || !words.isEmpty())) {
                list.add(new Tab(name, kind, kind == Rule.WORDS ? List.copyOf(words) : List.of()));
            }
        }
        return list;
    }

    /** The file for these tabs (All is not written: it is always first). */
    static String json(List<Tab> all) {
        JsonArray array = new JsonArray();
        for (Tab tab : all) {
            if (tab.rule() == Rule.ALL) {
                continue;
            }
            JsonObject o = new JsonObject();
            o.addProperty("name", tab.name());
            if (tab.rule() == Rule.WORDS) {
                JsonArray words = new JsonArray();
                tab.words().forEach(words::add);
                o.add("words", words);
            } else {
                o.addProperty("rule", tab.rule().name().toLowerCase(Locale.ROOT));
            }
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("tabs", array);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root);
    }

    private static void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json(tabs()), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.warn("[ChatTabs] could not write {}", file, exception);
        }
    }
}

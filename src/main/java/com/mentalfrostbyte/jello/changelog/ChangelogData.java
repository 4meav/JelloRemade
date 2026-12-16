package com.mentalfrostbyte.jello.changelog;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What the changelog says, read once from {@code assets/sigma/changelog/changelog.json}: the hero, the six chapters of
 * "What is new", the full list (New, Improved, Fixed), the older Jello Remade versions and the Jello 5 history.
 */
record ChangelogData(Hero hero, List<Chapter> chapters, List<Item> added, List<Item> improved, List<Item> fixed,
                     List<Version> older, String historyTitle, String historySubtitle, List<Version> history) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PATH = "assets/sigma/changelog/changelog.json";
    private static @Nullable ChangelogData loaded;

    record Hero(String eyebrow, String badge, String title, String text, String credit, String scroll) {
    }

    /**
     * One chapter. Its stage is one picture ({@code image}), or two compared side by side ({@code compare}); a lower cell
     * is a picture with a label, or a text card.
     */
    record Chapter(String id, String chip, String eyebrow, List<String> title, String text, List<String> chips,
                   String background, @Nullable String image, @Nullable String label, boolean styled,
                   List<String> compare, List<Cell> lower) {
    }

    /** A lower cell: a picture ({@code image}, {@code label}) or text ({@code big}, {@code heading}, {@code key}, {@code text}). */
    record Cell(@Nullable String image, @Nullable String label, float focusX, @Nullable String big,
                @Nullable String heading, @Nullable String key, @Nullable String text) {
    }

    record Item(String title, String text) {
    }

    record Version(String title, String subtitle, List<String> changes) {
    }

    static ChangelogData get() {
        if (loaded == null) {
            loaded = read();
        }

        return loaded;
    }

    private static ChangelogData read() {
        try (InputStream in = ChangelogData.class.getClassLoader().getResourceAsStream(PATH)) {
            if (in == null) {
                throw new IllegalStateException("missing " + PATH);
            }

            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject h = root.getAsJsonObject("hero");
            Hero hero = new Hero(s(h, "eyebrow"), s(h, "badge"), s(h, "title"), s(h, "text"), s(h, "credit"), s(h, "scroll"));
            List<Chapter> chapters = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("chapters")) {
                JsonObject c = e.getAsJsonObject();
                JsonObject stage = c.getAsJsonObject("stage");
                List<Cell> lower = new ArrayList<>();
                for (JsonElement l : c.getAsJsonArray("lower")) {
                    JsonObject o = l.getAsJsonObject();
                    lower.add(new Cell(n(o, "image"), n(o, "label"), o.has("focusX") ? o.get("focusX").getAsFloat() : 0.5F,
                            n(o, "big"), n(o, "heading"), n(o, "key"), n(o, "text")));
                }

                chapters.add(new Chapter(s(c, "id"), s(c, "chip"), s(c, "eyebrow"), strings(c.getAsJsonArray("title")),
                        s(c, "text"), strings(c.getAsJsonArray("chips")), s(c, "background"), n(stage, "image"),
                        n(stage, "label"), stage.has("styled") && stage.get("styled").getAsBoolean(),
                        stage.has("compare") ? strings(stage.getAsJsonArray("compare")) : List.of(), lower));
            }

            JsonObject history = root.getAsJsonObject("history");
            return new ChangelogData(hero, chapters, items(root, "new"), items(root, "improved"), items(root, "fixed"),
                    versions(root.getAsJsonArray("older")), s(history, "title"), s(history, "subtitle"),
                    versions(history.getAsJsonArray("versions")));
        } catch (Exception e) {
            LOGGER.error("Changelog: could not read {}", PATH, e);
            return new ChangelogData(new Hero("", "6", "What is new in Jello 6", "", "", ""), List.of(), List.of(),
                    List.of(), List.of(), List.of(), "", "", List.of());
        }
    }

    private static List<Item> items(JsonObject root, String key) {
        List<Item> items = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray(key)) {
            items.add(new Item(s(e.getAsJsonObject(), "title"), s(e.getAsJsonObject(), "text")));
        }

        return items;
    }

    private static List<Version> versions(JsonArray array) {
        List<Version> versions = new ArrayList<>();
        for (JsonElement e : array) {
            JsonObject o = e.getAsJsonObject();
            versions.add(new Version(s(o, "title"), o.has("subtitle") ? s(o, "subtitle") : "", strings(o.getAsJsonArray("changes"))));
        }

        return versions;
    }

    private static List<String> strings(JsonArray array) {
        List<String> out = new ArrayList<>();
        array.forEach(e -> out.add(e.getAsString()));
        return out;
    }

    private static String s(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsString() : "";
    }

    private static @Nullable String n(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsString() : null;
    }
}

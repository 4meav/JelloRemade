package com.mentalfrostbyte.jello.ui6;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The design tokens of the two client styles: {@code assets/sigma/ui6/tokens.json} (Jello 6; the file the launcher is meant
 * to read too) and {@code tokens-jello5.json} (Jello 5). Both files have the same keys. Every accessor reads the set of the
 * <b>active style</b> ({@link JelloUi#style()}), so a style switch shows on the next frame; read tokens while drawing, never
 * keep them in a field.
 *
 * <p>Accessors take a name from the file ({@code shadow("card")} is {@code shadow.card}). A missing entry falls back to the
 * Jello 6 file and then to a built-in value, so a bad edit cannot take the UI down. Lengths are logical units, colours
 * {@code #RRGGBB} or {@code #RRGGBBAA}.
 */
public final class Ui6Tokens {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** One style's file and what has been parsed from it. */
    private static final class Sheet {
        final String resource;
        final Map<String, Object> cache = new ConcurrentHashMap<>();
        volatile JsonObject root;

        Sheet(String resource) {
            this.resource = resource;
            this.root = load(resource);
        }
    }

    private static final Sheet JELLO6 = new Sheet("assets/sigma/ui6/tokens.json");
    private static final Sheet JELLO5 = new Sheet("assets/sigma/ui6/tokens-jello5.json");
    private static volatile Sheet active = JELLO6;
    /** The thread inside {@link JelloUi#jello5} or {@link JelloUi#jello6}, or null: its reads use {@link #pinnedSheet}. */
    private static volatile Thread pinned;
    private static volatile Sheet pinnedSheet = JELLO5;

    static {
        checkKeys();
    }

    private Ui6Tokens() {
    }

    /** Called by {@link JelloUi} when the style changes. */
    static void use(JelloUi.Style style) {
        active = style == JelloUi.Style.JELLO5 ? JELLO5 : JELLO6;
    }

    /** Called by {@link JelloUi}'s pins: {@code thread} reads {@code style}'s sheet until it is unpinned (null). */
    static void pin(Thread thread, JelloUi.Style style) {
        pinnedSheet = style == JelloUi.Style.JELLO5 ? JELLO5 : JELLO6;
        pinned = thread;
    }

    /** The sheet this thread reads: the pinned style's inside a {@link JelloUi} pin, else the active style's. */
    private static Sheet sheet() {
        return pinned == Thread.currentThread() ? pinnedSheet : active;
    }

    /** A font entry: {@code key} is the token name, {@code file} the TTF in {@code assets/sigma/gui/font/}. */
    public record FontSpec(String key, String family, int weight, String file) {
    }

    /** A text style: the font token it uses, its size in logical units and the line height as a multiple of the size. */
    public record TypeStyle(String name, String fontKey, float size, float lineHeight) {
        public TypeStyle withSize(float newSize) {
            return new TypeStyle(this.name, this.fontKey, newSize, this.lineHeight);
        }
    }

    private static JsonObject load(String resource) {
        try (InputStream in = Ui6Tokens.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Missing " + resource);
            }

            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Couldn't read the UI 6 tokens {}, using built-in values", resource, e);
            return new JsonObject();
        }
    }

    /** Both styles promise the same keys: say so in the log when an edit broke that. */
    private static void checkKeys() {
        Set<String> six = keys("", JELLO6.root, new HashSet<>());
        Set<String> five = keys("", JELLO5.root, new HashSet<>());
        Set<String> onlySix = new TreeSet<>(six);
        onlySix.removeAll(five);
        Set<String> onlyFive = new TreeSet<>(five);
        onlyFive.removeAll(six);
        if (!onlySix.isEmpty() || !onlyFive.isEmpty()) {
            LOGGER.warn("UI 6 token files differ: only in Jello 6 {}, only in Jello 5 {}", onlySix, onlyFive);
        }
    }

    private static Set<String> keys(String prefix, JsonObject node, Set<String> into) {
        for (Map.Entry<String, JsonElement> entry : node.entrySet()) {
            String path = prefix + entry.getKey();
            if (entry.getValue().isJsonObject()) {
                keys(path + ".", entry.getValue().getAsJsonObject(), into);
            } else {
                into.add(path);
            }
        }

        return into;
    }

    /** Re-reads both files (dev reload). */
    public static void reload() {
        for (Sheet sheet : new Sheet[]{JELLO6, JELLO5}) {
            sheet.root = load(sheet.resource);
            sheet.cache.clear();
        }
    }

    /** Something built from tokens, made once per style and reload. {@code build} must not call {@code derived}. */
    @SuppressWarnings("unchecked")
    public static <T> T derived(String key, Supplier<T> build) {
        return (T) sheet().cache.computeIfAbsent("derived." + key, k -> build.get());
    }

    private static JsonElement find(String path) {
        Sheet sheet = sheet();
        JsonElement found = find(sheet.root, path);
        return found != null || sheet == JELLO6 ? found : find(JELLO6.root, path);
    }

    private static JsonElement find(JsonObject root, String path) {
        JsonElement node = root;
        for (String part : path.split("\\.")) {
            if (node == null || !node.isJsonObject()) {
                return null;
            }

            node = node.getAsJsonObject().get(part);
        }

        return node;
    }

    public static float number(String path, float fallback) {
        JsonElement e = find(path);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsFloat() : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public static String string(String path, String fallback) {
        JsonElement e = find(path);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }

    public static int color(String path, int fallback) {
        JsonElement e = find(path);
        if (e == null || !e.isJsonPrimitive()) {
            return fallback;
        }

        try {
            return Ui6Color.parse(e.getAsString());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    /** An array of colours, e.g. {@code color.avatar}. */
    public static int[] colors(String path, int... fallback) {
        return (int[]) sheet().cache.computeIfAbsent("colors." + path, key -> {
            JsonElement e = find(path);
            if (e == null || !e.isJsonArray() || e.getAsJsonArray().isEmpty()) {
                return fallback;
            }

            int[] out = new int[e.getAsJsonArray().size()];
            for (int i = 0; i < out.length; i++) {
                try {
                    out[i] = Ui6Color.parse(e.getAsJsonArray().get(i).getAsString());
                } catch (RuntimeException ex) {
                    out[i] = fallback.length == 0 ? 0xFFFF00FF : fallback[i % fallback.length];
                }
            }

            return out;
        });
    }

    /** {@code size.<name>}: a fixed widget size. */
    public static float size(String name) {
        return number("size." + name, switch (name) {
            case "toggleWidth" -> 34.0F;
            case "toggleHeight", "keycapHeight" -> 20.0F;
            case "toggleKnob" -> 16.0F;
            case "check", "badgeHeight" -> 18.0F;
            case "sliderTrack", "scrollbar" -> 4.0F;
            case "sliderKnob" -> 14.0F;
            case "sliderRing", "focusRing" -> 2.0F;
            case "chipHeight" -> 24.0F;
            case "menuRow" -> 30.0F;
            case "scrollbarHover" -> 6.0F;
            case "toastWidth" -> 290.0F;
            case "fieldBorder" -> 1.5F;
            case "avatarRounding" -> 0.24F;
            default -> 16.0F;
        });
    }

    /** {@code color.<name>}. */
    public static int color(String name) {
        return color("color." + name, switch (name) {
            case "accent" -> 0xFF3D99F6;
            case "accentHover" -> 0xFF5AAAF8;
            case "accentPressed" -> 0xFF2F86E0;
            case "card" -> 0xFFFFFFFF;
            case "panel" -> 0xFFF4F5F7;
            case "scrim" -> 0x66000000;
            case "ink" -> 0xFF010101;
            case "inkMuted" -> 0x99010101;
            case "inkFaint" -> 0x66010101;
            case "inkInverse" -> 0xFFFEFEFE;
            case "inkOnAccent" -> 0xFFFFFFFF;
            case "divider" -> 0x1A000000;
            case "danger" -> 0xFFE5534B;
            case "success" -> 0xFF34C759;
            case "warning" -> 0xFFF5A524;
            default -> 0xFFFF00FF;
        });
    }

    /** {@code radius.<name>}. */
    public static float radius(String name) {
        return number("radius." + name, switch (name) {
            case "control" -> 10.0F;
            case "card" -> 14.0F;
            case "glass" -> 22.0F;
            case "pill" -> 9999.0F;
            default -> 8.0F;
        });
    }

    /** {@code spacing.<name>}. */
    public static float spacing(String name) {
        return number("spacing." + name, switch (name) {
            case "xs" -> 4.0F;
            case "sm" -> 8.0F;
            case "md" -> 12.0F;
            case "lg" -> 16.0F;
            case "xl" -> 24.0F;
            case "xxl" -> 32.0F;
            default -> 8.0F;
        });
    }

    /** {@code motion.spring.<name>}: response and damping ratio as {@link Spring.Params}. */
    public static Spring.Params spring(String name) {
        return (Spring.Params) sheet().cache.computeIfAbsent("spring." + name, key -> {
            Spring.Params fallback = switch (name) {
                case "bouncy" -> Spring.BOUNCY;
                case "gentle" -> Spring.GENTLE;
                case "quick" -> Spring.QUICK;
                default -> Spring.SNAPPY;
            };
            return new Spring.Params(
                    number("motion.spring." + name + ".response", fallback.response()),
                    number("motion.spring." + name + ".damping", fallback.damping()));
        });
    }

    /** {@code shadow.<name>}. */
    public static ShadowStyle shadow(String name) {
        return (ShadowStyle) sheet().cache.computeIfAbsent("shadow." + name, key -> {
            String p = "shadow." + name + ".";
            return new ShadowStyle(number(p + "dx", 0.0F), number(p + "dy", 4.0F), number(p + "blur", 16.0F),
                    number(p + "spread", 0.0F), color(p + "color", 0x26001628));
        });
    }

    /** {@code glass.<name>} ("default", "tinted", "dark", "scrim" or "sheet"). */
    public static GlassStyle glass(String name) {
        // Not computeIfAbsent: the shadow lookup below uses the same map.
        Sheet sheet = sheet();
        GlassStyle cached = (GlassStyle) sheet.cache.get("glass." + name);
        if (cached == null) {
            String p = "glass." + name + ".";
            cached = new GlassStyle(
                    color(p + "tint", 0xFFFFFFFF),
                    number(p + "tintStrength", 0.22F),
                    number(p + "saturation", 1.5F),
                    number(p + "borderWidth", 1.0F),
                    number(p + "borderAlpha", 0.5F),
                    string(p + "shadow", "glass").equals("none") ? null : shadow(string(p + "shadow", "glass")),
                    !string(p + "dimBright", "true").equals("false"));
            sheet.cache.put("glass." + name, cached);
        }

        return cached;
    }

    /** The corner radius that goes with {@link #glass}. */
    public static float glassRadius(String name) {
        return number("glass." + name + ".radius", radius("glass"));
    }

    /** {@code glass.backdrop.levels}: how many Kawase down passes build the blurred backdrop (1 to 5). */
    public static int backdropLevels() {
        return Math.max(1, Math.min(5, Math.round(number("glass.backdrop.levels", 3.0F))));
    }

    /** {@code font.<key>}. */
    public static FontSpec font(String key) {
        return (FontSpec) sheet().cache.computeIfAbsent("font." + key, k -> {
            String[] defaults = switch (key) {
                case "bodyMedium" -> new String[]{"Helvetica Neue", "500", "helvetica-neue-medium.ttf"};
                case "title", "ui" -> new String[]{"Helvetica Neue", "500", "helvetica-neue-medium.ttf"};
                case "uiRegular" -> new String[]{"Helvetica Neue", "400", "regular.ttf"};
                default -> new String[]{"Helvetica Neue", "300", "helvetica-neue-light.ttf"};
            };
            String p = "font." + key + ".";
            return new FontSpec(key, string(p + "family", defaults[0]),
                    Math.round(number(p + "weight", Integer.parseInt(defaults[1]))), string(p + "file", defaults[2]));
        });
    }

    /** {@code type.<name>}: caption, body, bodyLarge, label, title, headline or display. */
    public static TypeStyle type(String name) {
        return (TypeStyle) sheet().cache.computeIfAbsent("type." + name, key -> {
            String p = "type." + name + ".";
            String fallbackFont = switch (name) {
                case "label", "micro", "control", "button", "tab", "field" -> "ui";
                case "small" -> "uiRegular";
                case "title", "headline", "display" -> "title";
                default -> "body";
            };
            float fallbackSize = switch (name) {
                case "micro" -> 10.0F;
                case "small" -> 11.0F;
                case "control", "field" -> 12.5F;
                case "button", "tab" -> 13.0F;
                case "caption" -> 12.0F;
                case "bodyLarge" -> 18.0F;
                case "title" -> 22.0F;
                case "headline" -> 28.0F;
                case "display" -> 40.0F;
                default -> 14.0F;
            };
            return new TypeStyle(name, string(p + "font", fallbackFont), number(p + "size", fallbackSize), number(p + "line", 1.3F));
        });
    }
}

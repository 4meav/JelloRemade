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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The design tokens, read from {@code assets/sigma/ui6/tokens.json} (the file the launcher is meant to read too).
 *
 * <p>Every accessor takes a name from the file ({@code "shadow.card"} is {@code shadow(" card")}) and falls back to the
 * hard-coded Jello value when the file or the entry is missing, so a bad edit cannot take the UI down. Lengths are
 * logical units, colours {@code #RRGGBB} or {@code #RRGGBBAA}.
 */
public final class Ui6Tokens {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String RESOURCE = "assets/sigma/ui6/tokens.json";

    private static final Map<String, Object> CACHE = new ConcurrentHashMap<>();
    private static volatile JsonObject root = load();

    private Ui6Tokens() {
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

    private static JsonObject load() {
        try (InputStream in = Ui6Tokens.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IOException("Missing " + RESOURCE);
            }

            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Couldn't read the UI 6 tokens, using built-in values", e);
            return new JsonObject();
        }
    }

    /** Re-reads the file (dev reload). */
    public static void reload() {
        CACHE.clear();
        root = load();
    }

    private static JsonElement find(String path) {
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
        return (Spring.Params) CACHE.computeIfAbsent("spring." + name, key -> {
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
        return (ShadowStyle) CACHE.computeIfAbsent("shadow." + name, key -> {
            String p = "shadow." + name + ".";
            return new ShadowStyle(number(p + "dx", 0.0F), number(p + "dy", 4.0F), number(p + "blur", 16.0F),
                    number(p + "spread", 0.0F), color(p + "color", 0x26001628));
        });
    }

    /** {@code glass.<name>} ("default", "tinted" or "dark"). */
    public static GlassStyle glass(String name) {
        // Not computeIfAbsent: the shadow lookup below uses the same map.
        GlassStyle cached = (GlassStyle) CACHE.get("glass." + name);
        if (cached == null) {
            String p = "glass." + name + ".";
            cached = new GlassStyle(
                    color(p + "tint", 0xFFFFFFFF),
                    number(p + "tintStrength", 0.22F),
                    number(p + "saturation", 1.5F),
                    number(p + "borderWidth", 1.0F),
                    number(p + "borderAlpha", 0.5F),
                    shadow(string(p + "shadow", "glass")));
            CACHE.put("glass." + name, cached);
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
        return (FontSpec) CACHE.computeIfAbsent("font." + key, k -> {
            String[] defaults = switch (key) {
                case "bodyMedium" -> new String[]{"Helvetica Neue", "500", "helvetica-neue-medium.ttf"};
                case "title" -> new String[]{"SF UI Display", "700", "sf-ui-display-bold.ttf"};
                case "ui" -> new String[]{"SF UI Display", "500", "sf-ui-display-medium.ttf"};
                case "uiRegular" -> new String[]{"SF UI Display", "400", "sf-ui-display-regular.ttf"};
                default -> new String[]{"Helvetica Neue", "300", "helvetica-neue-light.ttf"};
            };
            String p = "font." + key + ".";
            return new FontSpec(key, string(p + "family", defaults[0]),
                    Math.round(number(p + "weight", Integer.parseInt(defaults[1]))), string(p + "file", defaults[2]));
        });
    }

    /** {@code type.<name>}: caption, body, bodyLarge, label, title, headline or display. */
    public static TypeStyle type(String name) {
        return (TypeStyle) CACHE.computeIfAbsent("type." + name, key -> {
            String p = "type." + name + ".";
            String fallbackFont = switch (name) {
                case "label" -> "ui";
                case "title", "headline", "display" -> "title";
                default -> "body";
            };
            float fallbackSize = switch (name) {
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

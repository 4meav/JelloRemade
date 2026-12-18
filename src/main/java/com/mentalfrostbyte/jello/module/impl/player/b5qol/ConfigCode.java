package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A shareable config code: {@code JELLO1:} + base64url(deflate(UTF-8 JSON)) + {@code .} + the CRC32 of the base64 text
 * as 8 hex digits. The JSON is
 * {@code {"v":1, "mode":"jello"|"legit", "name":"…", "modules":{"Name":{"on":true, "settings":{…}, "modes":{"Mode":{…}}}},
 * "keybinds":{"Name":"key.keyboard.r"}}}, with only what differs from the defaults ({@link ConfigCodeValues} builds and
 * checks the setting values).
 * <p>A code is untrusted input. {@link #decode} checks the length (64 KB), the prefix, the checksum (before anything is
 * unpacked), the base64, the unpacked size (512 KB), the UTF-8, then reads the JSON strictly: no lenient syntax, no
 * duplicate keys, at most {@value #MAX_DEPTH} levels deep, capped string and list sizes. Fields it does not know are
 * ignored and counted. Nothing here touches the game: no Minecraft classes.
 */
public final class ConfigCode {
    public static final String PREFIX = "JELLO";
    public static final int VERSION = 1;
    public static final int MAX_CODE_CHARS = 64 * 1024;
    public static final int MAX_UNPACKED_BYTES = 512 * 1024;
    public static final int MAX_NAME = 32;
    public static final int MAX_MODULES = 1024;
    public static final int MAX_SETTINGS = 512;
    public static final int MAX_KEYBINDS = 1024;
    public static final int MAX_DEPTH = 8;
    public static final int MAX_STRING = 512;
    public static final int MAX_LIST = 4096;
    /** The name a code gets when its own is empty once cleaned. */
    public static final String DEFAULT_NAME = "Imported";

    /** A module or setting name: printable, no control characters, at most 64 characters. */
    private static final Pattern IDENT = Pattern.compile("[^\\p{Cntrl}§]{1,64}");
    /** A key name as {@code KeyManager} stores it, optionally a Ctrl chord. */
    public static final Pattern KEY = Pattern.compile("(ctrl\\+)?key\\.(keyboard|mouse)\\.[a-z0-9._-]{1,40}");
    private static final Pattern BASE64URL = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern CHECK = Pattern.compile("[0-9a-fA-F]{8}");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private ConfigCode() {
    }

    /** The mode a code was made in. */
    public enum Mode {
        JELLO("jello"), LEGIT("legit");

        public final String id;

        Mode(String id) {
            this.id = id;
        }

        static @Nullable Mode of(String id) {
            for (Mode mode : values()) {
                if (mode.id.equals(id)) {
                    return mode;
                }
            }
            return null;
        }
    }

    /** One module in a code: on or off, its changed settings, and its modes' changed settings. */
    public record ModuleState(boolean on, Map<String, JsonElement> settings, Map<String, Map<String, JsonElement>> modes) {
        public ModuleState {
            settings = Collections.unmodifiableMap(new LinkedHashMap<>(settings));
            modes = Collections.unmodifiableMap(new LinkedHashMap<>(modes));
        }

        public int settingCount() {
            return this.settings.size() + this.modes.values().stream().mapToInt(Map::size).sum();
        }
    }

    /**
     * What a code holds. {@code mode} is null for a mode this version does not know. {@code unknown} counts the fields
     * and entries that were left out when it was read.
     */
    public record Payload(@Nullable Mode mode, String name, Map<String, ModuleState> modules, Map<String, String> keybinds, int unknown) {
        public Payload {
            modules = Collections.unmodifiableMap(new LinkedHashMap<>(modules));
            keybinds = Collections.unmodifiableMap(new LinkedHashMap<>(keybinds));
        }
    }

    /** Why a code cannot be read. */
    public enum Error {
        /** Not a Jello code at all. */
        NOT_A_CODE,
        /** Its checksum does not match, it is cut off, or what it unpacks to is not a valid code. */
        DAMAGED,
        /** Over {@link #MAX_CODE_CHARS}; {@link Result#detail} is its length. */
        TOO_LONG,
        /** Unpacks past {@link #MAX_UNPACKED_BYTES}. */
        UNPACKS_TOO_BIG,
        /** A newer code version; {@link Result#detail} is that version. */
        NEWER_VERSION
    }

    /** A payload, or an error with a detail number (see {@link Error}). */
    public record Result(@Nullable Payload payload, @Nullable Error error, long detail) {
        static Result ok(Payload payload) {
            return new Result(payload, null, 0);
        }

        static Result fail(Error error, long detail) {
            return new Result(null, error, detail);
        }

        static Result fail(Error error) {
            return fail(error, 0);
        }
    }

    // ---------------------------------------------------------------- encode

    /** The code for {@code payload} (its {@code unknown} count is not written). */
    public static String encode(Payload payload) {
        byte[] json = GSON.toJson(toJson(payload)).getBytes(StandardCharsets.UTF_8);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try {
            deflater.setInput(json);
            deflater.finish();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                packed.write(buffer, 0, deflater.deflate(buffer));
            }
        } finally {
            deflater.end();
        }
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
        return PREFIX + VERSION + ":" + body + "." + String.format("%08x", crc(body));
    }

    static JsonObject toJson(Payload payload) {
        JsonObject root = new JsonObject();
        root.addProperty("v", VERSION);
        if (payload.mode() != null) {
            root.addProperty("mode", payload.mode().id);
        }
        root.addProperty("name", payload.name());
        JsonObject modules = new JsonObject();
        payload.modules().forEach((name, state) -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("on", state.on());
            if (!state.settings().isEmpty()) {
                entry.add("settings", settingsJson(state.settings()));
            }
            if (!state.modes().isEmpty()) {
                JsonObject modes = new JsonObject();
                state.modes().forEach((mode, settings) -> modes.add(mode, settingsJson(settings)));
                entry.add("modes", modes);
            }
            modules.add(name, entry);
        });
        root.add("modules", modules);
        if (!payload.keybinds().isEmpty()) {
            JsonObject keybinds = new JsonObject();
            payload.keybinds().forEach(keybinds::addProperty);
            root.add("keybinds", keybinds);
        }
        return root;
    }

    private static JsonObject settingsJson(Map<String, JsonElement> settings) {
        JsonObject object = new JsonObject();
        settings.forEach((name, value) -> object.add(name, value.deepCopy()));
        return object;
    }

    private static long crc(String body) {
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.US_ASCII));
        return crc.getValue();
    }

    // ---------------------------------------------------------------- decode

    /** Reads a code (whitespace anywhere in it is ignored, as chat and clipboards add line breaks). */
    public static Result decode(@Nullable String text) {
        if (text == null) {
            return Result.fail(Error.NOT_A_CODE);
        }
        StringBuilder stripped = new StringBuilder(Math.min(text.length(), MAX_CODE_CHARS + 1));
        long length = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c)) {
                length++;
                if (stripped.length() <= MAX_CODE_CHARS) {
                    stripped.append(c);
                }
            }
        }
        if (length == 0) {
            return Result.fail(Error.NOT_A_CODE);
        }
        if (length > MAX_CODE_CHARS) {
            return stripped.indexOf(PREFIX) == 0 ? Result.fail(Error.TOO_LONG, length) : Result.fail(Error.NOT_A_CODE);
        }
        String code = stripped.toString();

        if (!code.startsWith(PREFIX)) {
            return Result.fail(Error.NOT_A_CODE);
        }
        int colon = code.indexOf(':');
        String digits = colon < 0 ? "" : code.substring(PREFIX.length(), colon);
        if (digits.isEmpty() || digits.length() > 3 || !digits.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return Result.fail(Error.NOT_A_CODE);
        }
        int version = Integer.parseInt(digits);
        if (version > VERSION) {
            return Result.fail(Error.NEWER_VERSION, version);
        }
        if (version != VERSION) {
            return Result.fail(Error.NOT_A_CODE);
        }

        String rest = code.substring(colon + 1);
        int dot = rest.lastIndexOf('.');
        if (dot <= 0) {
            return Result.fail(Error.DAMAGED);
        }
        String body = rest.substring(0, dot);
        String check = rest.substring(dot + 1);
        if (!BASE64URL.matcher(body).matches() || !CHECK.matcher(check).matches()
                || crc(body) != Long.parseLong(check, 16)) {
            return Result.fail(Error.DAMAGED);
        }

        byte[] packed;
        try {
            packed = Base64.getUrlDecoder().decode(body);
        } catch (IllegalArgumentException exception) {
            return Result.fail(Error.DAMAGED);
        }

        byte[] json;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    return Result.fail(Error.DAMAGED); // cut off
                }
                if (out.size() + n > MAX_UNPACKED_BYTES) {
                    return Result.fail(Error.UNPACKS_TOO_BIG);
                }
                out.write(buffer, 0, n);
            }
            if (inflater.getRemaining() > 0) {
                return Result.fail(Error.DAMAGED); // something after the end
            }
            json = out.toByteArray();
        } catch (DataFormatException exception) {
            return Result.fail(Error.DAMAGED);
        } finally {
            inflater.end();
        }

        String jsonText;
        try {
            jsonText = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(json)).toString();
        } catch (CharacterCodingException exception) {
            return Result.fail(Error.DAMAGED);
        }

        JsonElement root;
        try (JsonReader reader = new JsonReader(new StringReader(jsonText))) {
            reader.setStrictness(Strictness.STRICT);
            root = readValue(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                return Result.fail(Error.DAMAGED);
            }
        } catch (IOException | IllegalStateException | NumberFormatException exception) {
            return Result.fail(Error.DAMAGED);
        }
        return root.isJsonObject() ? payload(root.getAsJsonObject(), version) : Result.fail(Error.DAMAGED);
    }

    /** Strict, depth-capped JSON: duplicate keys, long strings and long lists are refused. */
    private static JsonElement readValue(JsonReader reader, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("too deep");
        }
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (key.length() > MAX_STRING || object.has(key)) {
                        throw new IOException("bad key");
                    }
                    if (object.size() >= MAX_LIST) {
                        throw new IOException("too many keys");
                    }
                    object.add(key, readValue(reader, depth + 1));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    if (array.size() >= MAX_LIST) {
                        throw new IOException("list too long");
                    }
                    array.add(readValue(reader, depth + 1));
                }
                reader.endArray();
                return array;
            }
            case STRING -> {
                String value = reader.nextString();
                if (value.length() > MAX_STRING) {
                    throw new IOException("string too long");
                }
                return new JsonPrimitive(value);
            }
            case NUMBER -> {
                String number = reader.nextString();
                if (number.length() > 32) {
                    throw new IOException("number too long");
                }
                return new JsonPrimitive(new BigDecimal(number));
            }
            case BOOLEAN -> {
                return new JsonPrimitive(reader.nextBoolean());
            }
            case NULL -> {
                reader.nextNull();
                return JsonNull.INSTANCE;
            }
            default -> throw new IOException("unexpected " + reader.peek());
        }
    }

    private static Result payload(JsonObject root, int prefixVersion) {
        int unknown = 0;
        JsonElement v = root.get("v");
        Integer version = integer(v);
        if (version == null) {
            return Result.fail(Error.DAMAGED);
        }
        if (version > VERSION) {
            return Result.fail(Error.NEWER_VERSION, version);
        }
        if (version != prefixVersion) {
            return Result.fail(Error.DAMAGED);
        }

        Mode mode = null;
        JsonElement modeElement = root.get("mode");
        if (string(modeElement) != null) {
            mode = Mode.of(string(modeElement));
        }
        if (mode == null) {
            unknown++;
        }

        String name = cleanName(string(root.get("name")));

        Map<String, ModuleState> modules = new LinkedHashMap<>();
        JsonElement modulesElement = root.get("modules");
        if (modulesElement != null) {
            if (!modulesElement.isJsonObject() || modulesElement.getAsJsonObject().size() > MAX_MODULES) {
                return Result.fail(Error.DAMAGED);
            }
            for (Map.Entry<String, JsonElement> entry : modulesElement.getAsJsonObject().entrySet()) {
                if (!IDENT.matcher(entry.getKey()).matches() || !entry.getValue().isJsonObject()) {
                    unknown++;
                    continue;
                }
                int[] counter = {0};
                ModuleState state = moduleState(entry.getValue().getAsJsonObject(), counter);
                unknown += counter[0];
                if (state == null) {
                    return Result.fail(Error.DAMAGED);
                }
                modules.put(entry.getKey(), state);
            }
        }

        Map<String, String> keybinds = new LinkedHashMap<>();
        JsonElement keybindsElement = root.get("keybinds");
        if (keybindsElement != null) {
            if (!keybindsElement.isJsonObject() || keybindsElement.getAsJsonObject().size() > MAX_KEYBINDS) {
                return Result.fail(Error.DAMAGED);
            }
            for (Map.Entry<String, JsonElement> entry : keybindsElement.getAsJsonObject().entrySet()) {
                String key = string(entry.getValue());
                if (IDENT.matcher(entry.getKey()).matches() && key != null && KEY.matcher(key).matches()) {
                    keybinds.put(entry.getKey(), key);
                } else {
                    unknown++;
                }
            }
        }

        for (String field : root.keySet()) {
            if (!field.equals("v") && !field.equals("mode") && !field.equals("name") && !field.equals("modules") && !field.equals("keybinds")) {
                unknown++;
            }
        }
        return Result.ok(new Payload(mode, name, modules, keybinds, unknown));
    }

    /** Null when the entry is malformed beyond skipping (too many settings). */
    private static @Nullable ModuleState moduleState(JsonObject entry, int[] unknown) {
        boolean on = false;
        JsonElement onElement = entry.get("on");
        if (onElement != null) {
            if (onElement.isJsonPrimitive() && onElement.getAsJsonPrimitive().isBoolean()) {
                on = onElement.getAsBoolean();
            } else {
                unknown[0]++;
            }
        }
        Map<String, JsonElement> settings = settings(entry.get("settings"), unknown);
        if (settings == null) {
            return null;
        }
        Map<String, Map<String, JsonElement>> modes = new LinkedHashMap<>();
        JsonElement modesElement = entry.get("modes");
        if (modesElement != null) {
            if (!modesElement.isJsonObject() || modesElement.getAsJsonObject().size() > 64) {
                return null;
            }
            for (Map.Entry<String, JsonElement> mode : modesElement.getAsJsonObject().entrySet()) {
                if (!IDENT.matcher(mode.getKey()).matches()) {
                    unknown[0]++;
                    continue;
                }
                Map<String, JsonElement> modeSettings = settings(mode.getValue(), unknown);
                if (modeSettings == null) {
                    return null;
                }
                modes.put(mode.getKey(), modeSettings);
            }
        }
        for (String field : entry.keySet()) {
            if (!field.equals("on") && !field.equals("settings") && !field.equals("modes")) {
                unknown[0]++;
            }
        }
        return new ModuleState(on, settings, modes);
    }

    private static @Nullable Map<String, JsonElement> settings(@Nullable JsonElement element, int[] unknown) {
        Map<String, JsonElement> settings = new LinkedHashMap<>();
        if (element == null) {
            return settings;
        }
        if (!element.isJsonObject() || element.getAsJsonObject().size() > MAX_SETTINGS) {
            return null;
        }
        for (Map.Entry<String, JsonElement> setting : element.getAsJsonObject().entrySet()) {
            if (IDENT.matcher(setting.getKey()).matches() && !setting.getValue().isJsonNull()) {
                settings.put(setting.getKey(), setting.getValue());
            } else {
                unknown[0]++;
            }
        }
        return settings;
    }

    /**
     * A profile name made safe: control characters and the characters a file name cannot hold are dropped, spaces
     * collapsed, at most {@value #MAX_NAME} characters; {@value #DEFAULT_NAME} when nothing is left.
     */
    public static String cleanName(@Nullable String name) {
        if (name == null) {
            return DEFAULT_NAME;
        }
        StringBuilder clean = new StringBuilder();
        name.codePoints().forEach(c -> {
            if (Character.isISOControl(c) || "/\\:*?\"<>|§".indexOf(c) >= 0 || Character.getType(c) == Character.FORMAT) {
                return;
            }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (!clean.isEmpty() && clean.charAt(clean.length() - 1) != ' ') {
                    clean.append(' ');
                }
                return;
            }
            clean.appendCodePoint(c);
        });
        String result = clean.toString().trim().replace("..", ".");
        if (result.codePointCount(0, result.length()) > MAX_NAME) {
            result = result.substring(0, result.offsetByCodePoints(0, MAX_NAME)).trim();
        }
        return result.isEmpty() || result.equals(".") ? DEFAULT_NAME : result;
    }

    private static @Nullable String string(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() ? element.getAsString() : null;
    }

    private static @Nullable Integer integer(@Nullable JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return element.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException exception) {
            return null;
        }
    }
}

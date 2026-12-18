package com.mentalfrostbyte.jello.music.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Album;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Disallows;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Image;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Page;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playlist;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Queue;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.SearchResult;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads Spotify's JSON into {@link SpotifyModels}. Missing fields read as empty, never as an error. */
public final class SpotifyJson {
    private SpotifyJson() {
    }

    static JsonObject object(String body) {
        if (body == null || body.isBlank()) {
            return new JsonObject();
        }
        try {
            JsonElement e = JsonParser.parseString(body);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    public static Playback playback(String body, long now) {
        JsonObject o = object(body);
        if (o.size() == 0) {
            return Playback.EMPTY;
        }
        Track track = track(obj(o, "item"));
        Device device = o.has("device") && o.get("device").isJsonObject() ? device(o.getAsJsonObject("device")) : null;
        JsonObject context = obj(o, "context");
        return new Playback(track, device, bool(o, "is_playing"), num(o, "progress_ms"), bool(o, "shuffle_state"),
                Repeat.parse(str(o, "repeat_state")), disallows(obj(o, "actions")),
                context == null ? null : str(context, "uri"), context == null ? null : str(context, "type"), now);
    }

    /** {@code actions.disallows} (an object of true flags); older answers put the flags right on {@code actions}. */
    static Disallows disallows(JsonObject actions) {
        if (actions == null) {
            return Disallows.NONE;
        }
        JsonObject flags = obj(actions, "disallows");
        if (flags == null) {
            flags = actions;
        }
        Set<String> set = new HashSet<>();
        for (Map.Entry<String, JsonElement> e : flags.entrySet()) {
            JsonElement v = e.getValue();
            if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean() && v.getAsBoolean()) {
                set.add(e.getKey());
            }
        }
        return new Disallows(set);
    }

    static Device device(JsonObject d) {
        return new Device(str(d, "id"), str(d, "name"), str(d, "type"), bool(d, "is_active"), bool(d, "is_restricted"),
                !d.has("supports_volume") || bool(d, "supports_volume"), (int) num(d, "volume_percent"));
    }

    public static List<Device> devices(String body) {
        List<Device> out = new ArrayList<>();
        for (JsonObject d : objects(arr(object(body), "devices"))) {
            out.add(device(d));
        }
        return out;
    }

    /** A track or an episode; null for null or an item Spotify left out (a local file without id still reads). */
    static Track track(JsonObject t) {
        if (t == null) {
            return null;
        }
        boolean episode = "episode".equals(str(t, "type"));
        List<String> artists = new ArrayList<>();
        List<Image> art;
        String album;
        if (episode) {
            JsonObject show = obj(t, "show");
            if (show != null) {
                artists.add(str(show, "name"));
            }
            art = images(arr(t, "images"));
            if (art.isEmpty() && show != null) {
                art = images(arr(show, "images"));
            }
            album = show == null ? "" : str(show, "name");
        } else {
            for (JsonObject a : objects(arr(t, "artists"))) {
                artists.add(str(a, "name"));
            }
            JsonObject al = obj(t, "album");
            art = al == null ? List.of() : images(arr(al, "images"));
            album = al == null ? "" : str(al, "name");
        }
        JsonObject urls = obj(t, "external_urls");
        return new Track(str(t, "id"), str(t, "uri"), str(t, "name"), artists, album, art, num(t, "duration_ms"),
                bool(t, "explicit"), episode, urls == null ? "" : str(urls, "spotify"));
    }

    static List<Image> images(JsonArray a) {
        List<Image> out = new ArrayList<>();
        for (JsonObject i : objects(a)) {
            String url = str(i, "url");
            if (!url.isEmpty()) {
                out.add(new Image(url, (int) num(i, "width"), (int) num(i, "height")));
            }
        }
        return out;
    }

    public static Queue queue(String body) {
        JsonObject o = object(body);
        List<Track> next = new ArrayList<>();
        for (JsonObject t : objects(arr(o, "queue"))) {
            Track track = track(t);
            if (track != null) {
                next.add(track);
            }
        }
        return new Queue(track(obj(o, "currently_playing")), next);
    }

    public static String displayName(String body) {
        JsonObject o = object(body);
        String name = str(o, "display_name");
        return name.isEmpty() ? str(o, "id") : name;
    }

    public static Page<Playlist> playlists(String body) {
        JsonObject o = object(body);
        List<Playlist> out = new ArrayList<>();
        for (JsonObject p : objects(arr(o, "items"))) {
            JsonObject count = obj(p, "items");
            if (count == null) {
                count = obj(p, "tracks");
            }
            JsonObject urls = obj(p, "external_urls");
            out.add(new Playlist(str(p, "id"), str(p, "uri"), str(p, "name"), count == null ? 0 : (int) num(count, "total"),
                    images(arr(p, "images")), urls == null ? "" : str(urls, "spotify")));
        }
        return new Page<>(out, (int) num(o, "total"));
    }

    /** A page of saved or playlist entries: each wraps its song as {@code track} (or {@code item}). */
    public static Page<Track> savedTracks(String body) {
        JsonObject o = object(body);
        return new Page<>(wrapped(arr(o, "items")), (int) num(o, "total"));
    }

    public static List<Track> recentlyPlayed(String body) {
        return wrapped(arr(object(body), "items"));
    }

    private static List<Track> wrapped(JsonArray items) {
        List<Track> out = new ArrayList<>();
        for (JsonObject entry : objects(items)) {
            JsonObject t = obj(entry, "track");
            if (t == null) {
                t = obj(entry, "item");
            }
            Track track = track(t);
            if (track != null) {
                out.add(track);
            }
        }
        return out;
    }

    public static SearchResult search(String body) {
        JsonObject o = object(body);
        JsonObject tracks = obj(o, "tracks");
        List<Track> ts = new ArrayList<>();
        int trackTotal = 0;
        if (tracks != null) {
            for (JsonObject t : objects(arr(tracks, "items"))) {
                Track track = track(t);
                if (track != null) {
                    ts.add(track);
                }
            }
            trackTotal = (int) num(tracks, "total");
        }
        JsonObject albums = obj(o, "albums");
        List<Album> as = new ArrayList<>();
        int albumTotal = 0;
        if (albums != null) {
            for (JsonObject a : objects(arr(albums, "items"))) {
                List<String> artists = new ArrayList<>();
                for (JsonObject ar : objects(arr(a, "artists"))) {
                    artists.add(str(ar, "name"));
                }
                JsonObject urls = obj(a, "external_urls");
                as.add(new Album(str(a, "id"), str(a, "uri"), str(a, "name"), artists, images(arr(a, "images")),
                        urls == null ? "" : str(urls, "spotify")));
            }
            albumTotal = (int) num(albums, "total");
        }
        return new SearchResult(new Page<>(ts, trackTotal), new Page<>(as, albumTotal));
    }

    /** {@code [true, false]}. */
    public static List<Boolean> booleans(String body) {
        List<Boolean> out = new ArrayList<>();
        try {
            JsonElement e = JsonParser.parseString(body == null ? "" : body);
            if (e.isJsonArray()) {
                for (JsonElement b : e.getAsJsonArray()) {
                    out.add(b.isJsonPrimitive() && b.getAsBoolean());
                }
            }
        } catch (RuntimeException ignored) {
            // read as none
        }
        return out;
    }

    /** {@code error.reason} of a Web API error, else {@code error.message}; "" when neither. */
    public static String errorReason(String body) {
        JsonObject o = object(body);
        JsonObject error = obj(o, "error");
        if (error == null) {
            return str(o, "reason");
        }
        String reason = str(error, "reason");
        return reason.isEmpty() ? str(error, "message") : reason;
    }

    /** {@code error} of an accounts (token) error: "invalid_grant", "invalid_client", ... */
    public static String tokenError(String body) {
        JsonObject o = object(body);
        JsonElement e = o.get("error");
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    /** {@code error_description} of an accounts error. */
    public static String tokenErrorDescription(String body) {
        return str(object(body), "error_description");
    }

    // ---- small readers ----

    static JsonObject obj(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    static JsonArray arr(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    static List<JsonObject> objects(JsonArray a) {
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : a) {
            if (e != null && e.isJsonObject()) {
                out.add(e.getAsJsonObject());
            }
        }
        return out;
    }

    static String str(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    static long num(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        try {
            return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsLong() : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static boolean bool(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }
}

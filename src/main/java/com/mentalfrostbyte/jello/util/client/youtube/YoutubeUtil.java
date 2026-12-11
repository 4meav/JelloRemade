package com.mentalfrostbyte.jello.util.client.youtube;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.regex.Pattern;

/** Ported verbatim, plus {@link #isVideoId}. */
public class YoutubeUtil {
    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");

    /** Seconds as {@code m:ss}, or {@code h:mm:ss} past an hour. */
    public static String parseSongTime(int var0) {
        if (var0 < 0) {
            var0 = 0;
        }

        return var0 <= 3600
                ? var0 / 60 + ":" + (var0 % 60 >= 10 ? "" : "0") + var0 % 60
                : var0 / 3600 + ":" + (var0 / 60 % 60 >= 10 ? "" : "0") + var0 / 60 % 60 + ":" + (var0 % 60 >= 10 ? "" : "0") + var0 % 60;
    }

    /** The watch page of a video, or null for an invalid id. */
    public static URL getVideoStreamURL(String var0) {
        if (!isVideoId(var0)) {
            return null;
        }

        try {
            return URI.create("https://www.youtube.com/watch?v=" + var0).toURL();
        } catch (MalformedURLException var4) {
            return null;
        }
    }

    /** Whether {@code id} has the shape of a YouTube video id (11 characters of [A-Za-z0-9_-]). */
    public static boolean isVideoId(String id) {
        return id != null && VIDEO_ID.matcher(id).matches();
    }
}

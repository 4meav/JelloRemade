package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.youtube.ThumbnailUtil;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeContentType;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeJPGThumbnail;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeUtil;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * One list of the music player: a preset playlist or channel (a tab), or the songs of a search. Ported (upstream
 * {@code managers.util.Thumbnails}); {@link #refreshVideoList()} now asks yt-dlp and blocks, so it runs on the
 * player's loader threads. The last list yt-dlp gave is kept on disk ({@code sigma5/music/lists}), so the player
 * shows it at once ({@link #loadCachedList()}) while it is refreshed.
 */
public class MusicVideoManager {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    public String name;
    /** The playlist id or channel handle. */
    public String videoId;
    public YoutubeContentType contentType;
    /** Replaced, never modified, by {@link #refreshVideoList()}; readers may keep the list they got. */
    public volatile List<YoutubeVideoData> videoList = new ArrayList<>();
    public volatile boolean isUpdated = false;

    public MusicVideoManager(String name, String videoId, YoutubeContentType contentType) {
        this.name = name;
        this.videoId = videoId;
        this.contentType = contentType;
    }

    /** Asks yt-dlp for the list (blocking). Keeps the current list if that fails; saves a new one to disk. */
    public void refreshVideoList() {
        YoutubeJPGThumbnail[] thumbnails = new YoutubeJPGThumbnail[0];
        if (this.contentType != YoutubeContentType.CHANNEL) {
            if (this.contentType == YoutubeContentType.PLAYLIST) {
                thumbnails = ThumbnailUtil.getFromPlaylist(this.videoId);
            }
        } else {
            thumbnails = ThumbnailUtil.getFromChannel(this.videoId);
        }

        if (thumbnails.length == 0 && !this.videoList.isEmpty()) {
            return; // Offline or yt-dlp failed: the cached list stays.
        }

        List<YoutubeVideoData> videos = new ArrayList<>();
        for (YoutubeJPGThumbnail thumbnail : thumbnails) {
            videos.add(new YoutubeVideoData(thumbnail.videoID, thumbnail.title, thumbnail.fullUrl));
        }

        this.videoList = videos;
        if (!videos.isEmpty()) {
            this.saveCachedList();
        }
    }

    /** The video ids of the list, in order. */
    public List<String> videoIds() {
        List<String> ids = new ArrayList<>();
        for (YoutubeVideoData video : this.videoList) {
            ids.add(video.videoId);
        }

        return ids;
    }

    private Path cacheFile() {
        if (!this.videoId.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,63}")) {
            throw new IllegalArgumentException("Not a list id: " + this.videoId);
        }

        return Client.getInstance().file.toPath().resolve("music").resolve("lists").resolve(this.videoId + ".json");
    }

    /** Shows the list saved by an earlier run, if there is one. Returns whether there was. */
    public boolean loadCachedList() {
        try {
            Path file = this.cacheFile();
            if (!Files.isRegularFile(file)) {
                return false;
            }

            List<YoutubeVideoData> videos = parseCachedList(Files.readString(file, StandardCharsets.UTF_8));
            if (videos.isEmpty()) {
                return false;
            }

            this.videoList = videos;
            return true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not read the cached list {}: {}", this.videoId, exception.toString());
            return false;
        }
    }

    private void saveCachedList() {
        try {
            Path file = this.cacheFile();
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, formatCachedList(this.videoList), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not save the list {}: {}", this.videoId, exception.toString());
        }
    }

    static String formatCachedList(List<YoutubeVideoData> videos) {
        JsonArray array = new JsonArray();
        for (YoutubeVideoData video : videos) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", video.videoId);
            entry.addProperty("title", video.title);
            array.add(entry);
        }

        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.add("videos", array);
        return root.toString();
    }

    static List<YoutubeVideoData> parseCachedList(String json) {
        List<YoutubeVideoData> videos = new ArrayList<>();
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!(root instanceof JsonObject object) || !(object.get("videos") instanceof JsonArray array)) {
                return videos;
            }

            for (JsonElement element : array) {
                if (element instanceof JsonObject entry && entry.get("id") != null && entry.get("title") != null) {
                    String id = entry.get("id").getAsString();
                    String title = entry.get("title").getAsString();
                    if (YoutubeUtil.isVideoId(id) && !title.isBlank()) {
                        YoutubeJPGThumbnail thumbnail = new YoutubeJPGThumbnail(id, title);
                        videos.add(new YoutubeVideoData(id, title, thumbnail.fullUrl));
                    }
                }
            }
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException exception) {
            videos.clear();
        }

        return videos;
    }

    @Override
    public boolean equals(Object thumbnail) {
        if (thumbnail != this) {
            if (thumbnail instanceof MusicVideoManager manager) {
                return manager.videoId.equals(this.videoId);
            } else {
                return false;
            }
        } else {
            return true;
        }
    }

    @Override
    public int hashCode() {
        return this.videoId.hashCode();
    }
}

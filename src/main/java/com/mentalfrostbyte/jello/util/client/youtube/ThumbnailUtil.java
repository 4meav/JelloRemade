package com.mentalfrostbyte.jello.util.client.youtube;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.List;

/**
 * Upstream's list lookups, with the same signatures and empty results on failure. Upstream scraped YouTube's playlist
 * pages and Google's video search with regular expressions; the port asks yt-dlp ({@link YtDlp}). Blocking: call off
 * the render thread.
 */
public class ThumbnailUtil {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");

    /** YouTube search ({@code ytsearch18:}). */
    public static YoutubeJPGThumbnail[] search(String searchTags) {
        return list("search \"" + searchTags + "\"", () -> YtDlp.search(searchTags));
    }

    /** A channel's newest videos ({@code channelId} is the {@code @handle} without the {@code @}). */
    public static YoutubeJPGThumbnail[] getFromChannel(String channelId) {
        return list("channel " + channelId, () -> YtDlp.channel(channelId));
    }

    public static YoutubeJPGThumbnail[] getFromPlaylist(String playlistId) {
        return list("playlist " + playlistId, () -> YtDlp.playlist(playlistId));
    }

    private interface Lookup {
        List<YoutubeJPGThumbnail> get() throws IOException, InterruptedException;
    }

    private static YoutubeJPGThumbnail[] list(String what, Lookup lookup) {
        try {
            List<YoutubeJPGThumbnail> videos = lookup.get();
            LOGGER.info("Listed {} videos for {}", videos.size(), what);
            return videos.toArray(new YoutubeJPGThumbnail[0]);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (YtDlp.YtDlpException exception) {
            LOGGER.warn("Could not list {}: {}", what, exception.reason());
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.warn("Could not list {}: {}", what, exception.toString());
        }

        return new YoutubeJPGThumbnail[0];
    }
}

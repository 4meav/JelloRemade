package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The playlist listings saved on disk between runs. */
class MusicVideoManagerTest {
    @Test
    void savedListRoundTrips() {
        List<YoutubeVideoData> videos = List.of(
                new YoutubeVideoData("K4DyBUG242c", "Cartoon - On & On \"NCS\"", "https://i.ytimg.com/vi/K4DyBUG242c/mqdefault.jpg"),
                new YoutubeVideoData("dddddddddd_", "Café 🎵", "https://i.ytimg.com/vi/dddddddddd_/mqdefault.jpg"));
        List<YoutubeVideoData> read = MusicVideoManager.parseCachedList(MusicVideoManager.formatCachedList(videos));
        assertEquals(2, read.size());
        for (int i = 0; i < videos.size(); i++) {
            assertEquals(videos.get(i).videoId, read.get(i).videoId);
            assertEquals(videos.get(i).title, read.get(i).title);
            assertEquals(videos.get(i).fullUrl, read.get(i).fullUrl);
        }
    }

    @Test
    void brokenSavedListIsEmpty() {
        assertTrue(MusicVideoManager.parseCachedList("{not json").isEmpty());
        assertTrue(MusicVideoManager.parseCachedList("[]").isEmpty());
        assertEquals(1, MusicVideoManager.parseCachedList(
                "{\"videos\":[{\"id\":\"bad\",\"title\":\"x\"},{\"id\":\"K4DyBUG242c\",\"title\":\"ok\"},{\"id\":\"K4DyBUG242c\"},7]}").size());
    }
}

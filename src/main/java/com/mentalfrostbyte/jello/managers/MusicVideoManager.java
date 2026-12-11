package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.util.client.youtube.ThumbnailUtil;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeContentType;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeJPGThumbnail;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;

import java.util.ArrayList;
import java.util.List;

/**
 * One list of the music player: a preset playlist or channel (a tab), or the songs of a search. Ported (upstream
 * {@code managers.util.Thumbnails}); {@link #refreshVideoList()} now asks yt-dlp and blocks, so it runs on the
 * player's loader threads.
 */
public class MusicVideoManager {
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

    public void refreshVideoList() {
        YoutubeJPGThumbnail[] thumbnails = new YoutubeJPGThumbnail[0];
        if (this.contentType != YoutubeContentType.CHANNEL) {
            if (this.contentType == YoutubeContentType.PLAYLIST) {
                thumbnails = ThumbnailUtil.getFromPlaylist(this.videoId);
            }
        } else {
            thumbnails = ThumbnailUtil.getFromChannel(this.videoId);
        }

        List<YoutubeVideoData> videos = new ArrayList<>();
        for (YoutubeJPGThumbnail thumbnail : thumbnails) {
            videos.add(new YoutubeVideoData(thumbnail.videoID, thumbnail.title, thumbnail.fullUrl));
        }

        this.videoList = videos;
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

package com.mentalfrostbyte.jello.util.client.youtube;

/**
 * A listed video. {@link #fullUrl} is YouTube's 320x180 {@code mqdefault.jpg}, the size the player's square crops
 * ({@code getSubimage(70, 0, 180, 180)}) are made for. Ported verbatim.
 */
public class YoutubeJPGThumbnail {
    public final String videoID;
    public final String title;
    public final String fullUrl;

    public YoutubeJPGThumbnail(String videoID, String title) {
        this.videoID = videoID;
        this.title = title;
        this.fullUrl = "https://i.ytimg.com/vi/" + this.videoID + "/mqdefault.jpg";
    }
}

package com.mentalfrostbyte.jello.util.client.youtube;

/** One song of a list: YouTube video id, title and thumbnail URL. Ported verbatim. */
public class YoutubeVideoData {
    public String videoId;
    public String title;
    public String fullUrl;

    public YoutubeVideoData(String videoId, String title, String fullUrl) {
        this.videoId = videoId;
        this.title = title;
        this.fullUrl = fullUrl;
    }
}

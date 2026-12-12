package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderChat;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.dev.MusicTestHarness;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.youtube.StreamUrlResolver;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeContentType;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import com.mentalfrostbyte.jello.util.client.youtube.YtDlp;
import com.mentalfrostbyte.jello.util.client.youtube.YtDlpInstaller;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.MathHelper;
import com.mentalfrostbyte.jello.util.system.network.ImageUtil;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;
import com.mentalfrostbyte.jello.util.system.sound.AudioRepeatMode;
import com.mentalfrostbyte.jello.util.system.sound.AudioStreamer;
import com.mentalfrostbyte.jello.util.system.sound.BasicAudioProcessor;
import com.mentalfrostbyte.jello.util.system.sound.FFT;
import com.mentalfrostbyte.jello.util.system.sound.M4aDemuxer;
import com.mentalfrostbyte.jello.util.system.sound.MusicStream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.sourceforge.jaad.aac.AACException;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;
import team.sdhq.eventBus.annotations.EventTarget;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The Jello music player: playlist playback, the "Now Playing" notification, the HUD spectrum and the settings in
 * {@code config.json} ({@code music.volume}, {@code music.spectrum}, {@code music.repeat}).
 * <p>
 * Ported from upstream. The YouTube side now runs yt-dlp ({@link YtDlp}; stream URLs are cached until they expire and
 * resolved again on HTTP 403), the m4a is downloaded in Range chunks ({@link MusicStream}), demuxed by
 * {@link M4aDemuxer} (YouTube serves fragmented MP4, which JAAD's MP4 API cannot read) and decoded by JAAD's AAC
 * decoder into a {@code SourceDataLine} on the "Sigma Music" thread. Upstream downloaded yt-dlp at every startup and
 * checked for Python and the VC++ runtime; yt-dlp is now downloaded only from the ClickGUI's dependency alert
 * ({@link #installYtDlp()}), and the checks are gone.
 * <p>
 * Renamed: {@code method24322} → {@link #getBufferedTime()} (seconds downloaded, which the progress bar shades and
 * limits seeking to), {@code resolveAudioStream(URL)} → {@link #resolveAudioStream(String)} (a video id).
 * Removed: {@code doesYTDLPExist}, {@code setupDownloadThread}, {@code download}, {@code prepareYtDlpExecutable},
 * {@code hasPython}, {@code hasVCRedist} ({@link #hasYtDlp()} and {@link #installYtDlp()} replace them).
 * <p>
 * Threads: the playback thread and its download thread are daemons; switching songs stops the old ones without
 * waiting on the render thread, and {@link #shutdown()} (client stop) joins them.
 */
public class MusicManager extends Manager implements MinecraftUtil {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    /** Songs longer than this (seconds) are skipped, as upstream did. */
    private static final long MAX_DURATION = 1300L;

    public BufferedImage scaledThumbnail;
    public volatile String songTitle = "";
    /** FFT magnitudes of the latest decoded frames, oldest first, at most 18. Written by the playback thread. */
    public final List<double[]> visualizerData = new CopyOnWriteArrayList<>();
    /** Smoothed spectrum levels, updated every HUD frame on the render thread (MusicParticles reads them). */
    public final List<Double> amplitudes = new ArrayList<>();
    private volatile boolean playing = false;
    private volatile MusicVideoManager videoManager;
    private volatile int volume = 50;
    private volatile long duration = -1L;
    private Texture notificationImage;
    private volatile BufferedImage thumbnailImage;
    private Texture songThumbnail;
    /** A thumbnail is loading or waiting for its textures (render thread). */
    private boolean processing = false;
    /** Set by the thumbnail thread when {@link #thumbnailImage} and {@link #scaledThumbnail} are ready. */
    private volatile boolean thumbnailReady = false;
    private volatile Session session;
    private volatile int currentVideoIndex2;
    private volatile long totalDuration = 0L;
    private volatile int currentVideoIndex;
    private volatile YoutubeVideoData currentVideo;
    private volatile boolean spectrum = true;
    private volatile AudioRepeatMode repeat = AudioRepeatMode.REPEAT;
    /** Upstream {@code field32168}/{@code field32169}: a seek the playback thread applies. */
    private volatile double seekTarget;
    private volatile boolean seekRequested = false;
    /** Upstream {@code field32170}. */
    private volatile double bufferedTime = 0.0;
    /** Stream URLs: cached (also on disk once {@link #init()} ran), prefetched, looked up once per song. */
    private volatile StreamUrlResolver streamUrls = new StreamUrlResolver(YtDlp::audioStreamUrls, null, System::currentTimeMillis);
    private final AtomicBoolean installing = new AtomicBoolean();
    private final AtomicLong lastYtDlpUpdateCheck = new AtomicLong(Long.MIN_VALUE / 2);
    private final AtomicLong decodedFrames = new AtomicLong();
    /** From a click (play, next, previous) until the song's first audio is written. */
    private volatile boolean loading;
    /** {@link System#nanoTime()} of the last click that started a song, for the click-to-audio log line. */
    private volatile long requestedAt;

    @Override
    public void init() {
        super.init();
        try {
            if (!CaptureRunner.ENABLED) { // Screenshot captures stay off the network and the disk caches.
                this.streamUrls = new StreamUrlResolver(YtDlp::audioStreamUrls,
                        Client.getInstance().file.toPath().resolve("music").resolve("urls.json"), System::currentTimeMillis);
                this.streamUrls.load();
            }

            this.loadSettings();
            ClientLifecycleEvents.CLIENT_STOPPING.register(client -> this.shutdown());
            MusicTestHarness.register(this);
        } catch (RuntimeException exception) {
            LOGGER.error("Music player setup failed", exception);
        }
    }

    // ---- settings ----

    /** Reads {@code music} from {@code Client.config}. */
    public void loadSettings() {
        this.loadSettings(Client.getInstance().config);
    }

    /** Reads {@code config.music} ({@code volume} clamped to 0-100, {@code spectrum}, {@code repeat}). */
    public void loadSettings(JsonObject config) {
        JsonObject music = config == null ? null : GsonUtil.getJSONObjectOrNull(config, "music");
        if (music == null) {
            return;
        }

        this.volume = Math.max(0, Math.min(100, GsonUtil.getIntOrDefault(music, "volume", this.volume)));
        this.spectrum = GsonUtil.getBooleanOrDefault(music, "spectrum", this.spectrum);
        this.repeat = AudioRepeatMode.parseRepeat(GsonUtil.getIntOrDefault(music, "repeat", this.repeat.type));
    }

    /** Writes the settings into {@code Client.config}, which is saved with the rest of {@code config.json}. */
    public void saveMusicSettings() {
        this.saveMusicSettings(Client.getInstance().config);
    }

    public void saveMusicSettings(JsonObject config) {
        JsonObject music = new JsonObject();
        music.addProperty("volume", this.volume);
        music.addProperty("spectrum", this.spectrum);
        music.addProperty("repeat", this.repeat.type);
        config.add("music", music);
    }

    // ---- HUD ----

    private double[] latestVisualizerFrame() {
        try {
            return this.visualizerData.isEmpty() ? null : this.visualizerData.get(0);
        } catch (IndexOutOfBoundsException exception) {
            return null; // Cleared by the playback thread in between.
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DOffset event) {
        if (Client.getInstance().clientMode == ClientMode.JELLO) {
            double[] var4 = this.playing ? this.latestVisualizerFrame() : null;
            if (var4 != null) {
                if (this.amplitudes.isEmpty()) {
                    for (double v : var4) {
                        if (this.amplitudes.size() < 1024) {
                            this.amplitudes.add(v);
                        }
                    }
                }

                float fps = 60.0F / (float) Math.max(1, Minecraft.getInstance().getFps());

                for (int i = 0; i < Math.min(var4.length, this.amplitudes.size()); i++) {
                    double var7 = this.amplitudes.get(i) - var4[i];
                    boolean var9 = !(this.amplitudes.get(i) < Double.MAX_VALUE);
                    this.amplitudes.set(i, Math.min(2.256E7, Math.max(0.0, this.amplitudes.get(i) - var7 * (double) Math.min(0.335F * fps, 1.0F))));
                    if (var9) {
                        this.amplitudes.set(i, 0.0);
                    }
                }
            }
        }
    }

    @EventTarget
    public void onRenderChat(EventRenderChat eventRenderChat) {
        if (this.isPlayingSong()) {
            eventRenderChat.addOffset(-45);
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (this.playing && !this.visualizerData.isEmpty() && this.spectrum) {
            this.renderSpectrum();
        }
    }

    private void renderSpectrum() {
        if (!this.visualizerData.isEmpty()) {
            if (this.notificationImage != null) {
                if (this.amplitudes.size() >= 114) {
                    int windowWidth = mc.getWindow().getWidth();
                    int windowHeight = mc.getWindow().getHeight();
                    float maxWidth = 114.0F;
                    float width = (float) Math.ceil((float) windowWidth / maxWidth);

                    for (int i = 0; (float) i < maxWidth; i++) {
                        float alphaValue = 1.0F - (float) (i + 1) / maxWidth;
                        float heightRatio = (float) windowHeight / 1080.0F;
                        float height = ((float) (Math.sqrt(this.amplitudes.get(i)) / 12.0) - 5.0F) * heightRatio;
                        RenderUtil.drawRoundedRect2(
                                (float) i * width,
                                (float) windowHeight - height,
                                width,
                                height,
                                RenderUtil2.applyAlpha(ClientColors.MID_GREY.getColor(), 0.2F * alphaValue)
                        );
                    }

                    RenderUtil.initStencilBuffer();

                    for (int i = 0; (float) i < maxWidth; i++) {
                        float heightRatio = (float) windowHeight / 1080.0F;
                        float height = ((float) (Math.sqrt(this.amplitudes.get(i)) / 12.0) - 5.0F) * heightRatio;
                        RenderUtil.drawRoundedRect2((float) i * width, (float) windowHeight - height, width, height, ClientColors.LIGHT_GREYISH_BLUE.getColor());
                    }

                    RenderUtil.configureStencilTest();
                    if (this.notificationImage != null && this.songThumbnail != null) {
                        RenderUtil.drawImage(0.0F, 0.0F, (float) windowWidth, (float) windowHeight, this.songThumbnail, 0.4F);
                    }

                    RenderUtil.restorePreviousStencilBuffer();
                    double var9 = 0.0;
                    float var16 = 4750;

                    for (int i = 0; i < 3; i++) {
                        var9 = Math.max(var9, Math.sqrt(this.amplitudes.get(i)) - 1000.0);
                    }

                    float scale = 1.0F + (float) Math.round((float) (var9 / (double) (var16 - 1000)) * 0.14F * 75.0F) / 75.0F;
                    GL11.glPushMatrix();
                    GL11.glTranslated(60.0, windowHeight - 55, 0.0);
                    GL11.glScalef(scale, scale, 0.0F);
                    GL11.glTranslated(-60.0, -(windowHeight - 55), 0.0);
                    RenderUtil.drawImage(10.0F, (float) (windowHeight - 110), 100.0F, 100.0F, this.notificationImage);
                    RenderUtil.drawRoundedRect(10.0F, (float) (windowHeight - 110), 100.0F, 100.0F, 14.0F, 0.3F);
                    GL11.glPopMatrix();
                    String[] titleSplit = this.songTitle.split(" - ");
                    if (titleSplit.length <= 1) {
                        RenderUtil.drawString(
                                ResourceRegistry.JelloLightFont18_1,
                                130.0F,
                                (float) (windowHeight - 70),
                                titleSplit[0],
                                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F)
                        );
                        RenderUtil.drawString(
                                ResourceRegistry.JelloLightFont18,
                                130.0F,
                                (float) (windowHeight - 70),
                                titleSplit[0],
                                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)
                        );
                    } else {
                        RenderUtil.drawString(
                                ResourceRegistry.JelloMediumFont20_1,
                                130.0F,
                                (float) (windowHeight - 81),
                                titleSplit[0],
                                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F)
                        );
                        RenderUtil.drawString(
                                ResourceRegistry.JelloLightFont18_1,
                                130.0F,
                                (float) (windowHeight - 56),
                                titleSplit[1],
                                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F)
                        );
                        RenderUtil.drawString(
                                ResourceRegistry.JelloLightFont18,
                                130.0F,
                                (float) (windowHeight - 56),
                                titleSplit[1],
                                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F)
                        );
                        RenderUtil.drawString(
                                ResourceRegistry.JelloMediumFont20,
                                130.0F,
                                (float) (windowHeight - 81),
                                titleSplit[0],
                                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.6F)
                        );
                    }
                }
            }
        }
    }

    // ---- thumbnail and "Now Playing" (render thread) ----

    @EventTarget
    public void onTick(EventUpdate event) {
        this.tick();
    }

    /** The per-tick work of {@link #onTick}; the dev harness also calls it outside a world. */
    public void tick() {
        if (!this.playing) {
            this.visualizerData.clear();
            this.amplitudes.clear();
        }

        try {
            if (this.processing && this.thumbnailReady && !mc.isPaused()) {
                BufferedImage thumbnail = this.thumbnailImage;
                BufferedImage scaled = this.scaledThumbnail;
                if (this.songThumbnail != null) {
                    this.songThumbnail.release();
                    this.songThumbnail = null;
                }

                if (this.notificationImage != null) {
                    this.notificationImage.release();
                    this.notificationImage = null;
                }

                this.songThumbnail = BufferedImageUtil.getTexture("picture", thumbnail);
                this.notificationImage = BufferedImageUtil.getTexture("picture", scaled);
                Client.getInstance().notificationManager.send(new Notification("Now Playing", this.songTitle, 7000, this.notificationImage));
                this.thumbnailReady = false;
                this.processing = false;
            }
        } catch (IOException exception) {
            LOGGER.warn("Could not upload the song thumbnail", exception);
            this.thumbnailReady = false;
            this.processing = false;
        }

        if (!this.processing) {
            this.startProcessingVideoThumbnail();
        }
    }

    private void startProcessingVideoThumbnail() {
        YoutubeVideoData video = this.currentVideo;
        if (video != null) {
            this.visualizerData.clear();
            this.processing = true;
            this.currentVideo = null;
            Thread thread = new Thread(() -> this.processVideoThumbnail(video), "Sigma Music thumbnail");
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** Loads a song's thumbnail: a blurred strip for the backgrounds and a square crop for the artwork (off-thread). */
    public void processVideoThumbnail(YoutubeVideoData videoData) {
        try {
            BufferedImage buffImage = readImage(videoData.fullUrl);
            BufferedImage blurred = ImageUtil.applyBlur(buffImage, 15);
            this.thumbnailImage = blurred.getSubimage(0, (int) ((float) blurred.getHeight() * 0.75F), blurred.getWidth(),
                    Math.max(1, (int) ((float) blurred.getHeight() * 0.2F)));
            this.songTitle = videoData.title;
            if (buffImage.getHeight() != buffImage.getWidth()) {
                if (this.songTitle.contains("[NCS Release]") && buffImage.getWidth() >= 171 && buffImage.getHeight() >= 173) {
                    this.scaledThumbnail = buffImage.getSubimage(1, 3, 170, 170);
                } else if (buffImage.getWidth() >= 250 && buffImage.getHeight() >= 180) {
                    this.scaledThumbnail = buffImage.getSubimage(70, 0, 180, 180);
                } else {
                    int side = Math.min(buffImage.getWidth(), buffImage.getHeight());
                    this.scaledThumbnail = buffImage.getSubimage((buffImage.getWidth() - side) / 2, (buffImage.getHeight() - side) / 2, side, side);
                }
            } else {
                this.scaledThumbnail = buffImage;
            }

            this.thumbnailReady = true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not load the thumbnail of {}: {}", videoData.videoId, exception.toString());
            this.songTitle = videoData.title;
            Minecraft.getInstance().execute(() -> this.processing = false);
        }
    }

    /** Thumbnails and artwork: HTTP with timeouts (ImageIO.read(URL) has none). */
    static BufferedImage readImage(String url) throws IOException {
        URLConnection connection = URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        try (InputStream in = connection.getInputStream()) {
            BufferedImage image = ImageIO.read(in);
            if (image == null) {
                throw new IOException("Not an image: " + url);
            }

            return image;
        }
    }

    // ---- controls ----

    public void setRepeat(AudioRepeatMode repeatMode) {
        this.repeat = repeatMode;
        this.saveMusicSettings();
    }

    public AudioRepeatMode getRepeat() {
        return this.repeat;
    }

    /**
     * Pauses (flushing the output, as upstream did) or resumes. Resuming after the list has ended (no repeat) starts
     * the last song again; upstream showed the pause button with nothing playing.
     */
    public void setPlaying(boolean playing) {
        Session current = this.session;
        if (!playing && current != null) {
            current.flushLine();
        }

        this.playing = playing;
        if (playing && this.videoManager != null && (current == null || current.finished)) {
            this.currentVideoIndex = this.currentVideoIndex2;
            this.startLoading();
            this.initializeAudioPlayback();
        }
    }

    /** 0-100. Applied to the line's master gain on the next frame. */
    public void setVolume(int var1) {
        this.volume = Math.max(0, Math.min(100, var1));
        this.saveMusicSettings();
    }

    public void setSpectrum(boolean var1) {
        this.spectrum = var1;
        this.saveMusicSettings();
    }

    public boolean isSpectrum() {
        return this.spectrum;
    }

    public int getVolume() {
        return this.volume;
    }

    public void playPreviousSong() {
        if (this.videoManager != null) {
            this.currentVideoIndex = this.currentVideoIndex2 - 1;
            this.totalDuration = 0L;
            this.bufferedTime = 0.0;
            this.startLoading();
            this.initializeAudioPlayback();
        }
    }

    public void playNextSong() {
        if (this.videoManager != null) {
            this.currentVideoIndex = this.currentVideoIndex2 + 1;
            this.totalDuration = 0L;
            this.bufferedTime = 0.0;
            this.startLoading();
            this.initializeAudioPlayback();
        }
    }

    private void startLoading() {
        this.requestedAt = System.nanoTime();
        this.duration = -1L; // The last song's length is not shown while the next one loads.
        this.loading = true;
    }

    /**
     * Whether a song was started (play, next, previous, the end of the last one) and its audio has not begun yet:
     * the player shows a loading ring instead of the play button.
     */
    public boolean isLoading() {
        return this.loading && this.playing;
    }

    /** Plays {@code videoData} of {@code vidManager}'s list, then the rest of it ({@code null}: just this song). */
    public void playSong(MusicVideoManager vidManager, YoutubeVideoData videoData) {
        if (vidManager == null) {
            vidManager = new MusicVideoManager("temp", "temp", YoutubeContentType.PLAYLIST);
            vidManager.videoList.add(videoData);
        }

        this.videoManager = vidManager;
        this.playing = true;
        this.totalDuration = 0L;
        this.bufferedTime = 0.0;
        List<YoutubeVideoData> videos = vidManager.videoList;

        for (int i = 0; i < videos.size(); i++) {
            if (videos.get(i) == videoData) {
                this.currentVideoIndex = i;
            }
        }

        this.songTitle = videoData.title; // At once; the artwork follows from the thumbnail thread.
        this.startLoading();
        this.initializeAudioPlayback();
    }

    /** Lane UX (Now Playing's Up Next): a copy of the playing list, empty before the first song. */
    public List<YoutubeVideoData> getQueue() {
        MusicVideoManager manager = this.videoManager;
        return manager == null ? List.of() : new ArrayList<>(manager.videoList);
    }

    /** Lane UX: index of the playing song in {@link #getQueue()}, or -1. */
    public int getQueueIndex() {
        return this.videoManager == null ? -1 : this.currentVideoIndex2;
    }

    /** Lane UX: plays song {@code index} of {@link #getQueue()}. */
    public void playQueueIndex(int index) {
        MusicVideoManager manager = this.videoManager;
        if (manager != null && index >= 0 && index < manager.videoList.size()) {
            this.currentVideoIndex = index;
            this.playing = true;
            this.totalDuration = 0L;
            this.bufferedTime = 0.0;
            this.initializeAudioPlayback();
        }
    }

    public boolean isPlayingSong() {
        return this.playing;
    }

    /** Seconds played of the current song (upstream {@code totalDuration}). */
    public long getDuration() {
        return this.totalDuration;
    }

    /** Seconds of the current song downloaded so far (upstream {@code method24322}). */
    public double getBufferedTime() {
        return this.bufferedTime;
    }

    /** Length of the current song in seconds, -1 before the first song. */
    public int getDurationInt() {
        return (int) this.duration;
    }

    /** Seeks the current song to {@code duration} seconds (upstream {@code setDuration}). */
    public void setDuration(double duration) {
        duration = Math.max(0.0, duration); // A click on the bar while a song loads (length -1).
        this.seekTarget = duration;
        this.totalDuration = (long) duration;
        this.seekRequested = true;
    }

    public String getSongTitle() {
        return this.songTitle;
    }

    public Texture getSongThumbnail() {
        return this.songThumbnail;
    }

    public Texture getNotificationImage() {
        return this.notificationImage;
    }

    /** AAC frames decoded and written to the output since start (dev harness and logs). */
    public long getDecodedFrames() {
        return this.decodedFrames.get();
    }

    /** Microseconds the current output line has played, or -1 without one (dev harness and logs). */
    public long getLinePosition() {
        Session current = this.session;
        SourceDataLine line = current == null ? null : current.line;
        return line == null ? -1L : line.getMicrosecondPosition();
    }

    /** The master gain (dB) set on the current output line, or NaN without one (dev harness). */
    public float getLineGain() {
        Session current = this.session;
        SourceDataLine line = current == null ? null : current.line;
        if (line != null && line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            return ((FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN)).getValue();
        }

        return Float.NaN;
    }

    // ---- yt-dlp ----

    /** Whether yt-dlp was found (PATH or {@code sigma5/music}). */
    public boolean hasYtDlp() {
        return YtDlp.isAvailable();
    }

    public boolean isInstallingYtDlp() {
        return this.installing.get();
    }

    /** Downloads yt-dlp from its official GitHub release (dependency alert's "Download" button). */
    public void installYtDlp() {
        if (!this.installing.compareAndSet(false, true)) {
            return;
        }

        Thread thread = new Thread(() -> {
            Client.getInstance().notificationManager.send(new Notification("Jello Music", "Downloading yt-dlp..."));
            try {
                YtDlpInstaller.install();
                Client.getInstance().notificationManager.send(new Notification("Jello Music", "yt-dlp is ready."));
            } catch (IOException | RuntimeException exception) {
                LOGGER.error("Could not install yt-dlp", exception);
                Client.getInstance().notificationManager.send(new Notification("Jello Music", "yt-dlp download failed."));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                this.installing.set(false);
            }
        }, "Sigma yt-dlp download");
        thread.setDaemon(true);
        thread.start();
    }

    /** Errors about this one video (private, removed, age-gated...), which a newer yt-dlp would not fix. */
    private boolean isVideoSpecific(String reason) {
        String r = reason.toLowerCase(java.util.Locale.ROOT);
        return r.contains("private video") || r.contains("video unavailable") || r.contains("has been removed")
                || r.contains("confirm your age") || r.contains("members-only") || r.contains("premieres in")
                || r.contains("live event will begin");
    }

    /**
     * When a lookup fails in a way an outdated yt-dlp would explain, checks GitHub for a newer release (at most every 6
     * hours) and installs it into {@code sigma5/music}, which then takes precedence over a yt-dlp on PATH. Blocking
     * (playback thread). True when a newer yt-dlp was installed.
     */
    private boolean selfUpdateYtDlp() throws InterruptedException {
        long now = System.currentTimeMillis();
        long last = this.lastYtDlpUpdateCheck.get();
        if (now - last < 6L * 60 * 60 * 1000 || !this.lastYtDlpUpdateCheck.compareAndSet(last, now)
                || !this.installing.compareAndSet(false, true)) {
            return false;
        }

        try {
            String latest = YtDlpInstaller.latestTag();
            String installed = YtDlp.version();
            if (latest.equals(installed)) {
                LOGGER.info("yt-dlp {} is already the latest", installed);
                return false;
            }

            LOGGER.info("Updating yt-dlp {} -> {}", installed, latest);
            Client.getInstance().notificationManager.send(new Notification("Jello Music", "Updating yt-dlp..."));
            YtDlpInstaller.install();
            Client.getInstance().notificationManager.send(new Notification("Jello Music", "yt-dlp updated."));
            return true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not update yt-dlp", exception);
            return false;
        } finally {
            this.installing.set(false);
        }
    }

    /**
     * A direct m4a URL for the video: cached until shortly before it expires (also across restarts), the result of a
     * prefetch already running for it, else looked up with yt-dlp (blocking, playback thread). Null, with a
     * notification, when yt-dlp fails.
     */
    public URL resolveAudioStream(String videoId) throws InterruptedException {
        URL cached = this.streamUrls.cached(videoId);
        if (cached != null) {
            return cached;
        }

        if (!YtDlp.isAvailable()) {
            Client.getInstance().notificationManager.send(new Notification("Failed to Play Song", "yt-dlp is not installed."));
            return null;
        }

        try {
            return this.streamUrls.resolve(videoId);
        } catch (YtDlp.YtDlpException exception) {
            String reason = exception.reason();
            LOGGER.warn("Could not resolve the stream of {}: {}", videoId, reason);
            if (reason.contains("blocked it in your country") || reason.contains("not available in your country")) {
                Client.getInstance().notificationManager.send(new Notification("Now Playing", "Not available in your region."));
            } else if (!this.isVideoSpecific(reason) && this.selfUpdateYtDlp()) {
                // YouTube changes break older yt-dlp builds: after updating, try this song once more.
                try {
                    return this.streamUrls.resolve(videoId);
                } catch (IOException | IllegalArgumentException retry) {
                    LOGGER.warn("Could not resolve the stream of {} after updating yt-dlp", videoId, retry);
                    Client.getInstance().notificationManager.send(new Notification("Failed to Play Song", "Check the logs for more details."));
                }
            } else {
                Client.getInstance().notificationManager.send(new Notification("Failed to Play Song", "Check the logs for more details."));
            }
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.warn("Could not resolve the stream of {}", videoId, exception);
            Client.getInstance().notificationManager.send(new Notification("Failed to Play Song", "Check the logs for more details."));
        }

        return null;
    }

    /**
     * Looks up the stream URLs of these songs in the background, in this order (nearest to what the player points at
     * first), replacing songs queued earlier and not started yet. Called with the songs the player shows, so that a
     * click on one starts it at once. Does nothing without yt-dlp and in screenshot captures.
     */
    public void prefetchStreams(List<String> videoIds) {
        if (!CaptureRunner.ENABLED && YtDlp.isAvailable()) {
            this.streamUrls.prefetch(videoIds);
        }
    }

    /** Whether the song's stream URL is known (cached and valid), so it starts without yt-dlp. */
    public boolean hasStreamUrl(String videoId) {
        return this.streamUrls.cached(videoId) != null;
    }

    /** The song that plays next is looked up ahead of anything else queued, while this one plays. */
    private void prefetchNext(String videoId) {
        if (!CaptureRunner.ENABLED && YtDlp.isAvailable()) {
            this.streamUrls.prefetchFirst(videoId);
        }
    }

    // ---- playback ----

    private void initializeAudioPlayback() {
        this.visualizerData.clear();
        if (this.videoManager != null) {
            Session previous = this.session;
            if (previous != null) {
                previous.stop();
            }

            Session next = new Session(this.videoManager, this.currentVideoIndex);
            this.session = next;
            next.thread.start();
        }
    }

    /** Stops playback and the prefetch, and waits briefly for the threads (client stop). */
    public void shutdown() {
        Session current = this.session;
        this.session = null;
        this.playing = false;
        if (current != null) {
            current.stop();
        }

        this.streamUrls.shutdown(0L); // Interrupts the prefetch (kills its yt-dlp); joined below.
        if (current != null) {
            try {
                current.thread.join(2000L);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }

            if (current.thread.isAlive()) {
                LOGGER.warn("Music playback thread did not stop in time");
            }
        }

        this.streamUrls.shutdown(3000L);
    }

    private void adjustAudioVolume(SourceDataLine var1, int var2) {
        try {
            FloatControl var5 = (FloatControl) var1.getControl(FloatControl.Type.MASTER_GAIN);
            BooleanControl var6 = (BooleanControl) var1.getControl(BooleanControl.Type.MUTE);
            if (var2 == 0) {
                var6.setValue(true);
            } else {
                var6.setValue(false);
                var5.setValue(Math.max(var5.getMinimum(), (float) (Math.log((double) var2 / 100.0) / Math.log(10.0) * 20.0)));
            }
        } catch (Exception ignored) {
        }
    }

    private void addVisualizerFrame(byte[] pcm, AudioFormat format) {
        float[] samples = MathHelper.convertToPCMFloatArray(pcm, format);
        int size = Integer.highestOneBit(samples.length);
        if (size < 2) {
            return;
        }

        if (size != samples.length) {
            samples = Arrays.copyOf(samples, size);
        }

        float[][] spectrum = FFT.transform(samples);
        this.visualizerData.add(MathHelper.calculateAmplitudes(spectrum[0], spectrum[1]));
        while (this.visualizerData.size() > 18) {
            this.visualizerData.remove(0);
        }
    }

    private void notify(String title, String message) {
        Client.getInstance().notificationManager.send(new Notification(title, message));
    }

    /** One run of the playback loop (upstream's audio thread): a list, from a start index, until stopped. */
    private final class Session implements Runnable {
        final Thread thread;
        private final List<YoutubeVideoData> videos;
        private final int startIndex;
        private volatile boolean stopped;
        volatile boolean finished;
        private volatile MusicStream stream;
        volatile SourceDataLine line;
        private int appliedVolume = -1;
        /** Whether the current song wrote any audio (else it failed or was skipped). */
        private boolean wroteAudio;

        Session(MusicVideoManager manager, int startIndex) {
            this.videos = List.copyOf(manager.videoList);
            this.startIndex = startIndex;
            this.thread = new Thread(this, "Sigma Music");
            this.thread.setDaemon(true);
        }

        private boolean isCurrent() {
            return !this.stopped && MusicManager.this.session == this;
        }

        /** From any thread: makes the loop end soon, unblocking downloads, yt-dlp and line writes. */
        void stop() {
            this.stopped = true;
            this.thread.interrupt();
            MusicStream current = this.stream;
            if (current != null) {
                try {
                    current.close();
                } catch (IOException ignored) {
                }
            }

            this.flushLine();
        }

        void flushLine() {
            SourceDataLine current = this.line;
            if (current != null) {
                current.flush();
            }
        }

        @Override
        public void run() {
            try {
                this.loop();
            } catch (InterruptedException | InterruptedIOException exception) {
                // Stopped.
            } catch (RuntimeException | Error exception) {
                LOGGER.error("Music playback failed", exception);
            } finally {
                this.finished = true;
                if (this.isCurrent()) {
                    // The list ended (no repeat): show the play button again.
                    MusicManager.this.playing = false;
                }
            }
        }

        private void loop() throws InterruptedException, InterruptedIOException {
            int size = this.videos.size();
            int index = this.startIndex;
            boolean first = true;
            int failedInARow = 0;
            if (index < 0 || index >= size) {
                index = 0;
            }

            for (; index < size; index++) {
                if (!this.isCurrent()) {
                    return;
                }

                YoutubeVideoData video = this.videos.get(index);
                MusicManager.this.currentVideoIndex2 = index;
                MusicManager.this.currentVideo = video;
                MusicManager.this.songTitle = video.title;
                MusicManager.this.visualizerData.clear();
                if (!first) {
                    MusicManager.this.startLoading(); // The previous song ended: this one loads.
                }

                first = false;

                while (!MusicManager.this.playing) {
                    Thread.sleep(300L);
                    MusicManager.this.visualizerData.clear();
                    if (!this.isCurrent()) {
                        return;
                    }
                }

                this.wroteAudio = false;
                URL url = MusicManager.this.resolveAudioStream(video.videoId);
                if (url != null && this.isCurrent()) {
                    try {
                        this.playTrack(video, url, size, size > 1 ? this.videos.get((index + 1) % size) : null);
                    } catch (InterruptedIOException exception) {
                        throw exception;
                    } catch (IOException | LineUnavailableException | RuntimeException exception) {
                        if (!this.isCurrent()) {
                            return;
                        }

                        LOGGER.warn("Could not play {} ({})", video.title, video.videoId, exception);
                        MusicManager.this.notify("Failed to Play Song", "Check the logs for more details.");
                        Thread.sleep(1000L);
                    }
                } else {
                    Thread.sleep(1000L);
                }

                if (!this.isCurrent()) {
                    return;
                }

                // PORT: every song of the list failed (or was too long) in a row: stop instead of retrying forever.
                failedInARow = this.wroteAudio ? 0 : failedInARow + 1;
                if (failedInARow >= size) {
                    return;
                }

                AudioRepeatMode repeat = MusicManager.this.repeat;
                if (repeat == AudioRepeatMode.LOOP_CURRENT) {
                    index--;
                } else if (repeat == AudioRepeatMode.REPEAT && index == size - 1) {
                    index = -1;
                } else if (repeat == AudioRepeatMode.NO_REPEAT) {
                    return;
                }

                if (index >= size) {
                    index = 0;
                }
            }
        }

        private void playTrack(YoutubeVideoData video, URL url, int listSize, YoutubeVideoData upcoming) throws IOException, LineUnavailableException, InterruptedException {
            String videoId = video.videoId;
            MusicStream musicStream = new MusicStream(new AudioStreamer.UrlSource() {
                private URL current = url;

                @Override
                public URL get() {
                    return this.current;
                }

                @Override
                public URL refresh() throws IOException {
                    MusicManager.this.streamUrls.invalidate(videoId);
                    try {
                        URL fresh = MusicManager.this.resolveAudioStream(videoId);
                        if (fresh == null) {
                            throw new IOException("Could not resolve the stream URL again");
                        }

                        this.current = fresh;
                        return fresh;
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedIOException("Interrupted");
                    }
                }
            }, new BasicAudioProcessor());
            this.stream = musicStream;
            SourceDataLine output = null;
            try {
                if (this.stopped) {
                    return;
                }

                M4aDemuxer demuxer = new M4aDemuxer(musicStream);
                long trackDuration = Math.round(demuxer.getDuration());
                if (!this.isCurrent()) {
                    return;
                }

                MusicManager.this.duration = trackDuration;
                if (trackDuration > MAX_DURATION) {
                    LOGGER.info("Skipping \"{}\" ({}): {} s is too long", video.title, videoId, trackDuration);
                    MusicManager.this.notify("Now Playing", "Music is too long.");
                    return;
                }

                LOGGER.info("Playing \"{}\" ({}): {} s, {} Hz, {} channel(s), {} MP4", video.title, videoId, trackDuration,
                        demuxer.getSampleRate(), demuxer.getChannelCount(), demuxer.isFragmented() ? "fragmented" : "progressive");
                if (upcoming != null) {
                    MusicManager.this.prefetchNext(upcoming.videoId);
                }

                Decoder decoder = new Decoder(demuxer.getDecoderSpecificInfo());
                SampleBuffer sampleBuffer = new SampleBuffer();
                AudioFormat format = null;
                int errors = 0;

                while (demuxer.hasMoreFrames()) {
                    while (!MusicManager.this.playing) {
                        Thread.sleep(300L);
                        MusicManager.this.visualizerData.clear();
                        if (!this.isCurrent()) {
                            return;
                        }
                    }

                    if (!this.isCurrent()) {
                        return;
                    }

                    M4aDemuxer.Frame frame = demuxer.readNextFrame();
                    try {
                        decoder.decodeFrame(frame.data(), sampleBuffer);
                        errors = 0;
                    } catch (AACException exception) {
                        if (++errors > 50) {
                            throw exception;
                        }

                        continue;
                    }

                    byte[] pcm = sampleBuffer.getData();
                    if (pcm.length == 0) {
                        continue;
                    }

                    if (format == null || format.getSampleRate() != sampleBuffer.getSampleRate() || format.getChannels() != sampleBuffer.getChannels()
                            || format.getSampleSizeInBits() != sampleBuffer.getBitsPerSample() || format.isBigEndian() != sampleBuffer.isBigEndian()) {
                        if (output != null) {
                            output.drain();
                            output.close();
                        }

                        format = new AudioFormat(sampleBuffer.getSampleRate(), sampleBuffer.getBitsPerSample(), sampleBuffer.getChannels(), true, sampleBuffer.isBigEndian());
                        output = AudioSystem.getSourceDataLine(format);
                        output.open(format);
                        output.start();
                        this.appliedVolume = -1;
                        this.line = output;
                        if (this.stopped) {
                            return;
                        }
                    }

                    int volume = MusicManager.this.volume;
                    if (volume != this.appliedVolume) {
                        MusicManager.this.adjustAudioVolume(output, volume);
                        this.appliedVolume = volume;
                    }

                    output.write(pcm, 0, pcm.length);
                    MusicManager.this.decodedFrames.incrementAndGet();
                    this.wroteAudio = true;
                    if (MusicManager.this.loading && this.isCurrent()) {
                        MusicManager.this.loading = false;
                        LOGGER.info("Click to first audio of \"{}\": {} ms", video.title, (System.nanoTime() - MusicManager.this.requestedAt) / 1_000_000L);
                    }
                    if (!this.isCurrent()) {
                        return;
                    }

                    MusicManager.this.addVisualizerFrame(pcm, format);
                    MusicManager.this.totalDuration = Math.round(demuxer.getNextTimeStamp());
                    MusicManager.this.bufferedTime = demuxer.getBufferedTime();
                    if (MusicManager.this.seekRequested) {
                        double target = MusicManager.this.seekTarget;
                        MusicManager.this.seekRequested = false;
                        demuxer.seek(target);
                        MusicManager.this.totalDuration = (long) target;
                        output.flush();
                    }

                    if (!demuxer.hasMoreFrames()
                            && (MusicManager.this.repeat == AudioRepeatMode.LOOP_CURRENT
                            || MusicManager.this.repeat == AudioRepeatMode.REPEAT && listSize == 1)) {
                        demuxer.seek(0.0);
                        MusicManager.this.totalDuration = 0L;
                    }
                }

                if (output != null && this.isCurrent()) {
                    output.drain();
                }
            } finally {
                if (output != null) {
                    output.close();
                }

                this.line = null;
                this.stream = null;
                musicStream.close();
            }
        }
    }
}

package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.MusicPlayer;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.managers.MusicVideoManager;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import com.mentalfrostbyte.jello.util.client.youtube.YtDlp;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * TODO(release-remove): dev-only test of the music player, run when {@code SIGMA_MU_TEST} is set in a development
 * environment ({@code runClient}). From the title screen it opens the Jello Click GUI, waits for the playlists, opens
 * one, plays a song at low volume and checks pause, volume, seeking and next, logging decoded frames and the output
 * line's position; then shows the yt-dlp dependency alert (without pressing "Download") and quits. Screenshots go to
 * {@code SIGMA_MU_TEST_OUT} (default {@code D:/Projects/SigmaRemade-progress/mu}) as {@code <HHMM>-<what>.png}.
 * Results are logged with the prefix {@code [MU-TEST]}.
 */
public final class MusicTestHarness {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music Test");
    private static final int TEST_VOLUME = 8;
    private static MusicTestHarness instance;

    private final MusicManager music;
    private final Path outDir;
    private final int originalVolume;
    private Step step = Step.WAIT_TITLE;
    private int ticks;
    private long mark;
    private long markFrames;
    private long markLine;
    private int failures;
    private String firstTitle;
    private MusicVideoManager playlist;

    private enum Step {
        WAIT_TITLE, WAIT_LISTS, OPEN_TAB, PLAY, PLAYING, PAUSED, RESUMED, VOLUME, SEEK, NEXT, ALERT, QUIT, DONE
    }

    private MusicTestHarness(MusicManager music, Path outDir) {
        this.music = music;
        this.outDir = outDir;
        this.originalVolume = music.getVolume();
    }

    /** Called from {@link MusicManager#init()}; does nothing unless {@code SIGMA_MU_TEST} is set in a dev run. */
    public static void register(MusicManager music) {
        if (System.getenv("SIGMA_MU_TEST") == null || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        String out = System.getenv("SIGMA_MU_TEST_OUT");
        instance = new MusicTestHarness(music, Path.of(out != null ? out : "D:/Projects/SigmaRemade-progress/mu"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> instance.tick(mc));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> instance.afterStop());
        LOGGER.info("[MU-TEST] Music test harness enabled; yt-dlp at {}", YtDlp.locate());
    }

    private void tick(Minecraft mc) {
        this.ticks++;
        if (mc.player == null) {
            // EventUpdate only fires in a world: the thumbnail and "Now Playing" work runs here instead.
            this.music.tick();
        }

        try {
            this.step(mc);
        } catch (RuntimeException exception) {
            LOGGER.error("[MU-TEST] Harness step {} failed", this.step, exception);
            this.failures++;
            this.go(Step.QUIT);
        }
    }

    private void go(Step next) {
        LOGGER.info("[MU-TEST] -> {}", next);
        this.step = next;
        this.ticks = 0;
    }

    private void check(boolean condition, String what) {
        if (condition) {
            LOGGER.info("[MU-TEST] PASS {}", what);
        } else {
            LOGGER.error("[MU-TEST] FAIL {}", what);
            this.failures++;
        }
    }

    private void progress(String what) {
        LOGGER.info("[MU-TEST] {}: decoded frames {}, line position {} ms, played {} s of {} s, downloaded {} s, gain {} dB, title \"{}\"",
                what, this.music.getDecodedFrames(), this.music.getLinePosition() / 1000L, this.music.getDuration(), this.music.getDurationInt(),
                String.format("%.1f", this.music.getBufferedTime()), this.music.getLineGain(), this.music.getSongTitle());
    }

    private static ClickGuiScreen clickGui() {
        return Client.getInstance().guiManager.getScreen() instanceof ClickGuiScreen screen ? screen : null;
    }

    private static CustomGuiScreen child(CustomGuiScreen parent, String name) {
        for (CustomGuiScreen child : parent.getChildren()) {
            if (name.equals(child.getName())) {
                return child;
            }
        }

        return null;
    }

    private void step(Minecraft mc) {
        ClickGuiScreen gui = clickGui();
        switch (this.step) {
            case WAIT_TITLE -> {
                if (mc.gui.screen() != null && mc.gui.overlay() == null && this.ticks > 40) {
                    if (Client.getInstance().clientMode == ClientMode.INDETERMINATE || Client.getInstance().moduleManager == null) {
                        Client.getInstance().setupClient(ClientMode.JELLO);
                    }

                    this.music.setVolume(TEST_VOLUME);
                    this.check(Client.getInstance().guiManager.openScreenByName(KeyManager.CLICK_GUI_SCREEN), "Click GUI opens");
                    this.go(Step.WAIT_LISTS);
                }
            }
            case WAIT_LISTS -> {
                if (gui == null) {
                    if (this.ticks > 100) {
                        this.check(false, "Click GUI is the current screen");
                        this.go(Step.QUIT);
                    }

                    return;
                }

                MusicPlayer player = gui.musicPlayer;
                long loaded = MusicPlayer.videos.stream().filter(v -> MusicPlayer.videoMap.containsKey(v.videoId)).count();
                int tabs = MusicPlayer.getTabs(player).getButton().getChildren().size();
                if (this.ticks % 100 == 0) {
                    LOGGER.info("[MU-TEST] {} of {} lists loaded, {} tabs", loaded, MusicPlayer.videos.size(), tabs);
                }

                if (tabs >= MusicPlayer.videos.size() && this.ticks > 60 || this.ticks > 20 * 240) {
                    for (MusicVideoManager list : MusicPlayer.videos) {
                        LOGGER.info("[MU-TEST] list {} ({}): {} songs", list.name, list.videoId, list.videoList.size());
                        if (this.playlist == null && !list.videoList.isEmpty()) {
                            this.playlist = list;
                        }
                    }

                    this.check(tabs == MusicPlayer.videos.size(), "all " + MusicPlayer.videos.size() + " playlist tabs shown (" + tabs + ")");
                    this.check(this.playlist != null, "a playlist has songs");
                    this.screenshot(mc, "playlists");
                    this.go(this.playlist != null ? Step.OPEN_TAB : Step.ALERT);
                }
            }
            case OPEN_TAB -> {
                if (gui == null) {
                    this.go(Step.QUIT);
                    return;
                }

                if (this.ticks == 1) {
                    CustomGuiScreen queue = child(gui.musicPlayer, this.playlist.videoId);
                    this.check(queue instanceof ScrollableContentPanel, "song grid of " + this.playlist.name + " exists");
                    if (queue instanceof ScrollableContentPanel panel) {
                        MusicPlayer.method13210(gui.musicPlayer, panel);
                    }
                } else if (this.ticks == 20 * 8) {
                    this.screenshot(mc, "playlist-grid");
                    this.go(Step.PLAY);
                }
            }
            case PLAY -> {
                List<YoutubeVideoData> songs = this.playlist.videoList;
                YoutubeVideoData song = songs.get(0);
                this.check(gui != null && gui.hasJelloMusicRequirements(), "hasJelloMusicRequirements() with yt-dlp installed");
                LOGGER.info("[MU-TEST] Playing {} \"{}\" from {}", song.videoId, song.title, this.playlist.name);
                MusicPlayer.playSong(gui.musicPlayer, this.playlist, song);
                this.mark = System.currentTimeMillis();
                this.go(Step.PLAYING);
            }
            case PLAYING -> {
                if (this.ticks % 20 == 0) {
                    this.progress("playing");
                }

                if (this.music.getLinePosition() > 6_000_000L) {
                    LOGGER.info("[MU-TEST] Audio started {} ms after playSong", System.currentTimeMillis() - this.mark);
                    this.firstTitle = this.music.getSongTitle();
                    this.check(this.music.isPlayingSong() && this.music.getDecodedFrames() > 100, "song decodes and plays");
                    this.check(this.music.getDurationInt() > 0, "song length known (" + this.music.getDurationInt() + " s)");
                    this.screenshot(mc, "playing");
                    this.music.setPlaying(false);
                    this.go(Step.PAUSED);
                } else if (this.ticks > 20 * 120) {
                    this.check(false, "song starts within 120 s");
                    this.go(Step.ALERT);
                }
            }
            case PAUSED -> {
                if (this.ticks == 20) {
                    this.markFrames = this.music.getDecodedFrames();
                    this.markLine = this.music.getLinePosition();
                } else if (this.ticks == 60) {
                    this.progress("paused");
                    this.check(this.music.getDecodedFrames() == this.markFrames, "pause stops decoding");
                    this.check(Math.abs(this.music.getLinePosition() - this.markLine) < 50_000L, "pause stops the line");
                    this.screenshot(mc, "paused");
                    this.music.setPlaying(true);
                    this.go(Step.RESUMED);
                }
            }
            case RESUMED -> {
                if (this.ticks == 60) {
                    this.progress("resumed");
                    this.check(this.music.getDecodedFrames() > this.markFrames, "resume decodes again");
                    this.check(this.music.getLinePosition() > this.markLine + 500_000L, "resume moves the line");
                    this.music.setVolume(30);
                    this.go(Step.VOLUME);
                }
            }
            case VOLUME -> {
                if (this.ticks == 20) {
                    float gain = this.music.getLineGain();
                    this.check(Math.abs(gain - 20.0F * (float) Math.log10(0.30)) < 0.2F, "volume 30 sets gain " + gain + " dB");
                    this.music.setVolume(TEST_VOLUME);
                } else if (this.ticks == 40) {
                    float gain = this.music.getLineGain();
                    this.check(Math.abs(gain - 20.0F * (float) Math.log10(TEST_VOLUME / 100.0)) < 0.2F, "volume " + TEST_VOLUME + " sets gain " + gain + " dB");
                    this.markLine = this.music.getDuration();
                    this.music.setDuration(60.0);
                    this.go(Step.SEEK);
                }
            }
            case SEEK -> {
                if (this.ticks == 60) {
                    this.progress("seeked");
                    this.check(this.music.getDuration() >= 60L && this.music.getDuration() <= 66L, "seek to 60 s (at " + this.music.getDuration() + " s)");
                    this.markFrames = this.music.getDecodedFrames();
                    this.music.playNextSong();
                    this.mark = System.currentTimeMillis();
                    this.go(Step.NEXT);
                }
            }
            case NEXT -> {
                if (this.ticks % 20 == 0) {
                    this.progress("next");
                }

                String title = this.music.getSongTitle();
                if (this.music.getLinePosition() > 4_000_000L && title != null && !title.equals(this.firstTitle) && this.ticks > 40) {
                    LOGGER.info("[MU-TEST] Next song started {} ms after playNextSong", System.currentTimeMillis() - this.mark);
                    this.check(true, "next song plays (\"" + title + "\")");
                    this.screenshot(mc, "next");
                    this.go(Step.ALERT);
                } else if (this.ticks > 20 * 120) {
                    this.check(false, "next song starts within 120 s");
                    this.go(Step.ALERT);
                }
            }
            case ALERT -> {
                if (this.ticks == 1) {
                    this.music.setPlaying(false);
                    YtDlp.pretendMissing = true;
                    this.check(gui != null && !gui.hasJelloMusicRequirements(), "hasJelloMusicRequirements() is false without yt-dlp");
                } else if (this.ticks == 40) {
                    this.check(gui != null && gui.dependenciesAlert != null, "dependency alert shown");
                    this.screenshot(mc, "ytdlp-alert");
                } else if (this.ticks == 60) {
                    YtDlp.pretendMissing = false;
                    this.go(Step.QUIT);
                }
            }
            case QUIT -> {
                this.music.setVolume(this.originalVolume);
                LOGGER.info("[MU-TEST] Finished with {} failure(s); quitting", this.failures);
                this.go(Step.DONE);
                mc.stop();
            }
            case DONE -> {
            }
        }
    }

    /** After {@link MusicManager#shutdown()} (registered after it): no music thread may be left. */
    private void afterStop() {
        List<String> left = Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .map(Thread::getName)
                .filter(name -> name.equals("Sigma Music") || name.equals("Sigma Music download") || name.equals("Sigma Music prefetch") || name.startsWith("Sigma yt-dlp"))
                .toList();
        this.check(left.isEmpty(), "no playback threads left after stop " + left);
        LOGGER.info("[MU-TEST] Total failures: {}", this.failures);
    }

    private void screenshot(Minecraft mc, String what) {
        String name = LocalTime.now().format(DateTimeFormatter.ofPattern("HHmm")) + "-" + what + ".png";
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> this.save(image, name));
    }

    private void save(NativeImage image, String name) {
        try (image) {
            File file = this.outDir.resolve(name).toFile();
            Files.createDirectories(this.outDir);
            image.writeToFile(file);
            LOGGER.info("[MU-TEST] Screenshot saved to {}", file.getAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("[MU-TEST] Could not save screenshot {}", name, exception);
        }
    }
}

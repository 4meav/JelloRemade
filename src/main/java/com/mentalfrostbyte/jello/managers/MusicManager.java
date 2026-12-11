package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;
import com.mentalfrostbyte.jello.util.system.sound.AudioRepeatMode;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Music player state (P2, lane C2). Upstream streamed YouTube through yt-dlp (auto-downloaded from GitHub), JAAD and
 * a {@code SourceDataLine}; D15 replaces that with a local-file player ({@code sigma5/music/}). This facade keeps the
 * settings and the state the UI reads; playback is TODO(C2).
 * <p>Renamed: {@code method24322} → {@link #getPosition()}, {@code loadSettings()} → {@link #loadSettings(JsonObject)}
 * and {@code saveMusicSettings()} → {@link #saveMusicSettings(JsonObject)} (they take {@code Client.config}).
 * Dropped with the YouTube path: {@code playSong(Thumbnails, YoutubeVideoData)}, {@code processVideoThumbnail},
 * {@code resolveAudioStream}, {@code doesYTDLPExist}, {@code setupDownloadThread}, {@code download},
 * {@code prepareYtDlpExecutable}, {@code hasPython}, {@code hasVCRedist}.
 * TODO(merge): {@code getSongThumbnail()} and {@code getNotificationImage()} return F2's {@code Texture}.
 */
public class MusicManager extends Manager {
	public BufferedImage scaledThumbnail;
	public String songTitle = "";
	public List<double[]> visualizerData = new ArrayList<>();
	public List<Double> amplitudes = new ArrayList<>();

	private boolean playing;
	private int volume = 50;
	private long duration = -1L;
	private long totalDuration;
	private double position;
	private boolean spectrum = true;
	private AudioRepeatMode repeat = AudioRepeatMode.REPEAT;

	/** Reads {@code config.music} ({@code volume} clamped to 0-100, {@code spectrum}, {@code repeat}). */
	public void loadSettings(JsonObject config) {
		JsonObject music = GsonUtil.getJSONObjectOrNull(config, "music");
		if (music == null) {
			return;
		}
		this.volume = Math.max(0, Math.min(100, GsonUtil.getIntOrDefault(music, "volume", this.volume)));
		this.spectrum = GsonUtil.getBooleanOrDefault(music, "spectrum", this.spectrum);
		this.repeat = AudioRepeatMode.parseRepeat(GsonUtil.getIntOrDefault(music, "repeat", this.repeat.type));
	}

	public void saveMusicSettings(JsonObject config) {
		JsonObject music = new JsonObject();
		music.addProperty("volume", this.volume);
		music.addProperty("spectrum", this.spectrum);
		music.addProperty("repeat", this.repeat.type);
		config.add("music", music);
	}

	public void setRepeat(AudioRepeatMode repeat) {
		this.repeat = repeat;
	}

	public AudioRepeatMode getRepeat() {
		return this.repeat;
	}

	/** TODO(C2): flush the output line when pausing. */
	public void setPlaying(boolean playing) {
		this.playing = playing;
	}

	public boolean isPlayingSong() {
		return this.playing;
	}

	/** 0-100. Upstream also saved the settings here; the port saves them with the rest of {@code config.json}. */
	public void setVolume(int volume) {
		this.volume = Math.max(0, Math.min(100, volume));
	}

	public int getVolume() {
		return this.volume;
	}

	public void setSpectrum(boolean spectrum) {
		this.spectrum = spectrum;
	}

	public boolean isSpectrum() {
		return this.spectrum;
	}

	public void playPreviousSong() {
		throw new UnsupportedOperationException("TODO(C2)");
	}

	public void playNextSong() {
		throw new UnsupportedOperationException("TODO(C2)");
	}

	/** Seconds played of the current song. */
	public long getDuration() {
		return this.totalDuration;
	}

	/** Upstream {@code method24322}: playback position. */
	public double getPosition() {
		return this.position;
	}

	/** Length of the current song in seconds, -1 if unknown. */
	public int getDurationInt() {
		return (int) this.duration;
	}

	/** Seeks to {@code seconds}. TODO(C2). */
	public void setDuration(double seconds) {
		throw new UnsupportedOperationException("TODO(C2)");
	}

	public String getSongTitle() {
		return this.songTitle;
	}
}

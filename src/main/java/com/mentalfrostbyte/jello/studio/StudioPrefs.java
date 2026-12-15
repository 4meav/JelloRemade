package com.mentalfrostbyte.jello.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Studio's own settings, saved in {@code jello/studio/settings.json} as soon as they change. */
public final class StudioPrefs {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static StudioPrefs instance;

	/** Instant replay. */
	public boolean buffer = true;
	public int bufferSeconds = 60;
	/** "720p", "1080p" or "match": the default export size of a saved clip. */
	public String quality = "1080p";
	public boolean pauseInMenus = true;
	public boolean openAfterSaving = false;
	public boolean showPill = true;

	/** Export defaults. */
	public String resolution = "1080p";
	public int fps = 60;
	public String format = "mp4-h264-high";
	public boolean includeMusic = true;
	public boolean burnVisualizer = false;
	public boolean beatSync = true;
	/** Empty: {@code jello/studio/exports}. */
	public String exportDir = "";
	/** Empty: ffmpeg is looked up on PATH. */
	public String ffmpegPath = "";

	private StudioPrefs() {
	}

	public static synchronized StudioPrefs get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static StudioPrefs load() {
		try {
			Path file = StudioPaths.settings();
			if (Files.isRegularFile(file)) {
				StudioPrefs prefs = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), StudioPrefs.class);
				if (prefs != null) {
					prefs.clamp();
					return prefs;
				}
			}
		} catch (IOException | RuntimeException ignored) {
			// A broken file gives the defaults and is overwritten on the next change.
		}
		return new StudioPrefs();
	}

	private void clamp() {
		this.bufferSeconds = Math.max(15, Math.min(300, this.bufferSeconds));
		this.fps = this.fps == 30 ? 30 : 60;
		if (this.quality == null) {
			this.quality = "1080p";
		}
		if (this.resolution == null) {
			this.resolution = "1080p";
		}
		if (this.format == null) {
			this.format = "mp4-h264-high";
		}
		if (this.exportDir == null) {
			this.exportDir = "";
		}
		if (this.ffmpegPath == null) {
			this.ffmpegPath = "";
		}
	}

	public synchronized void save() {
		this.clamp();
		try {
			StudioPaths.writeAtomically(StudioPaths.settings(), GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
		} catch (IOException ignored) {
			// Kept in memory; tried again at the next change.
		}
	}

	public Path exportFolder() {
		return this.exportDir.isEmpty() ? StudioPaths.exports() : Path.of(this.exportDir);
	}
}

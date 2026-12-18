package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.BufferHud;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Board 1b: Jello Settings, the "Replay &amp; Studio" page. Every change is saved at once. */
public final class SettingsScreen extends StudioScreen {
	private static String[] nav() {
		return new String[]{JelloText.t("studio.settings.navScreens", "Screens"), JelloText.t("studio.settings.navInterface", "Interface"),
				JelloText.t("studio.settings.navNotifications", "Notifications"), JelloText.t("studio.settings.navPerformance", "Performance"),
				JelloText.t("studio.settings.navVisuals", "Visuals"), JelloText.t("studio.settings.replayStudio", "Replay & Studio"),
				JelloText.t("studio.settings.navAbout", "About")};
	}

	/** The category of the old settings screen each row opens; -1 is this page. */
	private static final int[] NAV_TARGET = {0, 1, 2, 3, 4, -1, 5};
	private static String[] qualities() {
		return new String[]{"720p", "1080p", JelloText.t("studio.settings.matchGame", "Match game")};
	}

	private static final int FRAMES = 10;

	private boolean capturing;
	private final Map<BufferedImage, Ui6Texture> strip = new IdentityHashMap<>();

	public SettingsScreen(@Nullable Screen parent) {
		super("Replay & Studio", 1280.0F, 720.0F, parent);
	}

	@Override
	protected void draw(Ui ui) {
		StudioPrefs prefs = StudioPrefs.get();
		Backdrop.draw(ui, this.dw, this.dh);
		float ox = (this.dw - 1280.0F) / 2.0F;
		float oy = (this.dh - 720.0F) / 2.0F;

		ui.text(JelloText.t("studio.settings.jelloSettings", "Jello Settings"), ox + 120.0F, oy + 44.0F, 40.0F, StudioStyle.onDark(), Ui.Weight.BOLD);
		ui.text(JelloText.t("studio.settings.howTheClientLooksAnd", "How the client looks and behaves. Modules stay in the Click GUI."), ox + 120.0F, oy + 96.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.82F));
		ui.right(JelloText.t("studio.settings.escToClose", "Esc to close"), ox + 1160.0F, oy + 105.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.75F), Ui.Weight.LIGHT);

		float cx = ox + 120.0F;
		float cy = oy + 150.0F;
		ui.shadow(cx, cy, 1040.0F, 530.0F, 14.0F, "glass");
		ui.round(cx, cy, 1040.0F, 530.0F, 14.0F, StudioStyle.surface());
		ui.clip(cx, cy, 220.0F, 530.0F, () -> ui.round(cx, cy, 240.0F, 530.0F, 14.0F, StudioStyle.panel()));
		String[] nav = nav();
		for (int i = 0; i < nav.length; i++) {
			float y = cy + 22.0F + 44.0F * i;
			boolean here = NAV_TARGET[i] < 0;
			Object id = "nav" + i;
			if (here) {
				ui.rect(cx, y, 220.0F, 44.0F, Ui.accent());
			} else if (ui.hovered(id)) {
				ui.rect(cx, y, 220.0F, 44.0F, StudioStyle.track());
			}
			ui.mid(nav[i], cx + 30.0F, y + 22.0F, 18.0F, here ? StudioStyle.onAccent() : StudioStyle.ink());
			if (!here) {
				int target = NAV_TARGET[i];
				ui.click(id, cx, y, 220.0F, 44.0F, () -> this.openCategory(target));
			}
		}
		ui.text("Jello 6", cx + 30.0F, cy + 530.0F - 56.0F, 13.0F, StudioStyle.muted());
		ui.text(JelloText.t("studio.settings.savedAutomatically", "Saved automatically"), cx + 30.0F, cy + 530.0F - 37.0F, 13.0F, StudioStyle.muted());

		float left = cx + 260.0F;
		float right = left + 390.0F;
		ui.text(JelloText.t("studio.settings.replayStudio", "Replay & Studio"), left, cy + 20.0F, 30.0F, StudioStyle.ink());
		ui.text(JelloText.t("studio.settings.alwaysRecordingTheLastMinute", "Always recording the last minute, so the moment is never lost. Everything stays on this computer."),
				left, cy + 62.0F, 14.0F, StudioStyle.muted());

		ui.text(JelloText.t("studio.settings.instantReplay", "INSTANT REPLAY"), left, cy + 91.0F, 13.0F, StudioStyle.faint(), Ui.Weight.MEDIUM);
		float y = cy + 113.0F;
		this.row(ui, left, y, JelloText.t("studio.settings.alwaysOnBuffer", "Always-on buffer"), JelloText.t("studio.settings.keepsTheLastMinuteIn", "Keeps the last minute in memory while you play"));
		ui.toggle("buffer", left + 312.0F, y + 14.0F, prefs.buffer, () -> {
			prefs.buffer = !prefs.buffer;
			prefs.save();
			if (!prefs.buffer) {
				InstantReplay.clear();
			}
		});
		y += 50.0F;
		this.row(ui, left, y, JelloText.t("studio.settings.bufferLength", "Buffer length"), JelloText.t("studio.settings.15STo5Min", "15 s to 5 min"));
		float position = (float) Math.sqrt((prefs.bufferSeconds - 15) / 285.0);
		ui.slider("length", left + 164.0F, y + 25.0F, 130.0F, position, false, v -> {
			prefs.bufferSeconds = length(v);
			prefs.save();
		});
		ui.round(left + 304.0F, y + 13.0F, 46.0F, 24.0F, 12.0F, StudioStyle.panel());
		ui.center(BufferHud.seconds(prefs.bufferSeconds), left + 327.0F, y + 25.0F, 13.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
		y += 50.0F;
		this.row(ui, left, y, JelloText.t("studio.settings.quality", "Quality"), JelloText.t("studio.settings.60FpsEitherWay", "60 fps either way"));
		int quality = "720p".equals(prefs.quality) ? 0 : "match".equals(prefs.quality) ? 2 : 1;
		ui.segmented("quality", left + 350.0F - ui.segmentedWidth(qualities()), y + 11.0F, qualities(), quality, false, i -> {
			prefs.quality = i == 0 ? "720p" : i == 2 ? "match" : "1080p";
			prefs.resolution = i == 0 ? "720p" : "1080p";
			prefs.save();
		});
		y += 50.0F;
		this.row(ui, left, y, JelloText.t("studio.settings.saveKey", "Save key"), JelloText.t("studio.settings.onePressSavesTheBuffer", "One press saves the buffer"));
		String key = this.capturing ? JelloText.t("studio.settings.pressAKey", "Press a key") : StudioEntry.saveKeyName();
		float keyWidth = ui.keycapWidth(key);
		float changeWidth = ui.width(this.capturing ? JelloText.t("studio.settings.cancel", "Cancel") : JelloText.t("studio.settings.change", "Change"), 13.0F, Ui.Weight.MEDIUM);
		ui.keycap(left + 350.0F - changeWidth - 12.0F - keyWidth, y + 11.0F, key);
		ui.button("change", this.capturing ? JelloText.t("studio.settings.cancel", "Cancel") : JelloText.t("studio.settings.change", "Change"), left + 350.0F - changeWidth, y + 13.0F, changeWidth, 24.0F,
				Ui.Button.LINK, () -> this.capturing = !this.capturing);

		ui.text(JelloText.t("studio.settings.storageAndStudio", "STORAGE AND STUDIO"), right, cy + 91.0F, 13.0F, StudioStyle.faint(), Ui.Weight.MEDIUM);
		y = cy + 113.0F;
		this.row(ui, right, y, JelloText.t("studio.settings.memoryInUse", "Memory in use"), JelloText.t("studio.settings.growsWithLengthAndQuality", "Grows with length and quality"));
		ui.right(BufferHud.megabytes(InstantReplay.memoryBytes()), right + 350.0F, y + 25.0F, 15.0F, StudioStyle.ink(), Ui.Weight.LIGHT);
		y += 50.0F;
		this.row(ui, right, y, JelloText.t("studio.settings.pauseInMenus", "Pause in menus"), JelloText.t("studio.settings.menusAndThePauseScreen", "Menus and the pause screen are skipped"));
		ui.toggle("pause", right + 312.0F, y + 14.0F, prefs.pauseInMenus, () -> {
			prefs.pauseInMenus = !prefs.pauseInMenus;
			prefs.save();
		});
		y += 50.0F;
		this.row(ui, right, y, JelloText.t("studio.settings.openStudioAfterSaving", "Open Studio after saving"), JelloText.t("studio.settings.otherwiseTheToastOffersIt", "Otherwise the toast offers it"));
		ui.toggle("open", right + 312.0F, y + 14.0F, prefs.openAfterSaving, () -> {
			prefs.openAfterSaving = !prefs.openAfterSaving;
			prefs.save();
		});
		y += 50.0F;
		this.row(ui, right, y, JelloText.t("studio.settings.savedTo", "Saved to"), JelloText.t("studio.settings.inThisProfileSGame", "In this profile's game folder"));
		String folder = StudioPaths.display(StudioPaths.replays());
		float folderWidth = ui.width(folder, 13.0F, Ui.Weight.LIGHT);
		ui.mid(folder, right + 350.0F - folderWidth, y + 25.0F, 13.0F, ui.hovered("folder") ? StudioStyle.link() : StudioStyle.muted());
		ui.click("folder", right + 350.0F - folderWidth, y + 13.0F, folderWidth, 24.0F, () -> {
			StudioPaths.ensure();
			Blaze3D.openPath(StudioPaths.replays());
		});

		this.preview(ui, left, cy + 329.0F, 740.0F, prefs);
	}

	private void row(Ui ui, float x, float y, String label, String sub) {
		ui.mid(label, x, y + 18.0F, 16.0F, StudioStyle.ink());
		ui.mid(sub, x, y + 36.0F, 12.0F, StudioStyle.muted());
		ui.rect(x, y + 49.0F, 350.0F, 1.0F, StudioStyle.field());
	}

	/** The "If you press F8 now" strip, from the thumbnails inside the buffer window. */
	private void preview(Ui ui, float x, float y, float w, StudioPrefs prefs) {
		ui.round(x, y, w, 165.0F, 12.0F, StudioStyle.panel());
		String key = StudioEntry.saveKeyName();
		ui.text(JelloText.t("studio.settings.ifYouPress", "If you press {0} now, you keep this", key), x + 16.0F, y + 12.0F, 14.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
		int held = (int) Math.round(InstantReplay.bufferedSeconds());
		String span = JelloText.t("studio.settings.span", "0:00 – {0} of the last {1}", clock(held), prefs.bufferSeconds == 60 ? JelloText.t("studio.library.minute", "minute") : BufferHud.seconds(prefs.bufferSeconds));
		ui.right(span, x + w - 16.0F, y + 21.0F, 12.0F, StudioStyle.muted(), Ui.Weight.LIGHT);

		float sx = x + 16.0F;
		float sy = y + 37.0F;
		float sw = w - 32.0F;
		List<InstantReplay.Thumb> frames = InstantReplay.filmstrip();
		ui.round(sx, sy, sw, 62.0F, 8.0F, StudioStyle.darkField());
		if (frames.isEmpty()) {
			String why = !prefs.buffer ? JelloText.t("studio.settings.instantReplayIsOff", "Instant replay is off")
					: InstantReplay.isBuffering() ? JelloText.t("studio.settings.theFirstPictureIsOn", "The first picture is on its way") : JelloText.t("studio.settings.nothingBufferedYetItStarts", "Nothing buffered yet: it starts when you join a world");
			ui.center(why, sx + sw / 2.0F, sy + 31.0F, 13.0F, Ui.alpha(StudioStyle.onDark(), 0.7F), Ui.Weight.LIGHT);
		} else {
			float cell = sw / FRAMES;
			long length = Math.max(1L, held * 1000L);
			ui.clip(sx, sy, sw, 62.0F, () -> {
				for (int i = 0; i < FRAMES; i++) {
					long age = length - (long) ((i + 0.5) * length / FRAMES);
					InstantReplay.Thumb best = frames.get(0);
					for (InstantReplay.Thumb thumb : frames) {
						if (Math.abs(thumb.at() - age) < Math.abs(best.at() - age)) {
							best = thumb;
						}
					}
					BufferedImage image = best.image();
					Ui6Texture texture = this.strip.computeIfAbsent(image, k -> Ui6Texture.of("studio strip", k));
					ui.image(texture, sx + cell * i, sy, cell, 62.0F, 0.0F);
				}
			});
			ui.rect(sx + sw - 3.0F, sy, 3.0F, 62.0F, Ui.accent());
		}
		this.prune(frames);
		ui.text("−" + BufferHud.seconds(prefs.bufferSeconds), sx, sy + 70.0F, 11.0F, StudioStyle.muted());
		ui.center("−" + BufferHud.seconds(prefs.bufferSeconds / 2), sx + sw / 2.0F, sy + 76.0F, 11.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		ui.right(JelloText.t("studio.settings.now", "now"), sx + sw, sy + 76.0F, 11.0F, StudioStyle.link(), Ui.Weight.MEDIUM);
		ui.rect(sx, y + 129.0F, sw, 1.0F, StudioStyle.track());
		ui.text(JelloText.t("studio.settings.aSavedMinuteIsA", "A saved minute is a replay, not a video: you can move the camera and cut it later in Studio."), sx, y + 137.0F, 13.0F, StudioStyle.ink());
	}

	private void prune(List<InstantReplay.Thumb> frames) {
		Map<BufferedImage, Boolean> alive = new IdentityHashMap<>();
		for (InstantReplay.Thumb thumb : frames) {
			alive.put(thumb.image(), true);
		}
		List<BufferedImage> gone = new ArrayList<>();
		for (BufferedImage image : this.strip.keySet()) {
			if (!alive.containsKey(image)) {
				gone.add(image);
			}
		}
		for (BufferedImage image : gone) {
			this.strip.remove(image).release();
		}
	}

	private static String clock(int seconds) {
		return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
	}

	/** The slider is not linear: short buffers get finer steps. */
	private static int length(float position) {
		double seconds = 15.0 + 285.0 * position * position;
		int step = seconds < 60 ? 5 : seconds < 120 ? 15 : 30;
		return (int) Math.max(15, Math.min(300, Math.round(seconds / step) * step));
	}

	private void openCategory(int index) {
		JelloSettingsScreen settings = new JelloSettingsScreen();
		settings.showCategory(index);
		SigmaScreenHost.open(settings);
	}

	@Override
	protected boolean onKey(KeyEvent event) {
		if (!this.capturing) {
			return false;
		}
		this.capturing = false;
		if (!event.isEscape()) {
			StudioEntry.setSaveKey(InputConstants.getKey(event));
		}
		return true;
	}

	@Override
	public void removed() {
		this.strip.values().forEach(Ui6Texture::release);
		this.strip.clear();
	}
}

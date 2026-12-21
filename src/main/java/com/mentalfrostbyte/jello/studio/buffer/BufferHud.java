package com.mentalfrostbyte.jello.studio.buffer;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayTime;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import org.jspecify.annotations.Nullable;

/**
 * The instant replay's two pieces of HUD: the "Replay buffer" pill beside the watermark and the toast after a save, with
 * "Open in Studio" and "Dismiss". The toast's buttons work when there is a pointer (chat, the pause menu).
 */
public final class BufferHud {
	private static final long TOAST_MS = 10_000L;

	private static InstantReplay.@Nullable Saved saved;
	private static @Nullable String error;
	private static @Nullable Ui6Texture thumb;
	private static long shownAt;
	/** Time left, counted down while the toast is drawn and not under the pointer. */
	private static long left;

	/** Button rectangles of the last frame, in the units of the canvas the toast was drawn on. */
	private static float openX;
	private static float openY;
	private static float openW;
	private static float dismissX;
	private static float dismissW;

	private BufferHud() {
	}

	public static void show(InstantReplay.@Nullable Saved result, @Nullable String problem) {
		release();
		saved = result;
		error = result == null ? problem == null ? JelloText.t("studio.hud.saveFailed", "Could not save the replay") : problem : null;
		thumb = result == null || result.thumb() == null ? null : Ui6Texture.of("studio toast", result.thumb());
		left = TOAST_MS;
		shownAt = System.currentTimeMillis();
	}

	private static void release() {
		if (thumb != null) {
			thumb.release();
			thumb = null;
		}
	}

	public static void dismiss() {
		release();
		saved = null;
		error = null;
	}

	/*
	 * Both are placed around the Jello 5.1 layout and sized like it, in window pixels whatever the GUI scale: the pill
	 * beside the watermark, the toast in the corner the notifications use.
	 */

	/** Drawn with the HUD (no screen open). */
	public static void hud(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		if (!StudioEntry.active() || mc.level == null || ReplayPlayback.isActive() || mc.gui.screen() != null) {
			return;
		}
		StudioPrefs prefs = StudioPrefs.get();
		boolean showPill = prefs.buffer && prefs.showPill && !HudState.isDebugOpen() && !DebugOverlayLines.shown();
		if (!showPill && saved == null && error == null) {
			return; // nothing to draw: no canvas for this frame
		}
		float density = Ui6Hud.density();
		try (Ui6Canvas c = new Ui6Canvas(graphics, density)) {
			Ui ui = Ui.hud(c, 1.0F);
			if (showPill) {
				pill(ui);
			}
			toast(ui, c.rootWidth(), c.rootHeight(), -1.0F, -1.0F, density);
		}
	}

	/** Drawn over whatever screen is open, so the buttons can be clicked. */
	public static void overScreen(GuiGraphicsExtractor graphics) {
		if (saved == null && error == null || !StudioEntry.active()) {
			return;
		}
		float density = overScreenDensity();
		try (Ui6Canvas c = new Ui6Canvas(graphics, density)) {
			toast(Ui.hud(c, 1.0F), c.rootWidth(), c.rootHeight(), Ui6Scale.mouseX() / density, Ui6Scale.mouseY() / density,
					density);
		}
	}

	/** Window pixels over the game's own screens, as on the HUD; over a UI 6 screen, that screen's scale. */
	private static float overScreenDensity() {
		return Minecraft.getInstance().gui.screen() instanceof Ui6Screen ? 1.0F : Ui6Hud.density();
	}

	/**
	 * Where the toast's bottom edge goes: the notification corner, above any notification or toast that is showing, and
	 * with chat open above its input line.
	 */
	private static float toastBottom(float height, float k) {
		NotificationManager notifications = Client.getInstance().notificationManager;
		int stack = Math.max(notifications == null ? 0 : notifications.stackHeight(), Ui6Toasts.bottomStackHeight());
		float bottom = height - (stack > 0 ? stack + NotificationManager.PADDING : NotificationManager.BOTTOM_MARGIN) / k;
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof ChatScreen) {
			// The input line is the lowest 14 GUI units; the engine's toasts leave 16.
			float line = 16.0F * (float) mc.getWindow().getGuiScale() / Ui6Scale.pixelRatio() / k;
			bottom = Math.min(bottom, height - line);
		}
		return bottom;
	}

	private static void pill(Ui ui) {
		String label;
		if (InstantReplay.isSaving()) {
			label = JelloText.t("studio.hud.saving", "Saving the replay");
		} else if (!InstantReplay.isBuffering()) {
			label = JelloText.t("studio.hud.bufferNextJoin", "Replay buffer · from the next join");
		} else {
			label = JelloText.t("studio.hud.buffer", "Replay buffer · {0}", seconds((int) Math.round(InstantReplay.bufferedSeconds())));
		}
		String key = StudioEntry.saveKeyName();
		float text = ui.width(label, 14.0F, Ui.Weight.MEDIUM);
		float keyW = Math.max(22.0F, ui.width(key, 12.0F, Ui.Weight.MEDIUM) + 14.0F);
		float w = 14.0F + 16.0F + 8.0F + text + 10.0F + keyW + 8.0F;
		// Beside the watermark: the compass, boss bars and status pill have the top centre, the module list the right.
		float x = Ui6Tokens.number("hud.watermark.x", 0.0F) + Ui6Tokens.number("hud.watermark.width", 170.0F) + 8.0F;
		float y = 27.0F;
		ui.box(x, y, w, 34.0F, 17.0F, Ui.alpha(StudioStyle.darkBack(), 0.62F), 1.0F, Ui.alpha(StudioStyle.onDark(), 0.22F));
		ui.icon(Icons.RING, x + 14.0F, y + 9.0F, 16.0F, InstantReplay.isBuffering() ? Ui.accent() : Ui.alpha(StudioStyle.onDark(), 0.5F));
		ui.mid(label, x + 38.0F, y + 17.0F, 14.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		float kx = x + 38.0F + text + 10.0F;
		ui.box(kx, y + 7.0F, keyW, 20.0F, 5.0F, Ui.alpha(StudioStyle.onDark(), 0.12F), 1.0F, Ui.alpha(StudioStyle.onDark(), 0.32F));
		ui.center(key, kx + keyW / 2.0F, y + 17.0F, 12.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
	}

	private static void toast(Ui ui, float width, float height, float mx, float my, float density) {
		InstantReplay.Saved result = saved;
		String problem = error;
		if (result == null && problem == null) {
			return;
		}
		float w = 408.0F;
		float h = 108.0F;
		float k = density * Ui6Hud.windowPxPerUnit(); // window px per canvas unit, for the notifications' places
		float x = width - NotificationManager.RIGHT_MARGIN / k - w;
		float y = toastBottom(height, k) - h;
		boolean hover = mx >= x && my >= y && mx < x + w && my < y + h;
		long now = System.currentTimeMillis();
		if (!hover) {
			left -= Math.min(100L, Math.max(0L, now - shownAt));
		}
		shownAt = now;
		if (left <= 0L) {
			dismiss();
			return;
		}

		ui.shadow(x, y, w, h, 18.0F, "popover");
		ui.box(x, y, w, h, 18.0F, Ui.alpha(StudioStyle.darkPanel(), 0.9F), 1.0F, Ui.alpha(StudioStyle.onDark(), 0.22F));
		float tx = x + 14.0F;
		float ty = y + 14.0F;
		if (result != null) {
			ui.image(thumb, tx, ty, 136.0F, 76.0F, 9.0F);
			ui.circle(tx + 68.0F, ty + 38.0F, 14.0F, StudioStyle.tag(0.6F));
			ui.icon(Icons.PLAY, tx + 61.0F, ty + 31.0F, 14.0F, StudioStyle.tagInk());
			String time = ReplayTime.format(result.durationMs());
			float tw = ui.width(time, 11.0F, Ui.Weight.MEDIUM) + 10.0F;
			ui.round(tx + 136.0F - tw - 5.0F, ty + 76.0F - 21.0F, tw, 16.0F, 5.0F, StudioStyle.tag(0.7F));
			ui.center(time, tx + 136.0F - tw / 2.0F - 5.0F, ty + 76.0F - 13.0F, 11.0F, StudioStyle.tagInk(), Ui.Weight.MEDIUM);

			float cx = tx + 150.0F;
			float room = x + w - 14.0F - cx;
			ui.text(JelloText.t("studio.hud.savedLast", "Saved last {0}", seconds(Math.round(result.durationMs() / 1000.0F))), cx, ty - 1.0F, 17.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
			String sub = JelloText.t("studio.hud.savedDetail", "{0} · {1} · pressed {2}", result.title(), megabytes(result.bytes()), StudioEntry.saveKeyName());
			ui.text(ui.fit(sub, 12.0F, Ui.Weight.LIGHT, room), cx, ty + 24.0F, 12.0F, Ui.alpha(StudioStyle.onDark(), 0.82F));

			openX = cx;
			openY = ty + 46.0F;
			openW = ui.width(JelloText.t("studio.hud.openInStudio", "Open in Studio"), 13.0F, Ui.Weight.MEDIUM) + 48.0F;
			boolean overOpen = inside(mx, my, openX, openY, openW);
			ui.round(openX, openY, openW, 30.0F, 15.0F, overOpen ? Ui6Theme.accentHover() : Ui.accent());
			ui.icon(Icons.FILM, openX + 15.0F, openY + 8.0F, 14.0F, StudioStyle.darkInkOnAccent());
			ui.center(JelloText.t("studio.hud.openInStudio", "Open in Studio"), openX + openW / 2.0F + 9.0F, openY + 15.0F, 13.0F, StudioStyle.darkInkOnAccent(), Ui.Weight.MEDIUM);
			dismissX = openX + openW + 6.0F;
			dismissW = ui.width(JelloText.t("studio.hud.dismiss", "Dismiss"), 13.0F, Ui.Weight.MEDIUM) + 24.0F;
			if (inside(mx, my, dismissX, openY, dismissW)) {
				ui.round(dismissX, openY, dismissW, 30.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.14F));
			}
			ui.center(JelloText.t("studio.hud.dismiss", "Dismiss"), dismissX + dismissW / 2.0F, openY + 15.0F, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		} else {
			openW = 0.0F;
			ui.text(JelloText.t("studio.hud.notSaved", "Replay not saved"), tx + 4.0F, ty + 8.0F, 17.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
			ui.text(ui.fit(problem, 12.0F, Ui.Weight.LIGHT, w - 36.0F), tx + 4.0F, ty + 36.0F, 12.0F, Ui.alpha(StudioStyle.onDark(), 0.82F));
			dismissX = tx + 4.0F;
			dismissW = 80.0F;
			openY = ty + 58.0F;
			ui.round(dismissX, openY, dismissW, 28.0F, 14.0F, Ui.alpha(StudioStyle.onDark(), 0.14F));
			ui.center(JelloText.t("studio.hud.dismiss", "Dismiss"), dismissX + 40.0F, openY + 14.0F, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		}
		ui.round(x + 16.0F, y + h - 7.0F, (w - 32.0F) * Math.min(1.0F, left / (float) TOAST_MS), 3.0F, 1.5F, Ui.accent());
	}

	private static boolean inside(float mx, float my, float x, float y, float w) {
		return mx >= x && my >= y && mx < x + w && my < y + 30.0F;
	}

	/** A click on the open screen; true when the toast used it. */
	public static boolean click() {
		if (saved == null && error == null || !StudioEntry.active()) {
			return false;
		}
		float density = overScreenDensity();
		float mx = Ui6Scale.mouseX() / density;
		float my = Ui6Scale.mouseY() / density;
		InstantReplay.Saved result = saved;
		if (result != null && openW > 0.0F && inside(mx, my, openX, openY, openW)) {
			dismiss();
			StudioEntry.editReplay(result.file());
			return true;
		}
		if (inside(mx, my, dismissX, openY, dismissW)) {
			dismiss();
			return true;
		}
		return false;
	}

	public static String seconds(int seconds) {
		if (seconds < 120) {
			return seconds + " s";
		}
		return seconds % 60 == 0 ? seconds / 60 + " min" : ReplayTime.format(seconds * 1000);
	}

	public static String megabytes(long bytes) {
		double mb = bytes / (1024.0 * 1024.0);
		if (mb >= 1024.0) {
			return String.format(java.util.Locale.ROOT, "%.1f GB", mb / 1024.0);
		}
		return mb < 10.0 ? String.format(java.util.Locale.ROOT, "%.1f MB", mb) : Math.round(mb) + " MB";
	}
}

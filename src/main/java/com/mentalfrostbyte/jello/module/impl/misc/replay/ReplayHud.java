package com.mentalfrostbyte.jello.module.impl.misc.replay;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.replay.ReplayControlsScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * The in-world part of the viewer: a status bar and the keys (R controls, P pause, Left/Right seek 10 s, Up/Down speed).
 * Registered once by {@link ReplayPlayback#install()}; it only acts while a replay plays. Key events only reach it with
 * no screen open, so typing in chat is never affected.
 */
public final class ReplayHud {
	static final ReplayHud INSTANCE = new ReplayHud();

	private static final int KEY_R = 82;
	private static final int KEY_P = 80;
	private static final int KEY_RIGHT = 262;
	private static final int KEY_LEFT = 263;
	private static final int KEY_DOWN = 264;
	private static final int KEY_UP = 265;

	private ReplayHud() {
	}

	@EventTarget
	public void onKey(EventKeyPress event) {
		ReplayPlayback.Session current = ReplayPlayback.current();
		if (current == null || current.studio() || event.isPressed()) {
			return;
		}
		switch (event.getKey()) {
			case KEY_R -> {
				event.setCancelled(true);
				SigmaScreenHost.open(new ReplayControlsScreen());
			}
			case KEY_P -> {
				event.setCancelled(true);
				ReplayPlayback.togglePause();
			}
			case KEY_LEFT -> {
				event.setCancelled(true);
				ReplayPlayback.seekBy(-10_000);
			}
			case KEY_RIGHT -> {
				event.setCancelled(true);
				ReplayPlayback.seekBy(10_000);
			}
			case KEY_UP -> {
				event.setCancelled(true);
				ReplayPlayback.stepSpeed(1);
			}
			case KEY_DOWN -> {
				event.setCancelled(true);
				ReplayPlayback.stepSpeed(-1);
			}
			default -> {
			}
		}
	}

	@EventTarget
	public void onRender(EventRender2DCustom event) {
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s == null || s.studio()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		String state = s.seeking() ? JelloText.t("modtext.replay.seeking", "Seeking") : s.finished() ? JelloText.t("modtext.replay.end", "End of replay") : s.paused() ? JelloText.t("modtext.replay.paused", "Paused") : JelloText.t("modtext.replay.playing", "Playing");
		String text = ReplayTime.format(s.positionMs()) + " / " + ReplayTime.format(s.durationMs())
				+ "   " + speedLabel(s.speed()) + "   " + state;
		String hint = JelloText.t("modtext.replay.hint", "R controls   P pause   Left/Right seek   Up/Down speed");
		int width = Math.max(ResourceRegistry.JelloLightFont18.getWidth(text), ResourceRegistry.JelloLightFont14.getWidth(hint)) + 50;
		float x = (mc.getWindow().getWidth() - width) / 2.0F;
		float y = mc.getWindow().getHeight() - 96.0F;
		RenderUtil.drawRoundedRect(x, y, x + width, y + 66.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.55F));
		RenderUtil.drawString(ResourceRegistry.JelloLightFont18, x + 25.0F, y + 10.0F, text,
				RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.95F));
		RenderUtil.drawString(ResourceRegistry.JelloLightFont14, x + 25.0F, y + 36.0F, hint,
				RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.6F));
		float fraction = s.durationMs() <= 0 ? 0.0F : Math.min(1.0F, s.positionMs() / (float) s.durationMs());
		JelloDraw.bar(x + 25.0F, y + 58.0F, width - 50.0F, fraction, JelloDraw.BLUE, 1.0F);
	}

	static String speedLabel(float speed) {
		return speed == Math.rint(speed) ? String.format(Locale.ROOT, "%dx", (int) speed) : String.format(Locale.ROOT, "%sx", speed);
	}
}

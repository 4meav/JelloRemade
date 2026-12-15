package com.mentalfrostbyte.jello.studio.play;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.KeyboardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.buffer.BufferHud;
import com.mentalfrostbyte.jello.studio.export.Overlay;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Takes the picture a UI plane shows: opens the real Jello screen for a moment, photographs the finished frame and puts
 * the Studio screen back.
 */
public final class PlaneCapture {
	/** Jello's screens open with timed animations: wait this long, and a few frames, before the picture. */
	private static final long SETTLE_MS = 1500L;
	private static final int SETTLE_FRAMES = 20;

	private static @Nullable String screen;
	private static @Nullable Screen back;
	private static @Nullable Consumer<String> done;
	private static int frames;
	private static long openedAt;
	private static boolean reading;

	private PlaneCapture() {
	}

	public static boolean busy() {
		return screen != null || reading;
	}

	/** The picture of a screen, relative to {@code jello/studio}; the file may not exist yet. */
	public static String imageOf(String name) {
		return "planes/" + name + ".png";
	}

	/** {@code name}: "clickgui", "atlas", "keyboard" or "multiplayer". {@code done} gets the image's relative path. */
	public static void capture(String name, Screen returnTo, Consumer<String> whenDone) {
		if (busy()) {
			return;
		}
		Director director = Director.active();
		if (director != null) {
			director.holdScreen(true);
		}
		screen = name;
		back = returnTo;
		done = whenDone;
		frames = 0;
		openedAt = System.currentTimeMillis();
		BufferHud.dismiss(); // a toast still showing would be in the picture
		try {
			switch (name) {
				case "atlas" -> SigmaScreenHost.open(new MapsScreen());
				case "keyboard" -> SigmaScreenHost.open(new KeyboardScreen());
				case "multiplayer" -> SigmaScreenHost.open(new JelloMultiplayerScreen());
				default -> SigmaScreenHost.open(new ClickGuiScreen());
			}
		} catch (RuntimeException | LinkageError e) {
			Client.logger.warn("Studio: cannot open the {} screen for a plane", name, e);
			finish(null);
		}
	}

	/** After a frame has been drawn completely, GUI included. */
	public static void afterRender(Minecraft mc) {
		String name = screen;
		if (name == null || ++frames < SETTLE_FRAMES || System.currentTimeMillis() - openedAt < SETTLE_MS) {
			return;
		}
		screen = null;
		reading = true;
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
			reading = false;
			finish(save(name, image));
		});
	}

	private static @Nullable String save(String name, NativeImage image) {
		try (image) {
			int w = image.getWidth();
			int h = image.getHeight();
			BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					out.setRGB(x, y, image.getPixel(x, y));
				}
			}
			Path file = StudioPaths.root().resolve(imageOf(name));
			Files.createDirectories(file.getParent());
			ImageIO.write(out, "png", file.toFile());
			return imageOf(name);
		} catch (IOException e) {
			Client.logger.warn("Studio: cannot save the plane picture", e);
			return null;
		}
	}

	private static void finish(@Nullable String path) {
		Screen returnTo = back;
		Consumer<String> then = done;
		screen = null;
		back = null;
		done = null;
		Overlay.forgetPictures();
		if (returnTo != null) {
			Minecraft.getInstance().gui.setScreen(returnTo);
		}
		Director director = Director.active();
		if (director != null) {
			director.holdScreen(false);
		}
		if (path != null && then != null) {
			then.accept(path);
		}
	}
}

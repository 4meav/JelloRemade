package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Posters and preview strips, read off-thread and kept while a screen shows them. */
public final class Pictures {
	private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "Jello-StudioPictures");
		thread.setDaemon(true);
		return thread;
	});

	/** An empty list means "nothing there". */
	private final Map<Path, List<Ui6Texture>> loaded = new HashMap<>();
	private final Map<Path, Boolean> loading = new HashMap<>();

	/** The picture at {@code file}, or null while it loads and when there is none. */
	public @Nullable Ui6Texture get(Path file) {
		List<Ui6Texture> frames = this.frames(file, false);
		return frames.isEmpty() ? null : frames.get(0);
	}

	/** The 160 px wide frames of a preview strip; empty while it loads and when there is none. */
	List<Ui6Texture> strip(Path file) {
		return this.frames(file, true);
	}

	private List<Ui6Texture> frames(Path file, boolean strip) {
		List<Ui6Texture> have = this.loaded.get(file);
		if (have != null) {
			return have;
		}
		if (this.loading.putIfAbsent(file, true) == null) {
			LOADER.execute(() -> {
				List<BufferedImage> images = new ArrayList<>();
				if (Files.isRegularFile(file)) {
					try {
						BufferedImage image = ImageIO.read(file.toFile());
						if (image != null && strip) {
							for (int x = 0; x + 160 <= image.getWidth(); x += 160) {
								images.add(image.getSubimage(x, 0, 160, image.getHeight()));
							}
						} else if (image != null) {
							images.add(image);
						}
					} catch (IOException ignored) {
						// Shown as missing.
					}
				}
				Minecraft.getInstance().execute(() -> {
					if (this.loading.remove(file) == null) {
						return;
					}
					List<Ui6Texture> textures = new ArrayList<>();
					for (BufferedImage image : images) {
						textures.add(Ui6Texture.of("studio " + file.getFileName(), image));
					}
					this.loaded.put(file, textures);
				});
			});
		}
		return List.of();
	}

	void forget(Path file) {
		List<Ui6Texture> old = this.loaded.remove(file);
		if (old != null) {
			old.forEach(Ui6Texture::release);
		}
		this.loading.remove(file);
	}

	public void release() {
		this.loaded.values().forEach(list -> list.forEach(Ui6Texture::release));
		this.loaded.clear();
		this.loading.clear();
	}
}

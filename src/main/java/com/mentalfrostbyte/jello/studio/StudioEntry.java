package com.mentalfrostbyte.jello.studio;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.replay.ReplaysHolder;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.JelloButton;
import com.mentalfrostbyte.jello.studio.buffer.BufferHud;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.screen.EditorScreen;
import com.mentalfrostbyte.jello.studio.screen.LibraryScreen;
import com.mentalfrostbyte.jello.studio.screen.SettingsScreen;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import com.mentalfrostbyte.compat.HudCompat;
import com.mentalfrostbyte.compat.ScreenCompat;

/**
 * Where Jello Studio is entered: the save and open keys, the pause menu button, the instant replay's HUD, the Replays
 * screen (which Studio replaces) and the launcher's "Open in Studio" request. Either style; Jello Studio is part of the
 * client, so with no Jello mode running (No Addons) it stays out of the way.
 * <p>
 * The player can turn Studio off in Jello Settings ({@link BuiltInFeature#STUDIO}): then {@link #active()} is false, so the
 * keys do nothing (they stay bound), the pause button, the buffer pill, the Spotlight entries and the welcome step go,
 * the instant replay buffer is dropped, and the Replays screen is the old list again. Replays, projects and settings in
 * {@code jello/studio} stay.
 */
public final class StudioEntry {
	private static @Nullable KeyMapping save;
	private static @Nullable KeyMapping open;
	private static int ticks;

	private StudioEntry() {
	}

	/** True in a Jello mode (Jello or Jello Legit) with Studio on. */
	public static boolean active() {
		return Client.getInstance().clientMode.isJello() && BuiltInFeature.STUDIO.isEnabled();
	}

	public static void init() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sigma", "studio"));
		save = new KeyMapping("key.sigma.studio_save", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, category);
		open = new KeyMapping("key.sigma.studio_open", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category);
		KeyMappingHelper.registerKeyMapping(save);
		KeyMappingHelper.registerKeyMapping(open);
		BuiltInFeature.STUDIO.addListener(on -> {
			if (!on) {
				// What is buffered is dropped; what was saved stays in jello/studio.
				InstantReplay.clear();
				BufferHud.dismiss();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(StudioEntry::tick);
		HudCompat.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("sigma", "studio_buffer"),
				(graphics, deltaTracker) -> BufferHud.hud(graphics));
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (!active() || screen instanceof StudioScreen) {
				return;
			}
			ScreenCompat.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> BufferHud.overScreen(graphics));
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !BufferHud.click());
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu()) {
				// under the Screenshots button
				Screens.getWidgets(screen).add(new JelloButton(6, 30, 90, 20, Component.literal("Jello Studio"), b -> openLibrary()));
			}
		});
	}

	private static void tick(Minecraft mc) {
		InstantReplay.tick(mc);
		if (save == null || open == null) {
			return;
		}
		boolean saveClicked = false;
		while (save.consumeClick()) {
			saveClicked = true;
		}
		boolean openClicked = false;
		while (open.consumeClick()) {
			openClicked = true;
		}
		if (!active()) {
			return;
		}
		if (saveClicked) {
			saveReplay();
		}
		if (openClicked) {
			openLibrary();
		}
		// The launcher's "Open in Studio": taken once the game sits outside a world.
		if (++ticks % 20 == 0 && mc.level == null && mc.gui.screen() != null && mc.gui.overlay() == null
				&& !(mc.gui.screen() instanceof StudioScreen)) {
			takeOpenRequest();
		}
	}

	public static String saveKeyName() {
		if (save == null) {
			return "F8";
		}
		// The pill asks every frame: the text is worked out again only when the key's name or the language changed.
		Component message = save.getTranslatedKeyMessage();
		Language language = Language.getInstance();
		if (message != saveKeyMessage || language != saveKeyLanguage) {
			saveKeyText = message.getString();
			saveKeyMessage = message;
			saveKeyLanguage = language;
		}
		return saveKeyText;
	}

	private static @Nullable Component saveKeyMessage;
	private static @Nullable Language saveKeyLanguage;
	private static String saveKeyText = "";

	public static void setSaveKey(InputConstants.Key key) {
		if (save != null) {
			save.setKey(key);
			KeyMapping.resetMapping();
			Minecraft.getInstance().options.save();
		}
	}

	/** Writes the instant replay buffer out and tells the player. */
	public static void saveReplay() {
		if (InstantReplay.isSaving()) {
			return;
		}
		InstantReplay.save((saved, error) -> {
			BufferHud.show(saved, error);
			if (saved != null && StudioPrefs.get().openAfterSaving) {
				BufferHud.dismiss();
				editReplay(saved.file());
			}
		});
	}

	public static void openLibrary() {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new LibraryScreen(mc.gui.screen()));
	}

	public static void openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new SettingsScreen(mc.gui.screen()));
	}

	/** Makes a new project around a replay and opens the editor on it. */
	public static void editReplay(Path replay) {
		StudioProject project = StudioProject.fromReplay(replay);
		if (project == null) {
			BufferHud.show(null, JelloText.t("studio.entry.replayUnreadable", "The replay cannot be read"));
			return;
		}
		editProject(project);
	}

	public static void editProject(StudioProject project) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new EditorScreen(project, mc.gui.screen()));
	}

	/** Opens a library item: projects and replays go to the editor, finished videos to the player of the system. */
	public static void openItem(Library.Item item) {
		switch (item.kind) {
			case PROJECT -> {
				if (item.project != null) {
					editProject(item.project);
				}
			}
			case REPLAY, CLIP -> editReplay(item.file);
			case EXPORT -> com.mojang.blaze3d.Blaze3D.openPath(item.file);
		}
	}

	private static void takeOpenRequest() {
		Path request = StudioPaths.openRequest();
		if (!Files.isRegularFile(request)) {
			return;
		}
		try {
			JsonObject json = JsonParser.parseString(Files.readString(request, StandardCharsets.UTF_8)).getAsJsonObject();
			Files.delete(request);
			String id = Library.current(json.get("id").getAsString());
			for (Library.Item item : Library.scan()) {
				if (item.id.equals(id)) {
					openItem(item);
					return;
				}
			}
			openLibrary();
		} catch (IOException | RuntimeException e) {
			Client.logger.warn("Studio: cannot read the open request", e);
			try {
				Files.deleteIfExists(request);
			} catch (IOException ignored) {
				// Tried again in a second.
			}
		}
	}

	/** The Studio library shows where the Replays screen used to (the old list while Studio is off). */
	public static Screen swap(Screen screen) {
		if (screen instanceof ReplaysHolder && BuiltInFeature.STUDIO.isEnabled()) {
			return new LibraryScreen(Minecraft.getInstance().gui.screen());
		}
		return screen;
	}
}

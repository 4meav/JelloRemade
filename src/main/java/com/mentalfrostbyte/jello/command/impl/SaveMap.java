package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.EntityHitResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * {@code .save-map [scale]}: saves the held map (main hand, then off hand) or the map in the item frame under the
 * crosshair as a PNG in {@code jello/maps/}, named {@code map_<id>_<date>_<time>[_x<scale>].png}. {@code scale}
 * (1-8, default 1) enlarges each map pixel to a square, so 4 gives 512x512. Unexplored pixels are transparent. New
 * in the port (lane CMD).
 */
public class SaveMap extends SuggestingCommand {
	static final int SIZE = 128;
	static final int MAX_SCALE = 8;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	public SaveMap() {
		super("save-map", () -> JelloText.t("command.savemap.desc", "Save the held map as a PNG"), "savemap", "mapsave");
		this.registerSubCommands("scale");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 1) {
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		int scale = 1;
		if (args.length == 1) {
			String typed = args[0].getArguments();
			if (!typed.matches("\\d{1,2}") || Integer.parseInt(typed) < 1 || Integer.parseInt(typed) > MAX_SCALE) {
				throw new CommandException(JelloText.t("command.savemap.scale", "Scale must be a whole number from 1 to {0}", MAX_SCALE));
			}
			scale = Integer.parseInt(typed);
		}
		if (mc.level == null || mc.player == null) {
			throw new CommandException(JelloText.t("command.notInWorld", "You are not in a world"));
		}
		ItemStack map = target();
		MapId id = map.isEmpty() ? null : map.get(DataComponents.MAP_ID);
		if (id == null) {
			throw new CommandException(JelloText.t("command.savemap.hold", "Hold a filled map or look at one in an item frame"));
		}
		MapItemSavedData data = mc.level.getMapData(id);
		if (data == null) {
			throw new CommandException(JelloText.t("command.savemap.notReceived", "Map #{0} has not been received from the server yet; try again in a moment", id.id()));
		}

		Path file = directory().resolve(fileName(id.id(), LocalDateTime.now(), scale));
		try {
			write(toArgb(data.colors, scale, MapColor::getColorFromPackedId), SIZE * scale, file);
		} catch (IOException exception) {
			throw new CommandException(JelloText.t("command.savemap.failed", "Could not save the map: {0}", exception.getMessage()));
		}
		int size = SIZE * scale;
		executor.send(JelloText.t("command.savemap.saved", "Saved map #{0} ({1}x{1}) to §f{2}", id.id(), size, FabricLoader.getInstance().getGameDir().relativize(file)));
	}

	/** The held map (main hand, then off hand), else the map in the item frame under the crosshair; else empty. */
	static ItemStack target() {
		for (ItemStack held : List.of(mc.player.getMainHandItem(), mc.player.getOffhandItem())) {
			if (held.has(DataComponents.MAP_ID)) {
				return held;
			}
		}
		if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof ItemFrame frame && frame.getItem().has(DataComponents.MAP_ID)) {
			return frame.getItem();
		}
		return ItemStack.EMPTY;
	}

	static Path directory() {
		return JelloFolder.dir().resolve("maps");
	}

	/** {@code map_12_2026-12-11_14-05-09.png}, with {@code _x4} before the extension for scale 4. */
	static String fileName(int mapId, LocalDateTime time, int scale) {
		return "map_" + mapId + "_" + TIME.format(time) + (scale > 1 ? "_x" + scale : "") + ".png";
	}

	/**
	 * A map's 128x128 packed colours (row-major, {@code colors[x + z * 128]}) as ARGB pixels of a square image
	 * {@code 128 * scale} wide, each map pixel drawn as a {@code scale x scale} block.
	 */
	static int[] toArgb(byte[] colors, int scale, IntUnaryOperator packedToArgb) {
		int size = SIZE * scale;
		int[] pixels = new int[size * size];
		for (int z = 0; z < SIZE; z++) {
			for (int x = 0; x < SIZE; x++) {
				int argb = packedToArgb.applyAsInt(colors[x + z * SIZE] & 0xFF);
				for (int dz = 0; dz < scale; dz++) {
					int row = (z * scale + dz) * size + x * scale;
					for (int dx = 0; dx < scale; dx++) {
						pixels[row + dx] = argb;
					}
				}
			}
		}
		return pixels;
	}

	static void write(int[] argb, int size, Path file) throws IOException {
		BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, size, size, argb, 0, size);
		Files.createDirectories(file.toAbsolutePath().getParent());
		if (!ImageIO.write(image, "png", file.toFile())) {
			throw new IOException("no PNG writer");
		}
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		return previous.isEmpty() ? List.of("1", "2", "4", "8") : List.of();
	}
}

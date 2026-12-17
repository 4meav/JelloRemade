package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.macro.MacroException;
import com.mentalfrostbyte.jello.macro.MacroExecutor;
import com.mentalfrostbyte.jello.macro.MacroManager;
import com.mentalfrostbyte.jello.macro.MacroStep;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lane CMD: the testable parts of .macro, .save-map and the shared completion helpers. */
class CmdCommandsTest {
	@TempDir
	Path dir;

	@Test
	void rawAfterKeepsInnerSpacing() {
		assertEquals("/say  hi there", SuggestingCommand.rawAfter("macro line m /say  hi there", 3));
		assertEquals("", SuggestingCommand.rawAfter("macro line m", 3));
		assertEquals("x", SuggestingCommand.rawAfter("macro   line  m x", 3));
	}

	@Test
	void completionSplitsWords() {
		assertEquals(List.of(), SuggestingCommand.previousWords(""));
		assertEquals(List.of(), SuggestingCommand.previousWords("ad"));
		assertEquals(List.of("add"), SuggestingCommand.previousWords("add "));
		assertEquals(List.of("add", "m"), SuggestingCommand.previousWords("add  m f"));
		assertEquals(List.of("add", "ALT"), SuggestingCommand.complete("a", List.of("add", "line", "ALT")));
		assertEquals(List.of("add", "ALT"), SuggestingCommand.complete("x a", List.of("add", "line", "ALT")));
		assertEquals(List.of("add", "line"), SuggestingCommand.complete("x ", List.of("add", "line")));
	}

	@Test
	void macroKeysResolve() {
		assertEquals("key.keyboard.g", MacroCommand.macroKey("g"));
		assertEquals("key.keyboard.right.shift", MacroCommand.macroKey("right_shift"));
		assertEquals("key.mouse.middle", MacroCommand.macroKey("mouse_middle"));
		assertEquals("key.mouse.4", MacroCommand.macroKey("mouse_4"));
		assertNull(MacroCommand.macroKey("mouse_99"));
		assertNull(MacroCommand.macroKey("nosuchkey"));
	}

	private static final class Lines implements MacroExecutor {
		@Override
		public void execute(MacroStep step) throws MacroException {
		}

		@Override
		public void report(String message) {
		}
	}

	private static ChatCommandArguments[] args(String line) {
		return Arrays.stream(line.trim().split(" +")).map(ChatCommandArguments::new).toArray(ChatCommandArguments[]::new);
	}

	@Test
	void macroCommandEditsMacros() throws CommandException {
		MacroManager manager = new MacroManager(this.dir.resolve("macros.json"), new Lines());
		MacroCommand command = new MacroCommand(() -> manager);
		List<String> out = new ArrayList<>();

		command.run("macro add home h", args("add home h"), out::add);
		assertEquals("key.keyboard.h", manager.find("home").key());
		command.run("macro line home /home  base", args("line home /home  base"), out::add);
		command.run("macro line home wait 300", args("line home wait 300"), out::add);
		assertEquals(List.of("/home  base", "wait 300"), manager.find("home").steps().stream().map(MacroStep::text).toList());
		assertThrows(CommandException.class, () -> command.run("macro line home wait x", args("line home wait x"), out::add));
		assertThrows(CommandException.class, () -> command.run("macro bogus", args("bogus"), out::add));
		assertThrows(CommandException.class, () -> command.run("macro", new ChatCommandArguments[0], out::add));

		out.clear();
		command.run("macro add home nosuchkey", args("add home nosuchkey"), out::add);
		assertTrue(out.getFirst().startsWith("Key \"nosuchkey\" not found"));

		out.clear();
		command.run("macro list", args("list"), out::add);
		assertEquals(List.of("Macros : (1)", "§fhome§7 [h] 2 lines", "  §81.§7 /home  base", "  §82.§7 wait 300"), out);

		command.run("macro delline home 1", args("delline home 1"), out::add);
		assertEquals(1, manager.find("home").steps().size());
		command.run("macro remove home", args("remove home"), out::add);
		assertNull(manager.find("home"));
	}

	@Test
	void macroSuggestions() {
		MacroManager manager = new MacroManager(this.dir.resolve("macros.json"), new Lines());
		manager.put("alpha", null);
		manager.addLine("alpha", "a");
		manager.addLine("alpha", "b");
		MacroCommand command = new MacroCommand(() -> manager);
		assertEquals(MacroCommand.SUBCOMMANDS, command.suggestions(List.of()));
		assertEquals(List.of("alpha"), command.suggestions(List.of("run")));
		assertEquals(List.of("1", "2"), command.suggestions(List.of("delline", "alpha")));
		assertTrue(command.suggestions(List.of("add", "x")).contains("right_shift"));
		assertEquals(List.of(), command.suggestions(List.of("add")));
	}

	@Test
	void mapPixelsScaleAndSave() throws Exception {
		byte[] colors = new byte[SaveMap.SIZE * SaveMap.SIZE];
		colors[0] = 5;
		colors[1 + 2 * SaveMap.SIZE] = 9;
		int[] pixels = SaveMap.toArgb(colors, 2, packed -> packed == 0 ? 0 : 0xFF000000 | packed);
		int size = SaveMap.SIZE * 2;
		assertEquals(size * size, pixels.length);
		assertEquals(0xFF000005, pixels[0]);
		assertEquals(0xFF000005, pixels[1 + size]);
		assertEquals(0, pixels[2]);
		// Map pixel (1, 2) covers image pixels x 2-3, y 4-5.
		assertEquals(0xFF000009, pixels[2 + 4 * size]);
		assertEquals(0xFF000009, pixels[3 + 5 * size]);

		Path file = this.dir.resolve("maps").resolve("m.png");
		SaveMap.write(pixels, size, file);
		BufferedImage read = ImageIO.read(file.toFile());
		assertEquals(size, read.getWidth());
		assertEquals(0xFF000009, read.getRGB(3, 5));
		assertEquals(0, read.getRGB(2, 0) >>> 24, "unexplored pixels stay transparent");
	}

	@Test
	void mapFileNames() {
		LocalDateTime time = LocalDateTime.of(2026, 12, 11, 14, 5, 9);
		assertEquals("map_12_2026-12-11_14-05-09.png", SaveMap.fileName(12, time, 1));
		assertEquals("map_0_2026-12-11_14-05-09_x4.png", SaveMap.fileName(0, time, 4));
	}

	@Test
	void serverInfoFormatting() {
		assertEquals("1.8.x (protocol 47) via ViaFabricPlus", ServerInfo.describe("1.8.x", 47, "ViaFabricPlus"));
		assertEquals("3 online", ServerInfo.players(3, null));
	}
}

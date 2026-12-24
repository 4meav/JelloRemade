package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.schematic.Repeat;
import com.mentalfrostbyte.jello.schematic.SchematicChange;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchematicsTest {
	private static final List<String> FILES = List.of("castle.schem", "builds/House.litematic", "builds/house.nbt", "tower.schematic");

	@Test
	void completesSubcommands() {
		assertEquals(new Schematics.Completion(0, List.of("list", "load", "layers")), Schematics.complete("l", FILES));
		assertEquals(Schematics.SUBCOMMANDS, Schematics.complete("", FILES).candidates());
	}

	@Test
	void completesFilePathsByPathOrName() {
		assertEquals(new Schematics.Completion(5, List.of("builds/House.litematic", "builds/house.nbt")), Schematics.complete("load b", FILES));
		assertEquals(List.of("builds/House.litematic", "builds/house.nbt"), Schematics.complete("load hou", FILES).candidates());
		assertEquals(FILES, Schematics.complete("load ", FILES).candidates());
	}

	@Test
	void completesFixedOptionsForOneWordOnly() {
		assertEquals(new Schematics.Completion(7, List.of("90")), Schematics.complete("rotate 9", FILES));
		assertEquals(List.of("lr"), Schematics.complete("mirror L", FILES).candidates());
		assertEquals(List.of(), Schematics.complete("origin 1 2", FILES).candidates());
		assertEquals(List.of(), Schematics.complete("build x", FILES).candidates());
	}

	@Test
	void readsSwaps() throws CommandException {
		assertEquals(SchematicChange.swap("oak", "spruce", false), Schematics.swap("oak spruce"));
		assertEquals(SchematicChange.swap("oak planks", "stone bricks", true), Schematics.swap("Oak planks to  stone bricks all"));
		assertEquals(SchematicChange.of(SchematicChange.Kind.CLEAR_SWAPS), Schematics.swap("clear"));
		assertThrows(CommandException.class, () -> Schematics.swap("oak"));
		assertThrows(CommandException.class, () -> Schematics.swap(""));
	}

	@Test
	void readsRepeats() throws CommandException {
		assertEquals(SchematicChange.repeat(Repeat.row(Direction.EAST, 5, 2)), Schematics.repeat("5 east 2"));
		assertEquals(SchematicChange.repeat(new Repeat(Direction.EAST, 3, 1, Direction.SOUTH, 2, 0)), Schematics.repeat("3 east 1 2 south"));
		assertEquals(SchematicChange.of(SchematicChange.Kind.REPEAT_OFF), Schematics.repeat("off"));
		assertEquals(SchematicChange.repeat(Repeat.row(Direction.EAST, 5, 2).mirrored(true)), Schematics.repeat("5 east 2 mirror"));
		assertEquals(SchematicChange.repeat(Repeat.row(Direction.NORTH, 5, 0).mirrored(true)), Schematics.repeat("5 north MIRROR"));
		assertEquals(SchematicChange.repeat(new Repeat(Direction.UP, 3, 1, Direction.SOUTH, 2, 0, true)), Schematics.repeat("3 up 1 2 south mirror"));
		for (String wrong : List.of("", "5", "5 left", "500 east", "0 east", "50 east 3 south", "2 east 999", "2 east 2 west", "3 up mirror", "mirror", "3 mirror east")) {
			assertThrows(CommandException.class, () -> Schematics.repeat(wrong), wrong);
		}
	}

	@Test
	void resolvesTypedFileNames() throws CommandException {
		assertEquals("castle.schem", Schematics.resolve("castle", FILES));
		assertEquals("castle.schem", Schematics.resolve("CASTLE.schem", FILES));
		assertEquals("tower.schematic", Schematics.resolve("tower", FILES));
		assertEquals("builds/house.nbt", Schematics.resolve("builds/house.nbt", FILES));
		assertThrows(CommandException.class, () -> Schematics.resolve("house", FILES));
		assertThrows(CommandException.class, () -> Schematics.resolve("missing", FILES));
	}
}

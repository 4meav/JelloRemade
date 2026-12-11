package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.managers.util.command.CommandException;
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
	void resolvesTypedFileNames() throws CommandException {
		assertEquals("castle.schem", Schematics.resolve("castle", FILES));
		assertEquals("castle.schem", Schematics.resolve("CASTLE.schem", FILES));
		assertEquals("tower.schematic", Schematics.resolve("tower", FILES));
		assertEquals("builds/house.nbt", Schematics.resolve("builds/house.nbt", FILES));
		assertThrows(CommandException.class, () -> Schematics.resolve("house", FILES));
		assertThrows(CommandException.class, () -> Schematics.resolve("missing", FILES));
	}
}

package com.mentalfrostbyte.jello.macro;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MacroStepTest {
	@Test
	void linesParseByKind() {
		assertEquals(new MacroStep.Wait(500), MacroStep.parse("wait 500"));
		assertEquals(new MacroStep.Wait(250), MacroStep.parse("  WAIT 250ms "));
		assertEquals(new MacroStep.Wait(0), MacroStep.parse("wait 0"));
		assertEquals(new MacroStep.SigmaCommand(".t fly"), MacroStep.parse(".t fly"));
		assertEquals(new MacroStep.SigmaCommand("..hello"), MacroStep.parse("..hello"));
		MacroStep.ServerCommand home = assertInstanceOf(MacroStep.ServerCommand.class, MacroStep.parse("/home base"));
		assertEquals("home base", home.command());
		assertEquals(new MacroStep.Chat("hello  there"), MacroStep.parse(" hello  there "));
		// "waiting" is chat, not a wait.
		assertEquals(new MacroStep.Chat("waiting for you"), MacroStep.parse("waiting for you"));
	}

	@Test
	void textRoundTrips() {
		for (String line : new String[]{"wait 500", ".t fly", "/home", "gg"}) {
			assertEquals(line, MacroStep.parse(line).text());
			assertEquals(MacroStep.parse(line), MacroStep.parse(MacroStep.parse(line).text()));
		}
	}

	@Test
	void invalidLinesAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse(""));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("   "));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("wait"));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("wait soon"));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("wait -5"));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("wait " + (MacroStep.MAX_WAIT_MS + 1)));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("/"));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("/ home"));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("."));
		assertThrows(IllegalArgumentException.class, () -> MacroStep.parse("x".repeat(MacroStep.MAX_LENGTH + 1)));
	}
}

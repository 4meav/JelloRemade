package com.mentalfrostbyte.jello.macro;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MacroManagerTest {
	@TempDir
	Path dir;

	/** Records executed lines; a line "fail" throws. */
	private static final class Recorder implements MacroExecutor {
		final List<String> executed = new ArrayList<>();
		final List<String> reports = new ArrayList<>();
		MacroManager manager;

		@Override
		public void execute(MacroStep step) throws MacroException {
			if (step.text().equals("fail")) {
				throw new MacroException("boom");
			}
			this.executed.add(step.text());
			if (step.text().startsWith(".macro run ") && this.manager != null) {
				this.manager.run(step.text().substring(".macro run ".length()));
			}
		}

		@Override
		public void report(String message) {
			this.reports.add(message);
		}
	}

	private MacroManager manager(Recorder recorder) {
		MacroManager manager = new MacroManager(this.dir.resolve("macros.json"), recorder);
		recorder.manager = manager;
		return manager;
	}

	@Test
	void savesAndLoadsMacros() throws Exception {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		assertTrue(manager.put("home", "key.keyboard.h"));
		manager.addLine("home", "/home");
		manager.addLine("home", "wait 500");
		manager.addLine("home", ".t fly");
		assertTrue(manager.put("Greet", null));
		manager.addLine("greet", "hello  everyone");

		String json = Files.readString(this.dir.resolve("macros.json"));
		assertEquals("key.keyboard.h", JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("macros").get(0)
				.getAsJsonObject().get("key").getAsString());

		MacroManager loaded = this.manager(new Recorder());
		loaded.load();
		assertEquals(2, loaded.macros().size());
		Macro home = loaded.find("HOME");
		assertEquals("home", home.name());
		assertEquals("key.keyboard.h", home.key());
		assertEquals(List.of("/home", "wait 500", ".t fly"), home.steps().stream().map(MacroStep::text).toList());
		Macro greet = loaded.find("greet");
		assertEquals("Greet", greet.name());
		assertNull(greet.key());
		assertEquals("hello  everyone", greet.steps().getFirst().text());
	}

	@Test
	void loadSkipsBadEntriesAndLines() throws Exception {
		Files.writeString(this.dir.resolve("macros.json"), """
				{"macros": [
				  {"name": "ok", "key": "key.keyboard.g", "lines": ["/spawn", "wait nope", "", "gg"]},
				  {"name": "bad name!", "lines": ["hi"]},
				  {"name": "OK", "lines": ["duplicate"]},
				  "not an object"
				]}""");
		MacroManager manager = this.manager(new Recorder());
		manager.load();
		assertEquals(1, manager.macros().size());
		assertEquals(List.of("/spawn", "gg"), manager.find("ok").steps().stream().map(MacroStep::text).toList());
	}

	@Test
	void missingFileMeansNoMacros() {
		MacroManager manager = this.manager(new Recorder());
		manager.load();
		assertTrue(manager.macros().isEmpty());
	}

	@Test
	void putRebindsAndKeepsLines() {
		MacroManager manager = this.manager(new Recorder());
		manager.put("m", "key.keyboard.g");
		manager.addLine("m", "hi");
		assertFalse(manager.put("M", "key.keyboard.j"));
		assertEquals("key.keyboard.j", manager.find("m").key());
		assertEquals(1, manager.find("m").steps().size());
		assertThrows(IllegalArgumentException.class, () -> manager.put("has space", null));
		assertThrows(IllegalArgumentException.class, () -> manager.addLine("nope", "hi"));
		assertThrows(IllegalArgumentException.class, () -> manager.addLine("m", "wait x"));
	}

	@Test
	void removeLineAndMacro() {
		MacroManager manager = this.manager(new Recorder());
		manager.put("m", null);
		manager.addLine("m", "a");
		manager.addLine("m", "b");
		assertEquals("a", manager.removeLine("m", 1).text());
		assertEquals(List.of("b"), manager.find("m").steps().stream().map(MacroStep::text).toList());
		assertThrows(IllegalArgumentException.class, () -> manager.removeLine("m", 2));
		assertThrows(IllegalArgumentException.class, () -> manager.removeLine("m", 0));
		assertTrue(manager.remove("M"));
		assertFalse(manager.remove("m"));
		assertNull(manager.find("m"));
	}

	@Test
	void runsLinesInOrderWithWaits() {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		manager.put("m", null);
		for (String line : new String[]{"a", "b", "wait 100", "c", "wait 0", "d", "wait 50", "e"}) {
			manager.addLine("m", line);
		}
		assertTrue(manager.run("m"));
		assertFalse(manager.run("m"), "a running macro is not started twice");
		manager.tick(1000);
		assertEquals(List.of("a", "b"), recorder.executed);
		manager.tick(1099);
		assertEquals(List.of("a", "b"), recorder.executed);
		manager.tick(1100);
		assertEquals(List.of("a", "b", "c", "d"), recorder.executed);
		assertTrue(manager.isRunning("m"));
		manager.tick(1150);
		assertEquals(List.of("a", "b", "c", "d", "e"), recorder.executed);
		assertFalse(manager.isRunning("m"));
		assertTrue(manager.run("m"), "can run again once finished");
	}

	@Test
	void keyPressRunsBoundMacros() {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		manager.put("one", "key.keyboard.g");
		manager.addLine("one", "1");
		manager.put("two", "key.keyboard.g");
		manager.addLine("two", "2");
		manager.put("other", "key.keyboard.h");
		manager.addLine("other", "3");
		manager.put("empty", "key.keyboard.g");
		manager.press("key.keyboard.g");
		assertEquals(List.of("one", "two"), manager.runningNames());
		manager.tick(0);
		assertEquals(List.of("1", "2"), recorder.executed);
	}

	@Test
	void failingStepStopsTheRunWithAReport() {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		manager.put("m", null);
		manager.addLine("m", "a");
		manager.addLine("m", "fail");
		manager.addLine("m", "b");
		manager.run("m");
		manager.tick(0);
		assertEquals(List.of("a"), recorder.executed);
		assertEquals(List.of("Macro m stopped: boom"), recorder.reports);
		assertFalse(manager.isRunning("m"));
	}

	@Test
	void macroRunningItselfStopsThere() {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		manager.put("loop", null);
		manager.addLine("loop", "x");
		manager.addLine("loop", ".macro run loop");
		manager.run("loop");
		manager.tick(0);
		manager.tick(1);
		assertEquals(List.of("x", ".macro run loop"), recorder.executed);
		assertFalse(manager.isRunning("loop"));
	}

	@Test
	void stopEndsRuns() {
		Recorder recorder = new Recorder();
		MacroManager manager = this.manager(recorder);
		manager.put("m", null);
		manager.addLine("m", "wait 1000");
		manager.addLine("m", "late");
		manager.run("m");
		manager.tick(0);
		assertEquals(1, manager.stop(null));
		manager.tick(5000);
		assertTrue(recorder.executed.isEmpty());
		assertThrows(IllegalArgumentException.class, () -> {
			manager.put("e", null);
			manager.run("e");
		}, "a macro without lines cannot run");
	}
}

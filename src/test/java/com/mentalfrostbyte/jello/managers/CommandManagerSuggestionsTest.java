package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.command.impl.Baritone;
import com.mentalfrostbyte.jello.command.impl.Help;
import com.mentalfrostbyte.jello.command.impl.Toggle;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The chat box's {@code .command} completion: ranges are positions in the whole line, the {@code .} included. */
class CommandManagerSuggestionsTest {
	private final CommandManager manager = new CommandManager();

	@AfterEach
	void uninstallPathing() {
		PathingService.install(null);
	}

	@Test
	void completesCommandNamesAfterTheDot() {
		this.manager.register(new Toggle());
		this.manager.register(new Help());

		Suggestions suggestions = this.suggest(".to");
		assertEquals(List.of("toggle"), texts(suggestions));
		assertEquals(1, suggestions.getRange().getStart());
		assertEquals(3, suggestions.getRange().getEnd());
	}

	@Test
	void baritoneCompletesTheLastWordFromPathing() {
		PathingService.install(stubPathing(partial -> partial.equals("goto 1") ? List.of("100", "128") : List.of()));
		this.manager.register(new Baritone());

		Suggestions suggestions = this.suggest(".b goto 1");
		assertEquals(List.of("100", "128"), texts(suggestions));
		assertEquals(".b goto ".length(), suggestions.getRange().getStart());
	}

	private Suggestions suggest(String line) {
		return this.manager.getSuggestions(this.manager.parse(line), line.length()).join();
	}

	private static List<String> texts(Suggestions suggestions) {
		return suggestions.getList().stream().map(Suggestion::getText).toList();
	}

	/** A PathingService whose tabComplete answers from {@code completions}; every other method returns its default. */
	private static PathingService stubPathing(java.util.function.Function<String, List<String>> completions) {
		return (PathingService) Proxy.newProxyInstance(PathingService.class.getClassLoader(), new Class<?>[]{PathingService.class},
				(proxy, method, args) -> switch (method.getName()) {
					case "tabComplete" -> completions.apply((String) args[0]);
					case "isAvailable" -> true;
					default -> method.getReturnType() == boolean.class ? false : null;
				});
	}
}

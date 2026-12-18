package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * A {@link Command} with word-by-word tab completion (lane CMD): the default tree (no arguments, or one greedy string
 * forwarded to {@code run}) plus a suggestion provider that completes the word under the cursor from
 * {@link #suggestions(List)}. Arguments are still parsed in {@code run}, so errors keep Sigma's chat style.
 */
abstract class SuggestingCommand extends Command {
	SuggestingCommand(String name, String desc, String... alias) {
		super(name, desc, alias);
	}

	SuggestingCommand(String name, Supplier<String> desc, String... alias) {
		super(name, desc, alias);
	}

	/**
	 * Candidates for the word being typed, given the complete words before it (empty for the first word). Filtering by
	 * what is already typed is done by the caller.
	 */
	protected abstract List<String> suggestions(List<String> previous);

	@Override
	public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
		return root
				.executes(ctx -> this.execute(ctx, ""))
				.then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("args", StringArgumentType.greedyString())
						.suggests((ctx, builder) -> this.suggest(builder))
						.executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "args"))));
	}

	private CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder) {
		String typed = builder.getRemaining();
		int lastSpace = typed.lastIndexOf(' ');
		SuggestionsBuilder word = builder.createOffset(builder.getStart() + lastSpace + 1);
		complete(typed, this.suggestions(previousWords(typed))).forEach(word::suggest);
		return word.buildFuture();
	}

	/** The complete words of {@code typed} (everything before the last space). */
	static List<String> previousWords(String typed) {
		int lastSpace = typed.lastIndexOf(' ');
		String before = lastSpace < 0 ? "" : typed.substring(0, lastSpace).strip();
		return before.isEmpty() ? List.of() : Arrays.asList(before.split(" +"));
	}

	/** The {@code candidates} that start with the word being typed in {@code typed}, ignoring case. */
	static List<String> complete(String typed, List<String> candidates) {
		String partial = typed.substring(typed.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT);
		List<String> matches = new ArrayList<>();
		for (String candidate : candidates) {
			if (candidate.toLowerCase(Locale.ROOT).startsWith(partial)) {
				matches.add(candidate);
			}
		}
		return matches;
	}

	/**
	 * {@code input} after its first {@code words} space-separated words, exactly as typed (inner spaces kept); empty if
	 * there is nothing after them.
	 */
	static String rawAfter(String input, int words) {
		int i = 0;
		int length = input.length();
		for (int word = 0; word < words; word++) {
			while (i < length && input.charAt(i) == ' ') {
				i++;
			}
			while (i < length && input.charAt(i) != ' ') {
				i++;
			}
		}
		return i < length ? input.substring(i + 1).strip() : "";
	}

	/** The names of the other players loaded in the world. */
	static List<String> loadedPlayerNames() {
		List<String> names = new ArrayList<>();
		if (mc.level != null) {
			for (AbstractClientPlayer player : mc.level.players()) {
				if (player != mc.player) {
					names.add(player.getGameProfile().name());
				}
			}
		}
		return names;
	}

	/** A loaded player other than you, by name ignoring case; null if there is none. */
	static @Nullable Player findLoadedPlayer(String name) {
		if (mc.level == null) {
			return null;
		}
		for (AbstractClientPlayer player : mc.level.players()) {
			if (player != mc.player && player.getGameProfile().name().equalsIgnoreCase(name)) {
				return player;
			}
		}
		return null;
	}
}

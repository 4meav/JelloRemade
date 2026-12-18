package com.mentalfrostbyte.mixin.commands;

import com.mojang.brigadier.ParseResults;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.suggestions.SuggestionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lane D: wraps Sigma's parse in the chat box's parse type (26.4 keeps a {@code SuggestionBox.Result}, not the bare
 * {@code ParseResults}), for {@link CommandSuggestionsMixin}. {@code Result} is an inner class, so its constructor
 * takes the owning box first; the box is only used by {@code computeSuggestions}, which the mixin never calls.
 */
@Mixin(SuggestionBox.Result.class)
public interface SuggestionBoxResultInvoker {
	@Invoker("<init>")
	static SuggestionBox.Result sigmaD$create(SuggestionBox box, ParseResults<SuggestionContext> parse) {
		throw new AssertionError();
	}
}

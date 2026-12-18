package com.mentalfrostbyte.mixin.commands;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.suggestions.SuggestionContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;

/**
 * Lane D: the chat box completes {@code .command} lines from Sigma's command tree ({@link CommandManager}), so
 * {@code .b} completes from Baritone and {@code .to} completes to {@code .toggle}. Vanilla treats those lines as chat
 * and only offers player names.
 * <p>Runs after vanilla's {@code updateCommandInfo} has dropped a stale parse and cleared the old suggestions and
 * usage, then does what vanilla does for a {@code /} line with Sigma's dispatcher. Sigma's parse goes into the
 * vanilla {@code currentParse} field: the chat box only reads its reader, ranges, exceptions and nodes from it
 * (colouring, usage line, error line), none of which touch the command source. Since 26.4 that field holds a
 * {@code SuggestionBox.Result}, so the parse is wrapped in one ({@link SuggestionBoxResultInvoker}).
 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
	@Shadow
	@Final
	private EditBox input;
	@Shadow
	@Final
	private boolean commandsOnly;
	@Shadow
	private SuggestionBox.Result currentParse;
	@Shadow
	private CompletableFuture<Suggestions> pendingSuggestions;
	@Shadow
	private CommandSuggestions.SuggestionsList suggestions;
	@Shadow
	private boolean currentParseIsCommand;
	@Shadow
	private boolean currentParseIsMessage;
	@Shadow
	private boolean keepSuggestions;

	@Shadow
	private void updateUsageInfo(ParseResults<? extends SuggestionContext> parse, Suggestions suggestions) {
		throw new AssertionError();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Ljava/util/List;clear()V", shift = At.Shift.AFTER), cancellable = true)
	private void sigmaD$completeSigmaCommands(CallbackInfo ci) {
		CommandManager commands = Client.getInstance().commandManager;
		String line = this.input.getValue();
		if (this.commandsOnly || commands == null || !CommandManager.isCommandLine(line)) {
			return;
		}
		ci.cancel();

		if (this.currentParse == null) {
			this.currentParse = SuggestionBoxResultInvoker.sigmaD$create(SuggestionBox.EMPTY, (ParseResults) commands.parse(line));
		}
		// Sigma runs the line itself: the server's "commands/messages not allowed" checks do not apply to it.
		this.currentParseIsCommand = false;
		this.currentParseIsMessage = false;

		int cursor = this.input.getCursorPosition();
		if (cursor >= CommandManager.CHAT_COMMAND_CHAR.length() && (this.suggestions == null || !this.keepSuggestions)) {
			ParseResults parse = this.currentParse.parseResults();
			this.pendingSuggestions = commands.getSuggestions((ParseResults<SigmaCommandSource>) parse, cursor);
			this.pendingSuggestions.thenAccept(result -> {
				if (this.pendingSuggestions.isDone() && this.currentParse != null) {
					this.updateUsageInfo(this.currentParse.parseResults(), result);
				}
			});
		}
	}
}

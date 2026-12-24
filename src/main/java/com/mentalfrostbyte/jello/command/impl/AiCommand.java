package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * {@code .ai}: Jello AI in chat (boards 14 and 27). {@code .ai} alone opens the Hub; anything after it goes to Jello AI's
 * own grammar ({@link JelloAi#execute}: goto, mine, area, farm, follow, explore, pause, resume, stop, queue, engine, "then"),
 * which replies in chat. Suggestions are whole lines from {@link JelloAi#complete}, with a word of help on the hovered
 * one. {@code .b} still reaches Baritone's own console.
 */
public class AiCommand extends Command {
    public AiCommand() {
        super("ai", () -> JelloText.t("command.ai.about", "Jello AI: go somewhere, mine, farm, clear an area, follow"), "jelloai");
        this.registerSubCommands("goto", "mine", "area", "farm", "follow", "explore", "design", "pause", "resume", "stop", "queue", "engine", "report");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (args.length == 0) {
            CommandManager.runRunnable(AiScreens::openHub);
            return;
        }

        JelloAi ai = JelloAi.get();
        if (!ai.available()) {
            throw new CommandException(AiWords.t("ai.cmd.unavailable", "Jello AI is not running in this game."));
        }

        // Jello AI says what it did, or why it did not understand, in chat itself
        ai.execute(SuggestingCommand.rawAfter(message.startsWith(CommandManager.CHAT_COMMAND_CHAR)
                ? message.substring(CommandManager.CHAT_COMMAND_CHAR.length()) : message, 1));
    }

    @Override
    public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
        return root
                .executes(ctx -> this.execute(ctx, ""))
                .then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggest(builder))
                        .executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "args"))));
    }

    /**
     * Jello AI's completions as whole lines from the start of the chat box, as board 27 lists them; the engine may answer
     * with whole lines or with the word being typed.
     */
    private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        String head = typed.substring(0, typed.lastIndexOf(' ') + 1);
        String prefix = builder.getInput().substring(0, builder.getStart());
        SuggestionsBuilder line = builder.createOffset(0);
        Set<String> seen = new LinkedHashSet<>();
        for (String completion : JelloAi.get().complete(typed)) {
            String whole = !head.isEmpty() && completion.startsWith(head) || completion.contains(" ") ? completion : head + completion;
            if (seen.add(whole)) {
                String last = whole.substring(whole.lastIndexOf(' ') + 1);
                String help = farmHelp(whole);
                if (help != null) { // a whole farm line: what it does (board f08)
                    line.suggest(prefix + whole, new LiteralMessage(help));
                    continue;
                }

                help = help(last);
                if (help != null) {
                    line.suggest(prefix + whole, new LiteralMessage(last + " · " + help));
                } else {
                    line.suggest(prefix + whole);
                }
            }
        }

        return line.buildFuture();
    }

    /** What a suggested farm line does ("farm here 32"), or null. */
    static @Nullable String farmHelp(String line) {
        String farm = line.substring(line.lastIndexOf(" then ") < 0 ? 0 : line.lastIndexOf(" then ") + 6).toLowerCase(Locale.ROOT);
        return switch (farm) {
            case "farm" -> AiWords.t("ai.cmd.help.farm", "all crops, {0} blocks around you", AiGrammar.FARM_RADIUS);
            case "farm here 32" -> AiWords.t("ai.cmd.help.farm_here", "around you, {0} blocks each way", 32);
            case "farm wheat carrots" -> AiWords.t("ai.cmd.help.farm_crops", "only these crops");
            case "farm keep" -> AiWords.t("ai.cmd.help.farm_keep", "keep farming as crops grow");
            default -> farm.startsWith("farm box ") ? AiWords.t("ai.cmd.help.farm_box", "a box, by two corners (X Z)") : null;
        };
    }

    /** A word of help for the grammar's own words; null for the rest (names, numbers). */
    static @Nullable String help(String word) {
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "goto" -> AiWords.t("ai.cmd.help.goto", "a place, “x z”, “x y z” or “here”");
            case "mine" -> AiWords.t("ai.cmd.help.mine", "blocks, how many, and nearest · branch · strip · tunnel");
            case "area" -> AiWords.t("ai.cmd.help.area", "two corners, or “sel” for the Atlas box");
            case "keep" -> AiWords.t("ai.cmd.help.farm_keep", "keep farming as crops grow");
            case "bonemeal" -> AiWords.t("ai.cmd.help.farm_bone_meal", "uses bone meal on young crops");
            case "nochest" -> AiWords.t("ai.cmd.help.farm_no_chest", "stops when your inventory is full");
            case "follow" -> AiWords.t("ai.cmd.help.follow", "a player, or “mob zombie”");
            case "explore" -> AiWords.t("ai.cmd.help.explore", "a direction, or nothing for outward");
            case "design" -> AiWords.t("ai.cmd.help.design", "a building from words, as a preview first");
            case "queue" -> AiWords.t("ai.cmd.help.queue", "list · next · clear");
            case "engine" -> AiWords.t("ai.cmd.help.engine", "auto · jello · baritone");
            case "report" -> AiWords.t("ai.cmd.help.report", "what the last job did · list · away · delete · discord");
            case "then" -> AiWords.t("ai.cmd.help.then", "queues the next job");
            case "branch" -> AiWords.t("ai.cmd.help.branch",
                    "a main tunnel with side branches every 3 blocks. Add then goto Home to queue the trip back.");
            case "strip" -> AiWords.t("ai.cmd.help.strip", "parallel tunnels across the layer");
            case "tunnel" -> AiWords.t("ai.cmd.help.tunnel", "one straight tunnel");
            case "nearest" -> AiWords.t("ai.cmd.help.nearest", "the nearest ones Jello AI knows of first");
            default -> null;
        };
    }
}

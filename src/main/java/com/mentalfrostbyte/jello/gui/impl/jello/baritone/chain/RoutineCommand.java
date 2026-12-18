package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code .routine} (alias {@code .chain}): runs saved chains.
 * <pre>
 * .routine list
 * .routine run &lt;name&gt;
 * .routine stop
 * .routine open [name]     the chain builder, with a routine loaded
 * .routine arm &lt;name&gt;      a routine with a trigger runs on its own
 * .routine disarm &lt;name&gt;
 * .routine remove &lt;name&gt;
 * </pre>
 */
public class RoutineCommand extends Command {
    private static final List<String> SUBCOMMANDS = List.of("list", "run", "stop", "open", "arm", "disarm", "remove");

    public RoutineCommand() {
        super("routine", "Run saved Baritone chains", "chain", "routines");
        this.registerSubCommands("list/run/stop/open/arm/disarm/remove", "name");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        String sub = args.length == 0 ? "list" : args[0].getArguments().toLowerCase(Locale.ROOT);
        String name = joinFrom(args, 1);
        switch (sub) {
            case "list" -> {
                List<Routines.Routine> routines = Routines.all();
                if (routines.isEmpty()) {
                    executor.send(JelloText.t("pathing.screen.chain.cmd.noRoutines", "No routines yet. Save one from the chain builder (.routine open)."));
                    return;
                }
                executor.send(JelloText.t("pathing.screen.chain.cmd.routinesCount", "Routines ({0}):", routines.size()));
                for (Routines.Routine routine : routines) {
                    executor.send("§f" + routine.name() + (routine.live() ? " §a" + JelloText.t("pathing.screen.chain.cmd.armedTag", "(armed)") : "") + "§7: " + routine.sentence());
                }
            }
            case "run" -> {
                Routines.Routine routine = this.need(name);
                String problem = ChainRunner.get().run(routine.name(), routine.steps());
                executor.send(problem == null ? JelloText.t("pathing.screen.chain.cmd.running", "Running {0}: {1}", routine.name(), routine.sentence())
                        : JelloText.t("pathing.screen.chain.cmd.cantRun", "Can't run {0}: {1}", routine.name(), problem));
            }
            case "stop" -> {
                if (ChainRunner.get().isRunning()) {
                    ChainRunner.get().cancel(JelloText.t("pathing.screen.chain.stopped", "Stopped"), true);
                    executor.send(JelloText.t("pathing.screen.chain.cmd.stoppedChain", "Stopped the chain"));
                } else {
                    executor.send(JelloText.t("pathing.screen.chain.cmd.noChain", "No chain is running"));
                }
            }
            case "open" -> {
                Routines.Routine routine = name.isEmpty() ? null : this.need(name);
                // after the chat screen closes
                Minecraft.getInstance().execute(() -> {
                    if (routine != null) {
                        ChainScreen.openRoutine(routine);
                    } else {
                        ChainScreen.open(false);
                    }
                });
            }
            case "arm", "disarm" -> {
                Routines.Routine routine = this.need(name);
                if (routine.trigger().manual()) {
                    throw new CommandException(JelloText.t("pathing.screen.chain.cmd.noTrigger", "{0} has no trigger. Pick When in the chain builder (.routine open {0})", routine.name()));
                }
                boolean arm = sub.equals("arm");
                Chains.setArmed(routine, arm);
                executor.send(arm ? JelloText.t("pathing.screen.chain.cmd.armed", "Armed {0}: {1}, it runs on its own", routine.name(), routine.trigger().phrase().toLowerCase(Locale.ROOT))
                        : JelloText.t("pathing.screen.chain.cmd.disarmed", "{0} is off: it runs only when you start it", routine.name()));
            }
            case "remove", "delete" -> {
                Routines.Routine routine = this.need(name);
                Routines.remove(routine.name());
                executor.send(JelloText.t("pathing.screen.chain.cmd.removed", "Removed {0}", routine.name()));
            }
            default -> throw new CommandException(JelloText.t("pathing.screen.chain.cmd.unknownOption", "Unknown option \"{0}\"", args[0].getArguments()));
        }
    }

    private Routines.Routine need(String name) throws CommandException {
        if (name.isEmpty()) {
            throw new CommandException(JelloText.t("pathing.screen.chain.cmd.nameRoutine", "Name a routine"));
        }
        Routines.Routine routine = Routines.find(name);
        if (routine == null) {
            throw new CommandException(JelloText.t("pathing.screen.chain.cmd.noRoutineNamed", "No routine named \"{0}\"", name));
        }
        return routine;
    }

    private static String joinFrom(ChatCommandArguments[] args, int from) {
        List<String> words = new ArrayList<>();
        for (int i = from; i < args.length; i++) {
            words.add(args[i].getArguments());
        }
        return String.join(" ", words).trim();
    }

    @Override
    public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
        return root
                .executes(ctx -> this.execute(ctx, ""))
                .then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> this.suggest(builder))
                        .executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "args"))));
    }

    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggest(SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        int space = typed.indexOf(' ');
        if (space < 0) {
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(typed.toLowerCase(Locale.ROOT))) {
                    builder.suggest(sub);
                }
            }
            return builder.buildFuture();
        }
        String sub = typed.substring(0, space).toLowerCase(Locale.ROOT);
        if (!List.of("run", "open", "arm", "disarm", "remove", "delete").contains(sub)) {
            return builder.buildFuture();
        }
        String partial = typed.substring(space + 1).toLowerCase(Locale.ROOT);
        SuggestionsBuilder names = builder.createOffset(builder.getStart() + space + 1);
        for (Routines.Routine routine : Routines.all()) {
            if (routine.name().toLowerCase(Locale.ROOT).startsWith(partial)) {
                names.suggest(routine.name());
            }
        }
        return names.buildFuture();
    }
}

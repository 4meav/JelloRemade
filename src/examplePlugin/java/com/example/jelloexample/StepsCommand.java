package com.example.jelloexample;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;

/** {@code .steps} shows the count; {@code .steps reset} clears it. */
final class StepsCommand extends Command {
    StepsCommand() {
        super("steps", "Shows or resets the blocks you walked (example plugin)");
        this.registerSubCommands("reset");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (ExamplePlugin.FAIL.equals("command")) {
            throw new IllegalStateException("Test failure in a command (-Djello.examplePlugin.fail=command)");
        }
        if (args.length == 0) {
            long blocks = StepCounter.blocks();
            executor.send(String.format(blocks == 1 ? "You walked %,d block" : "You walked %,d blocks", blocks));
        } else if (args.length == 1 && args[0].getArguments().equalsIgnoreCase("reset")) {
            StepCounter.reset();
            executor.send("Step count reset");
        } else {
            throw new CommandException("Unknown argument");
        }
    }
}

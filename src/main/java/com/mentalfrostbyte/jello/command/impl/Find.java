package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.containersearch.ContainerFinder;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * {@code .find <item>}: the remembered containers holding the item, nearest first (ContainerSearch's "Find nearby").
 * {@code .find goto <n>} walks to the n-th result (Jello), {@code .find clear} removes the world outline. New in the port.
 */
public class Find extends Command {
    public Find() {
        super("find", () -> JelloText.t("command.find.desc", "Find an item in the containers you opened"));
        this.registerSubCommands("item", "goto <n>", "clear");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (args.length == 0) {
            throw new CommandException(JelloText.t("command.find.usage", "Usage : .find <item> | .find goto <n> | .find clear"));
        }

        String first = args[0].getArguments().toLowerCase(Locale.ROOT);
        if (first.equals("goto") && args.length == 2 && args[1].getCommandType() == CommandType.NUMBER) {
            executor.send(ContainerFinder.goTo(args[1].getInt()));
            return;
        }
        if (first.equals("clear") && args.length == 1) {
            ContainerFinder.clearHighlight();
            executor.send(JelloText.t("command.find.cleared", "Outline cleared"));
            return;
        }

        String query = Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
        ContainerFinder.findAndReport(query);
    }
}

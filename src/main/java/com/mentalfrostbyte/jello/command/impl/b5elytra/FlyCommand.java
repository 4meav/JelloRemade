package com.mentalfrostbyte.jello.command.impl.b5elytra;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.impl.movement.elytra.ElytraAutopilot;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * {@code .fly <x> <z>}, {@code .fly <x> <y> <z>}, {@code .fly <waypoint>}: Elytra Autopilot flies you there.
 * {@code .fly stop} hands the controls back, {@code .fly} alone says how the trip goes. Registered by the module
 * (Jello only), so Jello Legit and No Addons never run it.
 */
public class FlyCommand extends Command {
    public FlyCommand() {
        super("fly", JelloText.t("elytra.command.desc", "Fly there with Elytra Autopilot"));
        this.registerSubCommands("x z | x y z | waypoint | stop");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        ModuleManager modules = Client.getInstance().moduleManager;
        ElytraAutopilot autopilot = modules == null ? null : modules.getModuleByClass(ElytraAutopilot.class);
        if (autopilot == null) {
            throw new CommandException(JelloText.t("elytra.command.jelloOnly", "Elytra Autopilot is a Jello module"));
        }
        if (mc.player == null) {
            throw new CommandException(JelloText.t("elytra.command.noWorld", "Join a world first"));
        }
        if (args.length == 0) {
            executor.send(autopilot.status());
            return;
        }
        String text = Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
        if (args.length == 1 && text.equalsIgnoreCase("stop")) {
            if (autopilot.isEnabled()) {
                // mid-air it lands first and says so itself
                if (!autopilot.stop()) {
                    executor.send(JelloText.t("elytra.command.stopped", "Autopilot off"));
                }
            } else {
                executor.send(JelloText.t("elytra.command.notFlying", "The autopilot isn't flying"));
            }
            return;
        }
        ElytraAutopilot.Destination to;
        try {
            to = ElytraAutopilot.parse(text, mc.player.level().dimension());
        } catch (IllegalArgumentException e) {
            throw new CommandException(e.getMessage());
        }
        // the module shows why when it can't go
        autopilot.start(to);
    }
}

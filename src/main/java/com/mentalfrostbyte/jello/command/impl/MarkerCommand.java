package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.j6.Marker;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Locale;

/**
 * {@code .marker}: places and removes the Marker module's building guides (render wave).
 * <ul>
 * <li>{@code .marker box <x1> <y1> <z1> <x2> <y2> <z2>}: a box between two corner blocks, inclusive</li>
 * <li>{@code .marker box <size>}: an n-wide cube standing on the block you look at</li>
 * <li>{@code .marker sphere <radius> [x y z]}: a block sphere around the block you look at, or around x y z</li>
 * <li>{@code .marker list}, {@code .marker remove <n>}, {@code .marker undo}, {@code .marker clear}</li>
 * </ul>
 * Placing a marker turns the module on, so it shows. Coordinates may be {@code ~} or {@code ~n}, relative to you.
 */
public class MarkerCommand extends Command {
    public MarkerCommand() {
        super("marker", "Box and sphere building guides", "markers");
        this.registerSubCommands("box", "sphere", "list", "remove", "undo", "clear");
    }

    @Override
    public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (mc.player == null || mc.level == null) {
            throw new CommandException("You are not in a world");
        }

        if (args.length == 0) {
            throw new CommandException("");
        }

        switch (args[0].getArguments().toLowerCase(Locale.ROOT)) {
            case "box" -> this.box(args, executor);
            case "sphere" -> this.sphere(args, executor);
            case "list" -> this.list(executor);
            case "remove" -> {
                if (args.length != 2) {
                    throw new CommandException("Which one? .marker remove <n> (see .marker list)");
                }

                int n = parseInt(args[1]);
                if (!Marker.remove(n - 1)) {
                    throw new CommandException("There is no marker " + n);
                }

                executor.send("Removed marker " + n);
            }
            case "undo" -> {
                int size = Marker.marks().size();
                if (size == 0 || !Marker.remove(size - 1)) {
                    throw new CommandException("There are no markers");
                }

                executor.send("Removed the last marker");
            }
            case "clear" -> {
                Marker.clear();
                executor.send("Removed every marker");
            }
            default -> throw new CommandException("Unknown option " + args[0].getArguments());
        }
    }

    private void box(ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        Marker.Mark mark;
        if (args.length == 7) {
            BlockPos a = new BlockPos(coord(args[1], mc.player.getBlockX()), coord(args[2], mc.player.getBlockY()), coord(args[3], mc.player.getBlockZ()));
            BlockPos b = new BlockPos(coord(args[4], mc.player.getBlockX()), coord(args[5], mc.player.getBlockY()), coord(args[6], mc.player.getBlockZ()));
            mark = Marker.Mark.box(a, b, mc.level.dimension());
            if (mark.max().getX() - mark.min().getX() >= Marker.MAX_BOX || mark.max().getY() - mark.min().getY() >= Marker.MAX_BOX
                    || mark.max().getZ() - mark.min().getZ() >= Marker.MAX_BOX) {
                throw new CommandException("A box can be at most " + Marker.MAX_BOX + " blocks on a side");
            }
        } else if (args.length == 2) {
            int n = parseInt(args[1]);
            if (n < 1 || n > Marker.MAX_BOX) {
                throw new CommandException("Size must be 1 to " + Marker.MAX_BOX);
            }

            BlockPos min = Marker.target().offset(-(n - 1) / 2, 1, -(n - 1) / 2);
            mark = Marker.Mark.box(min, min.offset(n - 1, n - 1, n - 1), mc.level.dimension());
        } else {
            throw new CommandException(".marker box <size> or .marker box <x1> <y1> <z1> <x2> <y2> <z2>");
        }

        this.place(mark, executor);
    }

    private void sphere(ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (args.length != 2 && args.length != 5) {
            throw new CommandException(".marker sphere <radius> [x y z]");
        }

        int radius = parseInt(args[1]);
        if (radius < 1 || radius > Marker.MAX_RADIUS) {
            throw new CommandException("Radius must be 1 to " + Marker.MAX_RADIUS);
        }

        BlockPos center = args.length == 5
                ? new BlockPos(coord(args[2], mc.player.getBlockX()), coord(args[3], mc.player.getBlockY()), coord(args[4], mc.player.getBlockZ()))
                : Marker.target();
        this.place(Marker.Mark.sphere(center, radius, mc.level.dimension()), executor);
    }

    private void place(Marker.Mark mark, ChatCommandExecutor executor) {
        Marker.add(mark);
        Module module = findModule("Marker");
        if (module != null && !module.isEnabled()) {
            module.setState(true);
        }

        executor.send("Marker " + Marker.marks().size() + ": " + mark.describe());
    }

    private void list(ChatCommandExecutor executor) {
        List<Marker.Mark> marks = Marker.marks();
        if (marks.isEmpty()) {
            executor.send("No markers");
            return;
        }

        for (int i = 0; i < marks.size(); i++) {
            executor.send((i + 1) + ": " + marks.get(i).describe() + " (" + marks.get(i).dimension().identifier().getPath() + ")");
        }
    }

    private static int parseInt(ChatCommandArguments argument) throws CommandException {
        try {
            return Integer.parseInt(argument.getArguments());
        } catch (NumberFormatException exception) {
            throw new CommandException("Not a whole number: " + argument.getArguments());
        }
    }

    /** A block coordinate: a whole number, or {@code ~} / {@code ~n} relative to {@code own}. */
    private static int coord(ChatCommandArguments argument, int own) throws CommandException {
        String text = argument.getArguments();
        if (text.startsWith("~")) {
            if (text.length() == 1) {
                return own;
            }

            try {
                return own + Integer.parseInt(text.substring(1));
            } catch (NumberFormatException exception) {
                throw new CommandException("Not a coordinate: " + text);
            }
        }

        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            throw new CommandException("Not a coordinate: " + text);
        }
    }
}

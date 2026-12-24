package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.jobs.NeedsPlan;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsHolder;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import com.mentalfrostbyte.jello.module.impl.world.Printer;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicChange;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.schematic.dev.SchemDevHarness;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * {@code .schematic} (alias {@code .schem}): the schematic lane's placement, builder and printer from chat, per its
 * spec in CONTRACT_CHANGES ("SCHEM → D"). Without arguments it opens the Schematics screen. {@code load} completes
 * file paths (relative to {@code schematics/}); the other subcommands complete their fixed options. Layers are 1-based
 * for the user and 0-based in {@link Placement}.
 */
public class Schematics extends Command {
	static final List<String> SUBCOMMANDS = List.of("list", "load", "origin", "rotate", "mirror", "layers", "build", "pause", "resume", "stop",
			"print", "info", "hide", "swap", "repeat", "needs", "gather");
	private static final Map<String, Rotation> ROTATIONS = Map.of("0", Rotation.NONE, "90", Rotation.CLOCKWISE_90, "180", Rotation.CLOCKWISE_180,
			"270", Rotation.COUNTERCLOCKWISE_90);
	private static final Map<String, Mirror> MIRRORS = Map.of("none", Mirror.NONE, "lr", Mirror.LEFT_RIGHT, "fb", Mirror.FRONT_BACK);
	/** Lines {@code needs} prints at most. */
	private static final int MOST_ROWS = 14;
	/** Fixed options of the subcommands that take one word. */
	private static final Map<String, List<String>> OPTIONS = Map.of("origin", List.of("here", "look"), "rotate", List.of("0", "90", "180", "270"),
			"mirror", List.of("none", "lr", "fb"), "layers", List.of("all"),
			"swap", List.of("clear"), "repeat", List.of("off"));

	public Schematics() {
		super("schematic", () -> JelloText.t("command.schematic.desc", "Load, place, build and print schematics"), "schem");
		this.registerSubCommands("list/load/origin/rotate/mirror/layers/build/pause/resume/stop/print/info/hide/swap/repeat/needs/gather");
		// TODO(release-remove): commands exist before a mode is picked, the Printer (its other caller) only after.
		SchemDevHarness.installIfRequested();
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			CommandManager.runRunnable(() -> mc.gui.setScreen(new SchematicsHolder(Component.literal(JelloText.t("command.schematic.title", "Schematics")))));
			return;
		}
		SchematicManager manager = SchematicManager.get();
		ChatCommandArguments[] rest = Arrays.copyOfRange(args, 1, args.length);
		String sub = args[0].getArguments().toLowerCase(Locale.ROOT);

		switch (sub) {
			case "list" -> this.list(manager, join(rest), executor);
			case "load" -> this.load(manager, join(rest), executor);
			case "hide" -> {
				manager.deselect();
				executor.send(JelloText.t("command.schematic.hidden", "Schematic hidden"));
			}
			case "build", "pause", "resume", "stop" -> this.builder(manager, sub, executor);
			case "print" -> {
				Printer printer = Client.getInstance().moduleManager.getModuleByClass(Printer.class);
				if (printer == null) {
					throw new CommandException(JelloText.t("command.schematic.noPrinter", "The Printer module is not available"));
				}
				printer.toggle();
				executor.send(printer.isEnabled()
						? JelloText.t("command.schematic.printerOn", "Printer enabled")
						: JelloText.t("command.schematic.printerOff", "Printer disabled"));
			}
			case "info" -> this.info(manager, active(manager), executor);
			case "swap", "repeat" -> {
				view(manager, active(manager));
				said((sub.equals("swap") ? swap(join(rest)) : repeat(join(rest))).apply(), executor);
			}
			case "needs" -> {
				view(manager, active(manager));
				executor.send(JelloText.t("command.schematic.needsLooking", "Looking at what the build still needs"));
				SchematicHelper.get().whenReady(plan -> needs(plan).forEach(executor::send));
			}
			case "gather" -> {
				view(manager, active(manager));
				said(SchematicHelper.get().gather(), executor);
			}
			case "origin" -> {
				Placement placement = active(manager);
				placement.setOrigin(origin(rest));
				manager.changed();
				BlockPos origin = placement.origin();
				executor.send(JelloText.t("command.schematic.originSet", "Origin set to {0} {1} {2}", origin.getX(), origin.getY(), origin.getZ()));
			}
			case "rotate" -> {
				Rotation rotation = rest.length == 1 ? ROTATIONS.get(rest[0].getArguments()) : null;
				if (rotation == null) {
					throw new CommandException(JelloText.t("command.schematic.usageRotate", "Usage : .schematic rotate 0|90|180|270"));
				}
				active(manager).setRotation(rotation);
				manager.changed();
				executor.send(JelloText.t("command.schematic.rotationSet", "Rotation set to {0}", Placement.rotationLabel(rotation)));
			}
			case "mirror" -> {
				Mirror mirror = rest.length == 1 ? MIRRORS.get(rest[0].getArguments().toLowerCase(Locale.ROOT)) : null;
				if (mirror == null) {
					throw new CommandException(JelloText.t("command.schematic.usageMirror", "Usage : .schematic mirror none|lr|fb"));
				}
				active(manager).setMirror(mirror);
				manager.changed();
				executor.send(JelloText.t("command.schematic.mirrorSet", "Mirror set to {0}", Placement.mirrorLabel(mirror)));
			}
			case "layers" -> {
				Placement placement = active(manager);
				this.layers(placement, rest);
				manager.changed();
				executor.send(placement.allLayers()
						? JelloText.t("command.schematic.layersAll", "Showing all layers")
						: JelloText.t("command.schematic.layersRange", "Showing layers {0} to {1}", placement.layerMin() + 1,
								placement.layerMax() == Placement.ALL ? JelloText.t("command.schematic.layersTop", "the top") : String.valueOf(placement.layerMax() + 1)));
			}
			default -> throw new CommandException();
		}
	}

	private static void said(SchematicHelper.Result did, ChatCommandExecutor executor) throws CommandException {
		if (!did.ok()) {
			throw new CommandException(did.text());
		}
		executor.send(did.text());
	}

	/** {@code <from> <to> [all]}, or with names of more words {@code <from> to <to> [all]}; {@code clear}. */
	static SchematicChange swap(String typed) throws CommandException {
		String said = typed.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
		if (said.equals("clear")) {
			return SchematicChange.of(SchematicChange.Kind.CLEAR_SWAPS);
		}
		boolean all = said.endsWith(" all");
		said = all ? said.substring(0, said.length() - " all".length()) : said;
		String[] pair = said.contains(" to ") ? said.split(" to ", 2) : said.split(" ");
		if (pair.length != 2) {
			throw new CommandException(JelloText.t("command.schematic.usageSwap", "Usage : .schematic swap <from> <to> [all] | clear"));
		}
		return SchematicChange.swap(pair[0], pair[1], all);
	}

	/** {@code <n> <direction> [gap]}, the same again across for a grid; {@code mirror} at the end; {@code off}. */
	static SchematicChange repeat(String typed) throws CommandException {
		String said = typed.strip().toLowerCase(Locale.ROOT);
		if (said.equals("off")) {
			return SchematicChange.of(SchematicChange.Kind.REPEAT_OFF);
		}
		String row = "(\\d{1,6}) (north|south|east|west|up|down)(?: (\\d{1,6}))?";
		Matcher m = Pattern.compile(row + "(?: " + row + ")?( mirror)?").matcher(said.replaceAll("\\s+", " "));
		if (!m.matches()) {
			throw new CommandException(JelloText.t("command.schematic.usageRepeat",
					"Usage : .schematic repeat <n> <direction> [gap] [mirror] | off (a second <n> <direction> [gap] makes a grid)"));
		}
		try {
			return SchematicChange.repeat(Long.parseLong(m.group(1)), Direction.byName(m.group(2)), number(m.group(3), 0), number(m.group(4), 1),
					m.group(5) == null ? null : Direction.byName(m.group(5)), number(m.group(6), 0), m.group(7) != null);
		} catch (IllegalArgumentException e) {
			throw new CommandException(e.getMessage());
		}
	}

	private static long number(String typed, long otherwise) {
		return typed == null ? otherwise : Long.parseLong(typed);
	}

	/** The plan's lines, what can't be got first. */
	static List<String> needs(NeedsPlan plan) {
		if (plan.rows().isEmpty()) {
			return List.of(JelloText.t("command.schematic.needsNothing", "The build needs nothing more"));
		}
		List<String> out = new ArrayList<>();
		List<NeedsPlan.Row> rows = plan.rows().stream().sorted(Comparator.comparing((NeedsPlan.Row r) -> r.missing() == 0)).toList();
		for (NeedsPlan.Row row : rows.subList(0, Math.min(MOST_ROWS, rows.size()))) {
			out.add("§f" + row.need() + " " + NeedsPlan.name(row.item()) + "§7 " + row.text());
		}
		if (rows.size() > MOST_ROWS) {
			out.add(JelloText.t("command.schematic.needsMore", "and {0} more kinds", rows.size() - MOST_ROWS));
		}
		if (plan.looking()) {
			out.add(JelloText.t("command.schematic.needsStill", "Still looking around: more may turn up"));
		}
		if (!plan.unopened().isEmpty()) {
			out.add(JelloText.t("command.schematic.needsUnopened", "Not opened yet, so not counted: {0}", String.join(", ", plan.unopened())));
		}
		out.add(plan.complete() ? JelloText.t("command.schematic.needsAll", "Jello can get all of it: .schematic gather")
				: JelloText.t("command.schematic.needsNot", "Jello can't get by itself: {0}", plan.missingText(6)));
		return out;
	}

	private void list(SchematicManager manager, String filter, ChatCommandExecutor executor) {
		manager.refresh();
		String needle = filter.toLowerCase(Locale.ROOT);
		List<SchematicManager.SchematicFile> files = manager.files().stream()
				.filter(file -> file.relative().toLowerCase(Locale.ROOT).contains(needle))
				.toList();
		if (files.isEmpty()) {
			executor.send(filter.isEmpty()
					? JelloText.t("command.schematic.noneIn", "No schematics in {0}", manager.schematicsDir())
					: JelloText.t("command.schematic.noneMatch", "No schematics match \"{0}\"", filter));
			return;
		}
		executor.send(JelloText.t("command.schematic.listTitle", "Schematics : ({0})", files.size()));
		for (SchematicManager.SchematicFile file : files) {
			executor.send(file.relative() + "§8 " + file.format().displayName());
		}
	}

	private void load(SchematicManager manager, String typed, ChatCommandExecutor executor) throws CommandException {
		if (typed.isEmpty()) {
			throw new CommandException(JelloText.t("command.schematic.usageLoad", "Usage : .schematic load <file>"));
		}
		if (mc.level == null) {
			throw new CommandException(JelloText.t("command.schematic.joinFirst", "Join a world first"));
		}
		manager.refresh();
		String file = resolve(typed, manager.files().stream().map(SchematicManager.SchematicFile::relative).toList());
		BlockPos origin = manager.select(file, null).origin();
		executor.send(JelloText.t("command.schematic.loaded", "Loaded {0} at {1} {2} {3}", file, origin.getX(), origin.getY(), origin.getZ()));
	}

	private void builder(SchematicManager manager, String action, ChatCommandExecutor executor) throws CommandException {
		SchematicBuilder builder = SchematicBuilder.get();
		switch (action) {
			case "build" -> {
				PlacementView view = view(manager, active(manager));
				if (!builder.start(view, false)) {
					String reason = builder.unavailableReason();
					throw new CommandException(reason != null
							? JelloText.t("command.schematic.cannotBuildReason", "Cannot build: {0}", reason)
							: JelloText.t("command.schematic.cannotBuild", "Cannot build"));
				}
				executor.send(JelloText.t("command.schematic.building", "Building {0} with {1}", view.schematic().name(), builder.backendName()));
			}
			case "pause" -> {
				builder.pause();
				executor.send(builder.state() == SchematicBuilder.State.PAUSED
						? JelloText.t("command.schematic.paused", "Build paused")
						: JelloText.t("command.schematic.noBuildRunning", "No build is running"));
			}
			case "resume" -> {
				builder.resume();
				executor.send(builder.state() == SchematicBuilder.State.BUILDING
						? JelloText.t("command.schematic.resumed", "Build resumed")
						: JelloText.t("command.schematic.noBuildPaused", "No build is paused"));
			}
			default -> {
				boolean running = builder.isRunning();
				builder.stop();
				executor.send(running
						? JelloText.t("command.schematic.stopped", "Build stopped")
						: JelloText.t("command.schematic.noBuildRunning", "No build is running"));
			}
		}
	}

	private void info(SchematicManager manager, Placement placement, ChatCommandExecutor executor) throws CommandException {
		PlacementView view = view(manager, placement);
		Schematic schematic = view.schematic();
		BlockPos origin = placement.origin();
		BuildProgress progress = manager.progress();
		executor.send("§f" + schematic.name() + "§7 (" + placement.file() + ")");
		executor.send(JelloText.t("command.schematic.size", "Size {0} x {1} x {2}, {3} blocks", schematic.sizeX(), schematic.sizeY(), schematic.sizeZ(), schematic.blockCount()));
		executor.send(JelloText.t("command.schematic.originInfo", "Origin {0} {1} {2}, rotation {3}, mirror {4}", origin.getX(), origin.getY(), origin.getZ(),
				Placement.rotationLabel(placement.rotation()), Placement.mirrorLabel(placement.mirror())));
		SchematicHelper.View now = SchematicHelper.get().view();
		if (now != null && (now.copies() > 1 || !now.swaps().isEmpty())) {
			executor.send(JelloText.t("command.schematic.changed", "{0} copies, {1} blocks in all, {2} blocks swapped", now.copies(), now.blocks(), now.swaps().size()));
		}
		executor.send(JelloText.t("command.schematic.built", "Built {0}% ({1} of {2}), {3} missing, {4} wrong{5}",
				String.format(Locale.ROOT, "%.1f", progress.fraction() * 100.0F), progress.correct(), progress.total(), progress.missing(), progress.wrong(),
				progress.complete() ? "" : JelloText.t("command.schematic.stillScanning", ", still scanning")));
	}

	private void layers(Placement placement, ChatCommandArguments[] rest) throws CommandException {
		if (rest.length == 1 && rest[0].getArguments().equalsIgnoreCase("all")) {
			placement.setLayers(0, Placement.ALL);
			return;
		}
		if (rest.length < 1 || rest.length > 2 || Arrays.stream(rest).anyMatch(arg -> arg.getCommandType() != CommandType.NUMBER || arg.getInt() < 1)) {
			throw new CommandException(JelloText.t("command.schematic.usageLayers", "Usage : .schematic layers <from> [to] | all (layers start at 1)"));
		}
		placement.setLayers(rest[0].getInt() - 1, rest.length == 2 ? rest[1].getInt() - 1 : Placement.ALL);
	}

	private static BlockPos origin(ChatCommandArguments[] rest) throws CommandException {
		if (rest.length == 1 && rest[0].getArguments().equalsIgnoreCase("here")) {
			return mc.player.blockPosition();
		}
		if (rest.length == 1 && rest[0].getArguments().equalsIgnoreCase("look")) {
			if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
				return hit.getBlockPos().relative(hit.getDirection());
			}
			throw new CommandException(JelloText.t("command.schematic.lookFirst", "Look at a block first"));
		}
		if (rest.length == 3 && Arrays.stream(rest).allMatch(arg -> arg.getCommandType() == CommandType.NUMBER)) {
			return new BlockPos(rest[0].getInt(), rest[1].getInt(), rest[2].getInt());
		}
		throw new CommandException(JelloText.t("command.schematic.usageOrigin", "Usage : .schematic origin here|look|<x> <y> <z>"));
	}

	private static Placement active(SchematicManager manager) throws CommandException {
		Placement placement = manager.active();
		if (placement == null) {
			throw new CommandException(JelloText.t("command.schematic.noneLoaded", "No schematic loaded: .schematic load <file>"));
		}
		return placement;
	}

	/** The active placement's view; an error while its file is still loading or failed to load. */
	private static PlacementView view(SchematicManager manager, Placement placement) throws CommandException {
		PlacementView view = manager.activeView();
		if (view != null) {
			return view;
		}
		String error = manager.loadError(placement.file());
		throw new CommandException(error != null
				? JelloText.t("command.schematic.loadFailed", "Could not load {0}: {1}", placement.file(), error)
				: JelloText.t("command.schematic.stillLoading", "{0} is still loading", placement.file()));
	}

	/**
	 * The file {@code typed} names: an exact relative path, else the one file whose path or name (with or without its
	 * extension) matches ignoring case.
	 */
	static String resolve(String typed, List<String> files) throws CommandException {
		String lower = typed.toLowerCase(Locale.ROOT);
		for (String file : files) {
			if (file.equals(typed)) {
				return file;
			}
		}
		List<String> matches = files.stream().filter(file -> {
			String path = file.toLowerCase(Locale.ROOT);
			String name = path.substring(path.lastIndexOf('/') + 1);
			return path.equals(lower) || name.equals(lower) || stripExtension(path).equals(lower) || stripExtension(name).equals(lower);
		}).toList();
		if (matches.size() == 1) {
			return matches.getFirst();
		}
		throw new CommandException(matches.isEmpty()
				? JelloText.t("command.schematic.noSuchFile", "No schematic \"{0}\" in schematics/", typed)
				: JelloText.t("command.schematic.several", "\"{0}\" matches several files: {1}", typed, String.join(", ", matches)));
	}

	private static String stripExtension(String path) {
		return SchematicFormat.stripExtension(path);
	}

	private static String join(ChatCommandArguments[] args) {
		return Arrays.stream(args).map(ChatCommandArguments::getArguments).collect(Collectors.joining(" "));
	}

	/** Completions for the text after the command name: where the replaced word starts in it, and the candidates. */
	record Completion(int start, List<String> candidates) {
	}

	static Completion complete(String partial, List<String> files) {
		int space = partial.indexOf(' ');
		if (space < 0) {
			return new Completion(0, startingWith(SUBCOMMANDS, partial));
		}
		String sub = partial.substring(0, space).toLowerCase(Locale.ROOT);
		String rest = partial.substring(space + 1);
		if (sub.equals("load")) {
			String lower = rest.toLowerCase(Locale.ROOT);
			return new Completion(space + 1, files.stream().filter(file -> {
				String path = file.toLowerCase(Locale.ROOT);
				return path.startsWith(lower) || path.substring(path.lastIndexOf('/') + 1).startsWith(lower);
			}).toList());
		}
		List<String> options = OPTIONS.get(sub);
		if (options == null || rest.contains(" ")) {
			return new Completion(partial.length(), List.of());
		}
		return new Completion(space + 1, startingWith(options, rest));
	}

	private static List<String> startingWith(List<String> candidates, String typed) {
		String lower = typed.toLowerCase(Locale.ROOT);
		return candidates.stream().filter(candidate -> candidate.startsWith(lower)).toList();
	}

	@Override
	public LiteralArgumentBuilder<SigmaCommandSource> build(LiteralArgumentBuilder<SigmaCommandSource> root) {
		return root
				.executes(ctx -> this.execute(ctx, ""))
				.then(RequiredArgumentBuilder.<SigmaCommandSource, String>argument("args", StringArgumentType.greedyString())
						.suggests((ctx, builder) -> {
							String partial = builder.getRemaining();
							List<String> files = List.of();
							if (partial.toLowerCase(Locale.ROOT).startsWith("load ")) {
								SchematicManager manager = SchematicManager.get();
								if (partial.length() == "load ".length()) {
									manager.refresh(); // once per path typed, not on every key
								}
								files = manager.files().stream().map(SchematicManager.SchematicFile::relative).toList();
							}
							Completion completion = complete(partial, files);
							SuggestionsBuilder word = builder.createOffset(builder.getStart() + completion.start());
							completion.candidates().forEach(word::suggest);
							return word.buildFuture();
						})
						.executes(ctx -> this.execute(ctx, StringArgumentType.getString(ctx, "args"))));
	}
}

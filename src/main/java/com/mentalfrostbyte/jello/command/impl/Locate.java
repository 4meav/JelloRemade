package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.module.impl.world.seed.StructureLocator;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;

import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * {@code .locate <structure> [count]}: the nearest structures of a kind in the current dimension, computed from the
 * world seed ({@code .seed}) with {@link StructureLocator}, each with a button that adds it as a waypoint. Accepts the
 * short names {@link StructureLocator#aliases()}, structure ids and {@code #tags}. New in the port.
 */
public class Locate extends Command {
	private static final Logger LOGGER = LogUtils.getLogger();

	public Locate() {
		super("locate", () -> JelloText.t("command.locate.desc", "Finds the nearest structures from the world seed"));
		this.registerSubCommands("structure", "count");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0) {
			executor.send(JelloText.t("command.locate.usage", "Usage : .locate <structure> [count]"));
			executor.send(String.join(", ", StructureLocator.aliases()));
			return;
		}
		OptionalLong seed = SeedStore.current();
		if (seed.isEmpty()) {
			throw new CommandException(JelloText.t("command.locate.noSeed", "No seed for this server. Use .seed <seed>"));
		}
		String query = args[0].getArguments();
		int count = args.length > 1 && args[1].getCommandType() == CommandType.NUMBER ? Math.clamp(args[1].getInt(), 1, 10) : 3;
		ResourceKey<Level> level = mc.level.dimension();
		BlockPos from = mc.player.blockPosition();
		executor.send(JelloText.t("command.locate.locating", "Locating {0}...", query));
		locate(seed.getAsLong(), level, query, from, count).whenComplete((lines, error) -> mc.execute(() -> {
			if (error != null) {
				LOGGER.error(".locate {} failed", query, error);
				MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + JelloText.t("command.locate.failed", "Could not locate {0}: {1}", query, error.getMessage()));
				return;
			}
			for (int i = 0; i < lines.size(); i++) {
				MinecraftUtil.addChatMessage(Component.literal(i == 0 ? CommandManager.CHAT_PREFIX + " " : "        §7").append(lines.get(i)));
			}
		}));
	}

	/** The chat lines for {@code .locate}: results with waypoint buttons, or why there are none. */
	public static CompletableFuture<List<Component>> locate(long seed, ResourceKey<Level> level, String query, BlockPos from, int count) {
		return SeedWorld.preload().thenComposeAsync(ignored -> {
			SeedWorld.Dimension dimension = SeedWorld.dimension(seed, level).orElse(null);
			if (dimension == null) {
				return CompletableFuture.completedFuture(List.of(Component.literal(JelloText.t("command.locate.noWorldgen", "No vanilla worldgen for {0}", level.identifier()))));
			}
			List<Holder<Structure>> wanted = StructureLocator.resolve(dimension, query);
			if (wanted.isEmpty()) {
				return CompletableFuture.completedFuture(List.of(Component.literal(JelloText.t("command.locate.unknown", "Unknown structure \"{0}\". Try: {1}", query,
						String.join(", ", StructureLocator.aliases())))));
			}
			return StructureLocator.locate(dimension, wanted, from, count).thenApply(found -> {
				if (found.isEmpty()) {
					return List.of(Component.literal(JelloText.t("command.locate.none", "No {0} found in {1} near you", query, level.identifier().getPath())));
				}
				return found.stream().map(result -> StructureLocator.describe(result, level)).toList();
			});
		}, SeedWorld.EXECUTOR);
	}

	/** For the in-game check: runs {@link #locate} and hands the results to {@code done} on the client thread. */
	public static void locate(long seed, ResourceKey<Level> level, String query, BlockPos from, int count, Consumer<List<StructureLocator.Found>> done) {
		SeedWorld.preload().thenComposeAsync(ignored -> {
			SeedWorld.Dimension dimension = SeedWorld.dimension(seed, level).orElseThrow();
			return StructureLocator.locate(dimension, StructureLocator.resolve(dimension, query), from, count);
		}, SeedWorld.EXECUTOR).whenComplete((found, error) -> mc.execute(() -> done.accept(error != null ? List.of() : found)));
	}
}

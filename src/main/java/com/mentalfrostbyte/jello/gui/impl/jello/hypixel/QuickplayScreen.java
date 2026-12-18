package com.mentalfrostbyte.jello.gui.impl.jello.hypixel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.NavList;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.PickList;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.Hypixel;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.Quickplay;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.QuickplayGames;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The Quickplay menu: games down the left (a {@link NavList}), the modes of the chosen game on the right (a
 * {@link PickList}); picking a mode runs its {@code /play} command and closes the menu. Modes are greyed out away from
 * Hypixel.
 */
public class QuickplayScreen extends JelloCardScreen {
	public static final int WIDTH = 720;
	public static final int HEIGHT = 470;
	public static final int SIDEBAR = 200;
	private static int lastGame;

	private final PickList modes;
	private final boolean onHypixel = Hypixel.isOnHypixel();

	public QuickplayScreen() {
		super("HypixelQuickplay", "Quickplay", WIDTH, HEIGHT, SIDEBAR);
		this.card.sidebarLabel = JelloText.t("screens.quickplay.games", "Games");
		this.card.subtitle = this.onHypixel ? "Hypixel" : JelloText.t("screens.quickplay.join", "Join Hypixel to play");
		int w = this.card.getWidthA();
		int h = this.card.getHeightA();

		List<String> names = new ArrayList<>();
		for (QuickplayGames.Game game : QuickplayGames.GAMES) {
			names.add(game.name());
		}
		int initial = Math.min(lastGame, names.size() - 1);
		this.card.addToList(this.modes = new PickList(this.card, "modes", SIDEBAR + 20, 30, w - SIDEBAR - 40, h - 60));
		this.modes.emptyText = JelloText.t("screens.quickplay.noModes", "No modes");
		this.modes.onPick = entry -> this.play(entry.key());
		this.card.addToList(new NavList(this.card, "games", 0, 70, SIDEBAR, 36, names, initial, this::show));
		this.show(initial);
	}

	private void show(int index) {
		lastGame = index;
		List<PickList.Entry> entries = new ArrayList<>();
		for (QuickplayGames.Mode mode : QuickplayGames.GAMES.get(index).modes()) {
			entries.add(new PickList.Entry(mode.command(), new ItemStack(mode.icon()), mode.title(), mode.command(), this.onHypixel));
		}
		this.modes.setEntries(entries);
	}

	private void play(String command) {
		if (!Hypixel.isOnHypixel()) {
			return;
		}
		Quickplay.remember(command);
		this.close();
		Hypixel.send(command);
	}
}

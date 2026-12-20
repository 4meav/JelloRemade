package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bed Wars HUD: the iron, gold, diamonds and emeralds you hold, the bed status of every team (read from the sidebar)
 * and the team upgrades your teammates bought (read from chat). It only reads what the client is already shown and
 * only appears while the sidebar says Bed Wars on Hypixel. The panel is a movable HUD element.
 */
public class BedwarsHud extends Module {
	/** One sidebar team line: letter, name, and ✓ (bed alive), a number (players left, no bed) or ✗ (eliminated). */
	public record TeamStatus(char letter, String name, String state, boolean you) {
		public boolean bedAlive() {
			return this.state.equals("✓") || this.state.equals("✔");
		}

		public boolean eliminated() {
			return this.state.equals("✗") || this.state.equals("✘");
		}
	}

	private static final Pattern TEAM_LINE = Pattern.compile("^([A-Z]) ([A-Za-z]+): (\\S+)(?: ?(YOU))?$");
	private static final Pattern PURCHASE = Pattern.compile("^(\\w{1,16}) purchased (.+)$");
	private static final Pattern UPGRADE = Pattern.compile(
		"^(Sharpened Swords|Reinforced Armor|Maniac Miner|Heal Pool|Dragon Buff|Cushioned Boots|(?:Iron|Golden|Emerald|Molten) Forge|[A-Za-z' !-]*[Tt]rap!?)(?: ([IV]+))?$");
	private static final int SCAN_INTERVAL = 10;

	private boolean inBedwars;
	private int ticks;
	private int iron;
	private int gold;
	private int diamonds;
	private int emeralds;
	private List<TeamStatus> teams = List.of();
	private final Map<String, String> upgrades = new LinkedHashMap<>();

	static {
		// One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
		ChatFeed.listen(BedwarsHud::onChat);
	}

	public BedwarsHud() {
		super(ModuleCategory.GUI, "Bedwars HUD", "Resources, team beds and team upgrades in Hypixel Bed Wars");
		this.registerSetting(new BooleanSetting("Resources", "Show the resources you carry", true));
		this.registerSetting(new BooleanSetting("Teams", "Show team bed status", true));
		this.registerSetting(new BooleanSetting("Upgrades", "Show team upgrades bought in chat", true));
		HudRegistry.register(new BedwarsHudElement(this));
	}

	boolean isActiveInGame() {
		return this.isEnabled() && this.inBedwars;
	}

	int iron() {
		return this.iron;
	}

	int gold() {
		return this.gold;
	}

	int diamonds() {
		return this.diamonds;
	}

	int emeralds() {
		return this.emeralds;
	}

	List<TeamStatus> teams() {
		return this.teams;
	}

	Map<String, String> upgrades() {
		return this.upgrades;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
			return;
		}
		this.readScoreboard(mc.level.getScoreboard());
		if (!this.inBedwars) {
			this.upgrades.clear();
			return;
		}
		this.countResources();
	}

	@EventTarget
	public void onWorld(EventLoadWorld event) {
		this.inBedwars = false;
		this.teams = List.of();
		this.upgrades.clear();
	}

	private void readScoreboard(Scoreboard scoreboard) {
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		this.inBedwars = Hypixel.isOnHypixel() && objective != null
			&& objective.getDisplayName().getString().replaceAll("§.", "").toUpperCase(Locale.ROOT).contains("BED WARS");
		if (!this.inBedwars) {
			this.teams = List.of();
			return;
		}

		List<PlayerScoreEntry> entries = new ArrayList<>(scoreboard.listPlayerScores(objective));
		entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());
		List<TeamStatus> found = new ArrayList<>();
		for (PlayerScoreEntry entry : entries) {
			if (entry.isHidden()) {
				continue;
			}
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			String line = PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString().replaceAll("§.", "").strip();
			Matcher matcher = TEAM_LINE.matcher(line);
			if (matcher.matches()) {
				found.add(new TeamStatus(matcher.group(1).charAt(0), matcher.group(2), matcher.group(3), matcher.group(4) != null));
			}
		}
		this.teams = found;
	}

	private void countResources() {
		int ironCount = 0;
		int goldCount = 0;
		int diamondCount = 0;
		int emeraldCount = 0;
		Inventory inventory = mc.player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.is(Items.IRON_INGOT)) {
				ironCount += stack.getCount();
			} else if (stack.is(Items.GOLD_INGOT)) {
				goldCount += stack.getCount();
			} else if (stack.is(Items.DIAMOND)) {
				diamondCount += stack.getCount();
			} else if (stack.is(Items.EMERALD)) {
				emeraldCount += stack.getCount();
			}
		}
		this.iron = ironCount;
		this.gold = goldCount;
		this.diamonds = diamondCount;
		this.emeralds = emeraldCount;
	}

	private static void onChat(Component message) {
		BedwarsHud module = Client.getInstance().getModule(BedwarsHud.class);
		if (module != null && module.isActiveInGame() && mc.level != null && mc.player != null) {
			module.heard(message);
		}
	}

	private void heard(Component message) {
		String text = Hypixel.plain(message).strip();
		if (text.contains("Protect your bed and destroy the enemy beds")) {
			this.upgrades.clear();
			return;
		}
		Matcher purchase = PURCHASE.matcher(text);
		if (!purchase.matches()) {
			return;
		}
		Scoreboard scoreboard = mc.level.getScoreboard();
		PlayerTeam mine = scoreboard.getPlayersTeam(mc.player.getScoreboardName());
		PlayerTeam theirs = scoreboard.getPlayersTeam(purchase.group(1));
		if (mine == null || theirs != mine) {
			return;
		}
		Matcher upgrade = UPGRADE.matcher(purchase.group(2).strip());
		if (upgrade.matches()) {
			String name = upgrade.group(1);
			this.upgrades.put(name, upgrade.group(2) == null ? name : name + " " + upgrade.group(2));
		}
	}

	@Override
	public void onDisable() {
		this.inBedwars = false;
		super.onDisable();
	}
}

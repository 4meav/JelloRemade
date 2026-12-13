package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/** The Hypixel games and modes the Quickplay menu lists; each mode is one {@code /play <id>} command. */
public final class QuickplayGames {
	/** One playable mode: shown title and the {@code /play} id. */
	public record Mode(String title, String id, Item icon) {
		public String command() {
			return "/play " + this.id;
		}
	}

	public record Game(String name, List<Mode> modes) {
	}

	public static final List<Game> GAMES = List.of(
		new Game("Bed Wars", List.of(
			new Mode("Solo", "bedwars_eight_one", Items.BED.red()),
			new Mode("Doubles", "bedwars_eight_two", Items.BED.red()),
			new Mode("3v3v3v3", "bedwars_four_three", Items.BED.red()),
			new Mode("4v4v4v4", "bedwars_four_four", Items.BED.red()),
			new Mode("4v4", "bedwars_two_four", Items.BED.red()))),
		new Game("SkyWars", List.of(
			new Mode("Solo Normal", "solo_normal", Items.ENDER_EYE),
			new Mode("Solo Insane", "solo_insane", Items.ENDER_EYE),
			new Mode("Teams Normal", "teams_normal", Items.ENDER_EYE),
			new Mode("Teams Insane", "teams_insane", Items.ENDER_EYE))),
		new Game("Duels", List.of(
			new Mode("Classic", "duels_classic_duel", Items.IRON_SWORD),
			new Mode("Sumo", "duels_sumo_duel", Items.LEAD),
			new Mode("Bridge", "duels_bridge_duel", Items.STONE_PICKAXE),
			new Mode("UHC", "duels_uhc_duel", Items.GOLDEN_APPLE),
			new Mode("OP", "duels_op_duel", Items.DIAMOND_CHESTPLATE),
			new Mode("Combo", "duels_combo_duel", Items.COOKED_PORKCHOP),
			new Mode("Bow", "duels_bow_duel", Items.BOW),
			new Mode("NoDebuff", "duels_potion_duel", Items.SPLASH_POTION))),
		new Game("Murder Mystery", List.of(
			new Mode("Classic", "murder_classic", Items.BOW),
			new Mode("Double Up", "murder_double_up", Items.BOW),
			new Mode("Assassins", "murder_assassins", Items.IRON_SWORD),
			new Mode("Infection", "murder_infection", Items.ROTTEN_FLESH))),
		new Game("Build Battle", List.of(
			new Mode("Solo", "build_battle_solo_normal", Items.BRICKS),
			new Mode("Teams", "build_battle_teams_normal", Items.BRICKS),
			new Mode("Pro", "build_battle_solo_pro", Items.BRICKS),
			new Mode("Guess the Build", "build_battle_guess_the_build", Items.PAPER))),
		new Game("Arcade", List.of(
			new Mode("Party Games", "arcade_party_games_1", Items.CAKE),
			new Mode("Hide and Seek", "arcade_hide_and_seek_prop_hunt", Items.OAK_SIGN))),
		new Game("TNT Games", List.of(
			new Mode("TNT Run", "tnt_tntrun", Items.TNT),
			new Mode("PVP Run", "tnt_pvprun", Items.TNT),
			new Mode("Bow Spleef", "tnt_bowspleef", Items.BOW),
			new Mode("TNT Tag", "tnt_tntag", Items.TNT),
			new Mode("Wizards", "tnt_capture", Items.BLAZE_ROD))),
		new Game("Blitz SG", List.of(
			new Mode("Solo", "blitz_solo_normal", Items.CHEST),
			new Mode("Teams", "blitz_teams_normal", Items.CHEST))),
		new Game("Mega Walls", List.of(
			new Mode("Standard", "mw_standard", Items.WITHER_SKELETON_SKULL),
			new Mode("Face Off", "mw_face_off", Items.WITHER_SKELETON_SKULL))),
		new Game("Other", List.of(
			new Mode("The Pit", "pit", Items.GOLDEN_SWORD),
			new Mode("UHC Solo", "uhc_solo", Items.GOLDEN_APPLE),
			new Mode("UHC Teams", "uhc_teams", Items.GOLDEN_APPLE),
			new Mode("Speed UHC Solo", "speed_solo_normal", Items.SUGAR),
			new Mode("Cops and Crims", "mcgo_normal", Items.CROSSBOW),
			new Mode("Wool Wars", "wool_wool_wars_two_four", Items.WOOL.white()),
			new Mode("Capture the Wool", "wool_capture_the_wool_two_twenty", Items.WOOL.white())))
	);

	private QuickplayGames() {
	}
}

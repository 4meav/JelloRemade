package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Every module, in the old {@code ModuleManager.register(ClientMode)} order: the Jello-only and Classic-only
 * modules, then the shared ones (registered in every mode, as upstream), then {@code PortalGui} (in upstream's
 * source but never registered; research 07 lists it as the P1 "Portals") and the new parity modules of
 * research 07 §B. Fully-qualified names because several classes share a simple name (ESP, TabGUI, ActiveMods).
 * <p>Not registered (plan §2): excluded as abusive Jargon, PortalGodMode, ServerCrasher, Spammer, StaffRepealer;
 * dropped Auto32k, ChatFilter, FPSBooster, FakeLag, FastBow, GameIdler, InfiniteAura, KillAuraOG, Regen; hidden
 * Disabler (anti-cheat bypass, never ported; deleted in beta 5). Upstream registered GamePlay twice; it is listed once.
 * <p>Owners: docs/MODULE_OWNERSHIP.md. Every module is a {@code @InDevelopment} stub until its lane ports it.
 */
public final class ModuleRegistry {
	private ModuleRegistry() {
	}

	/**
	 * Creates a fresh instance of every module available in {@code mode}. The HUD elements their constructors register
	 * replace the previous list's, and those of modules {@code mode} lacks are removed ({@link HudRegistry#buildModules}).
	 */
	public static List<Module> create(ClientMode mode) {
		List<Module> modules = HudRegistry.buildModules(() -> mode == ClientMode.LEGIT ? createLegit() : createBuiltIn(mode));
		// Plugins: start the ones that run in this mode, stop the rest, then add their modules.
		PluginManager.applyMode(mode);
		modules.addAll(PluginManager.modulesFor(mode, modules));
		// B5-SCRIPT begin (beta 5 script lane; only that lane writes between these lines)
		// Script modules ("Build a module"): Jello and Jello Legit only, never No Addons.
		modules.addAll(com.mentalfrostbyte.jello.script.ScriptLibrary.modulesFor(mode, modules));
		// B5-SCRIPT end
		return modules;
	}

	/** Jello's own modules for every mode but Jello Legit. */
	private static List<Module> createBuiltIn(ClientMode mode) {
		List<Module> modules = new ArrayList<>();

		if (mode == ClientMode.JELLO) {
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ActiveMods());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.BrainFreeze());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.Compass());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.Coords());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.MusicParticles());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.RearView());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.KeyStrokes());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.jello.ESP());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHUD());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ServerInfoHUD());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ShulkerInfo());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ItemHighlight());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.TabGUI());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.jello.NameTags());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.jello.Waypoints());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.protect.NoResourcePack());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.protect.SoundBlocker());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.protect.PacketCanceller());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.protect.AntiCrash());
			// Jello HUD elements (lane M4, docs/HUD_ELEMENTS.md; CR-M4-3, CR-M4-4)
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DangerRadar());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.TargetCard());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DurabilityHalo());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.SpawnProofing());
			// Round-2 HUD (M1): Look info, Mini Inventory. Also in Jello Legit. (Beta 5: the Scoreboard and Titles
			// restyles are those modules' Jello style.)
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.LookInfo());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.MiniInventory());
			// Small HUD items (M1): Speedometer, Day Counter, Direction, Toggle Sneak. Also in Jello Legit.
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.Speedometer());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.DayCounter());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.Direction());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.ToggleSneak());
			// Jello Legit's PvP-client modules (HUD items, PvP feel, visuals, chat, Hypixel, quality of life, Replay), in
			// Jello too (user, 2026-12-16). Same order as createLegit(). The GUI modules made only for Jello Legit are
			// not (user, 2026-12-17): CPS, the PvP HUD boxes, Mouse Strokes, Bedwars HUD, BlockInfo, InventorySearch,
			// Quickplay, ScrollableTooltips and the Legit HUD items below.
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.ToggleSprint());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.TntCountdown());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.HitColor());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.Hitbox());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.Crosshair());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ParticleChanger());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.GlintColorizer());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ShinyPots());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.FlatItems());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ClearGlass());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.MotionBlur());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.FogCustomizer());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ColorSaturation());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ChunkBorders());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.OverlaysTweaks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.NameTagTweaks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.ItemCustomizer());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.BetterSounds());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatTweaks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.ToggleChat());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoGG());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoFriend());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoTip());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.LevelHead());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.TeamView());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.Snaplook());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.MinimalBobbing());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.AntiBreakingTools());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.SmartDisconnect());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.UnfocusedFPS());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.BorderlessFullscreen());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.replay.Replay());
			// Render wave (lane j6-render, 2026-12-16): new Render modules from the other-clients comparison
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.TrueSight());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.DeathCam());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.CityESP());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.SpawnerESP());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.SoundESP());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.RangeCircle());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.Marker());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.AspectRatio());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.SmoothCamera());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.Ambience());
			// Settings-only PvP-client modules, also in Jello Legit (lane j6-legit-modules). AutoPerspective is Jello's AutoF5
			// too; Particle Changer (above) got the particle multiplier.
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.EntityToggles());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.MobSize());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.OreOutlines());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.DespawnFlash());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.AutoPerspective());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.AfkCamera());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.ShieldSounds());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoBoop());

			// Damage numbers and Mace HUD (lane HUD-TRIO)
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.DamageNumbers());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.MaceHud());
			// Jello 6 world modules (lane j6-world): mining, farming, villagers, survival, building, workstations, base hunting.
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.mining.VeinMiner());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.mining.LiquidFiller());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.farming.TreeBot());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.farming.BonemealAura());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.villager.AutoLibrarian());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.villager.AutoTrader());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.survival.EChestFarmer());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.survival.Extinguish());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.survival.NoGhostBlocks());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.AutoPortal());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.InstantBunker());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.BlockIn());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.Collisions());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.BuildHeight());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.building.AutoSign());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.workstation.AutoEnchant());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.workstation.AutoGrind());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.workstation.AutoRename());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.workstation.AutoNametag());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoMount());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.hunting.BaseFinder());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.hunting.StrongholdFinder());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.hunting.Lavacast());
			// Module wave, player lane (j6-player-modules): placing, mining, gear and server-override modules.
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.AirPlace());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.MultiTask());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.PacketMine());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.LiquidInteract());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.NoMiningTrace());
			modules.add(new com.mentalfrostbyte.jello.module.impl.item.ElytraReplace());
			modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoUpgrade());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.NoSlotSet());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.ChorusControl());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.PotionSaver());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.EndermanLook());
			// Module wave, movement lane (j6-movement-modules): new movement modules. AvoidHazards is AntiCactus's new
			// settings, the Elytra helpers are ElytraFly's Assist mode, BoatPhase is BoatFly's Phase setting, and
			// NoJumpDelay is AutoSprint's existing setting.
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.TridentBoost());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.EntityControl());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.HoleSnap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.ReverseStep());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.IceSpeed());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.FastSwim());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.NoPush());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.TickShift());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.AirJump());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.SnapTap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.NoPose());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.AutoWindCharge());
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.RotationLock());
			// Jello Legit visuals (lane j6-legit-visuals): combat feedback and world overlays. Crosshair (above) got the
			// attack indicator looks. Also in Jello Legit.
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.LowHealth());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.HitMarkers());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.DamageDirection());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.HeightLimit());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.UhcOverlay());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.LootBeams());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.SpeechBubbles());
			// Legit HUD items (lane j6-legit-hud): only Jump Reset in Jello; the GUI items are Jello Legit's only
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.JumpReset());
			// Jello HUD pieces (lane j6-jello-hud): info cards, text lines, hole and map HUDs, graphs, kill feed,
			// bed plates and the chest sort buttons. The lag meter is in ServerInfo and the other dimension in Coords.
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.KeybindsHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.BiomeHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.ChestCounter());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.TextHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.HoleHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.MapHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.GraphsHud());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.KillFeed());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.BedPlates());
			modules.add(new com.mentalfrostbyte.jello.module.impl.item.sort.InventorySort());
			// Combat modules (lane j6-combat): attack helpers, then the crystal set (crystal mockup boards 10-14)
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.TriggerBot());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.TargetLock());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.NoMissCooldown());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.ShieldBypass());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AttributeSwap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.MaceKill());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.SpearKill());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.ArrowDodge());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AutoPearl());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AutoRod());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.Quiver());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.BowSpam());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AutoCrystal());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.Surround());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AutoTrap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.HoleFiller());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.SelfTrap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AutoWeb());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AutoCity());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AutoAnvil());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.AnchorAura());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.BedAura());
			// B5-ELYTRA begin (beta 5 elytra lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.movement.elytra.ElytraAutopilot());
			// B5-ELYTRA end
			// B5-HUD begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.ChargeMeter());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.Captions());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.FlightHud());
			// B5-HUD end
			// B5-SCREENS begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.DeathRecap());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeFinder());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.PlayerMenu());
			// B5-SCREENS end
			// B5-CHAT begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatTabs());
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.b5chat.CoordGuard());
			// B5-CHAT end
			// B5-RENDER begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayers3D());
			// B5-RENDER end
			// B5-QOL begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.ServerProfiles());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMove());
			modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale());
			// B5-QOL end
			// B5-WORLD begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.b5.PortalLinker());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.b5.AutoLight());
			// B5-WORLD end
			// B5-COMBAT begin (beta 5 module lane; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.b5.AutoAccept());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.b5.HoleGuard());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.b5.AutoShield());
			modules.add(new com.mentalfrostbyte.jello.module.impl.combat.b5.AntiFireball());
			modules.add(new com.mentalfrostbyte.jello.module.impl.item.kits.Kits());
			// B5-COMBAT end
			// B5-EXTRA begin (beta 5 extra modules; only that lane writes between these lines)
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.EntityCulling());
			modules.add(new com.mentalfrostbyte.jello.module.impl.world.RedstoneLens());
			// B5-EXTRA end
		}

		if (mode == ClientMode.CLASSIC) {
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.classic.TabGUI());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.classic.ActiveMods());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.classic.ESP());
			// Beta 5: Jello's Chat took in ChatCleaner's filters and SpawnProofing took in LightOverlay's looks, so
			// these two stay as themselves only here.
			modules.add(new com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.LightOverlay());
		}

		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AutoClicker());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AntiKnockback());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.Criticals());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.Teams());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.Aimbot());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AntiBot());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AutoLog());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.HitSounds());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.KillAura());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.WTap());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.BowAimbot());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.AntiBlind());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.DVDSimulator());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Fullbright());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.ItemPhysics());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.LowFire());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NoHurtCam());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Streaming());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.CameraNoClip());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.XRay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NameProtect());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Tracers());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Search());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Projectiles());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NoServerInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Freecam());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.ChestESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Cape());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Weather());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Timeline());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.AntiVanish());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Timer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.InteractRange());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.FastBreak());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.FastPlace());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Nuker());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.CakeEater());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.NewChunks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.AntiCactus());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.GamePlay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.FakeForge());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.Murderer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.NickNameDetector());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.Unstuck());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.AntiLevitation());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.NoteblockPlayer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.PacketEssentials());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.PacketDumper());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.DebugSpeed());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoSprint());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.NoFall());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.Blink());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AntiVoid());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoRespawn());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoWalk());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.Derp());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.FlagDetector());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.NoViewReset());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.Parkour());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.Sneak());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.OldHitting());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.InvMove());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.FastEat());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.XCarry());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoArmor());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoMLG());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoTools());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoTotem());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.ChestStealer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.InvManager());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoPotion());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoSoup());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoGapple());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.CorrectMovement());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.ClickTP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Speed());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.FastLadder());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Fly());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.ElytraFly());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.BoatFly());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Step());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Jesus());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.SafeWalk());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Spider());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.HighJump());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.LongJump());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.BlockFly());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.NoSlow());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.TargetStrafe());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Phase());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.VClip());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.Strafe());
		modules.add(new com.mentalfrostbyte.jello.module.impl.movement.EntitySpeed());

		// In upstream's source but unregistered; research 07 §B.2 "Portals" (P1).
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.PortalGui());

		// New parity modules (research 07 §B, P0/P1).
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.AutoWeapon());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoEXP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.Offhand());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoEat());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.AutoReplenish());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.ChestSwap());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.craft.AutoCraft());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.craft.AutoSmelt());
		modules.add(new com.mentalfrostbyte.jello.module.impl.item.craft.AutoBrew());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AntiAFK());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoFish());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.MiddleClickExtra());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.GhostHand());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AntiHunger());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.AutoMend());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.NoInteract());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.FakePlayer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.seed.OreSim());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.seed.SlimeChunks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.FreeLook());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Zoom());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NoRender());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Blur());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.BetterTab());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.LogoutSpots());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.HoleESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.VoidESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.BreakIndicators());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.BlockSelection());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.TunnelESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.TrailFinder());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.entityesp.ItemESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.entityesp.Chams());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.entityesp.SkeletonESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.entityesp.EntityOwner());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Excavator());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.InfinityMiner());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Printer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.StashFinder());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.farming.AutoFarm());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.farming.AutoBreed());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.farming.AutoShear());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.HighwayBuilder());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Tunneler());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.DiscordPresence());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.Notifier());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopNotify());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopGhosts());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.VisualRange());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.BossBarTweaks()); // beta 5: took in BossBarStack
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.CustomFOV());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ChestContents());

		return modules;
	}

	/**
	 * Jello Legit ({@link ClientMode#LEGIT}): only modules a server like Hypixel allows. That means HUD and GUI
	 * modules, cosmetic and PvP-feel tweaks, and quality of life. Nothing that automates input, moves for you, sees
	 * through walls or shows entities you could not otherwise see, removes debuffs like blindness, or exists for
	 * anarchy servers (AntiCrash, ChatCleaner, NoResourcePack, ...). FreeLook is in at the user's request (2026-12-13);
	 * Hypixel has asked PvP clients to turn freelook off there, so it is the module here a server may object to.
	 * RearView too, at the user's request (Badlion ships the same idea as BehindYou).
	 * <p>Left out though harmless-looking: AutoSprint (Omni, Keep Sprint; ToggleSprint replaces it), NoRender
	 * (removes blindness, darkness, nausea),
	 * Jello NameTags and ESP, GamePlay (AutoL), Waypoints (its Unspawn Positions tracks players).
	 */
	public static List<Module> createLegit() {
		List<Module> modules = new ArrayList<>();

		// HUD and GUI.
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ActiveMods());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.BrainFreeze());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.Compass());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.Coords());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.CPSCounter());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.MusicParticles());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.KeyStrokes());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHUD());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ServerInfoHUD());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.ShulkerInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ItemHighlight());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.TabGUI());
		// Jello HUD elements that are information only (lane M4, docs/HUD_ELEMENTS.md; Danger Radar is left out: it shows
		// mobs and players through walls)
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.TargetCard());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.DurabilityHalo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.hud.SpawnProofing());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.LookInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.MiniInventory());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.Speedometer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.DayCounter());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.Direction());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.info.ToggleSneak());

		// PvP feel.
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.HitSounds());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.OldHitting());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.ToggleSprint());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NoHurtCam());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.LowFire());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Zoom());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.CustomFOV());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Fullbright());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.FreeLook());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.RearView());

		// Cosmetic and quality of life.
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.ItemPhysics());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Cape());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Streaming());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.NameProtect());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.DVDSimulator());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Blur());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.BetterTab());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.ChestContents());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.BlockSelection());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Weather());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Timeline());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.DiscordPresence());

		// PvP-client HUDs (lane PVP-HUD)
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Fps());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Ping());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Memory());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Clock());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.ServerAddress());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Playtime());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Stopwatch());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.PackDisplay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Saturation());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.ArmorStatus());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.PotionStatus());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.ItemCounter());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.pvp.Cooldowns());

		// Combat info and hit visuals (lane PVP-COMBAT)
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.ReachDisplay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.ComboCounter());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.PvpInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.MouseStrokes());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.TntCountdown());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.HitColor());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.Hitbox());

		// Visuals (lane PVP-VISUALS)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.Crosshair());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ParticleChanger());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.GlintColorizer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ShinyPots());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.FlatItems());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ClearGlass());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.MotionBlur());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.FogCustomizer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ColorSaturation());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.ChunkBorders());

		// Vanilla HUD tweaks and the fair NoRender subset (lane PVP-TWEAKS)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.BossBarTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.OverlaysTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.NameTagTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.ItemCustomizer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.tweaks.BetterSounds());

		// Chat and Hypixel (lane PVP-CHAT)
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatTweaks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.ToggleChat());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoGG());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoFriend());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoTip());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.Quickplay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.BedwarsHud());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.LevelHead());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.TeamView());

		// Quality of life (lane PVP-QOL)
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.BlockInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.InventorySearch());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.ScrollableTooltips());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.Snaplook());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.MinimalBobbing());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.AntiBreakingTools());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.SmartDisconnect());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.UnfocusedFPS());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.qol.BorderlessFullscreen());

		// Replay recorder and experimental viewer (lane PVP-REPLAY)
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.replay.Replay());

		// Render wave (lane j6-render, 2026-12-16): Ambience, the PvP clients' "custom sky" (cosmetic, client side)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.Ambience());
		// Settings-only PvP-client modules (lane j6-legit-modules): FPS toggles, mob size, visible-ore outlines, despawn flash,
		// auto perspective, AFK camera, shield sounds, AutoBoop. Particle Changer (above) got the particle multiplier.
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.EntityToggles());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.MobSize());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.OreOutlines());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.DespawnFlash());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.AutoPerspective());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.AfkCamera());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.ShieldSounds());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.hypixel.AutoBoop());
		// Damage numbers and Mace HUD (lane HUD-TRIO)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.pvp.DamageNumbers());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.MaceHud());
		// Jello Legit visuals (lane j6-legit-visuals): combat feedback and world overlays. Crosshair (above) got the
		// attack indicator looks. Also in Jello Legit.
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.LowHealth());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.HitMarkers());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.DamageDirection());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.HeightLimit());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.UhcOverlay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.LootBeams());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.legit.SpeechBubbles());
		// Legit HUD items (lane j6-legit-hud): held item, F3, horse stats, system use, pickups, hearts, jump reset
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.HeldItemInfo());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.F3Customizer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.HorseStats());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.SystemResources());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.PickupTracker());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.legit.CompactHearts());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.pvp.JumpReset());
		// Jello only (lane j6-combat, legit-allow boards 15-16): Surround, locked and off unless allowed per server
		// (LegitAllowance). The other crystal modules are not in Jello Legit at all.
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.crystal.Surround());
		// B5-HUD begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.ChargeMeter());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.Captions());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5hud.FlightHud());
		// B5-HUD end
		// B5-SCREENS begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.DeathRecap());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeFinder());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.b5screens.PlayerMenu());
		// B5-SCREENS end
		// B5-CHAT begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatTabs());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.b5chat.CoordGuard());
		// B5-CHAT end
		// B5-RENDER begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayers3D());
		// B5-RENDER end
		// B5-QOL begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.ServerProfiles());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMove());
		modules.add(new com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale());
		// B5-QOL end
		// B5-WORLD begin (beta 5 module lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.b5.PortalLinker());
		// B5-WORLD end
		// B5-COMBAT begin (beta 5 module lane; only that lane writes between these lines)
		// B5-COMBAT end
		// B5-EXTRA begin (beta 5 extra modules; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.EntityCulling());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.RedstoneLens());
		// B5-EXTRA end
		// B5-FIXES begin (beta 5 module-fixes lane; only that lane writes between these lines)
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.Marker());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.SmoothCamera());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.j6.AspectRatio());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopNotify());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.BiomeHud());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.KeybindsHud());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.TextHud());
		modules.add(new com.mentalfrostbyte.jello.module.impl.gui.jello.panel.GraphsHud());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.PortalGui());
		// B5-FIXES end

		return modules;
	}
}

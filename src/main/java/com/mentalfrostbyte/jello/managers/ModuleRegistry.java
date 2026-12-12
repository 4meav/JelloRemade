package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Every module, in the old {@code ModuleManager.register(ClientMode)} order: the Jello-only and Classic-only
 * modules, then the shared ones (registered in every mode, as upstream), then {@code PortalGui} (in upstream's
 * source but never registered; research 07 lists it as the P1 "Portals") and the new parity modules of
 * research 07 §B. Fully-qualified names because several classes share a simple name (ESP, TabGUI, ActiveMods).
 * <p>Not registered (plan §2): excluded as abusive Jargon, PortalGodMode, ServerCrasher, Spammer, StaffRepealer;
 * dropped Auto32k, ChatFilter, FPSBooster, FakeLag, FastBow, GameIdler, InfiniteAura, KillAuraOG, Regen. Upstream registered GamePlay twice; it is listed once.
 * <p>Owners: docs/MODULE_OWNERSHIP.md. Every module is a {@code @InDevelopment} stub until its lane ports it.
 */
public final class ModuleRegistry {
	private ModuleRegistry() {
	}

	/** Creates a fresh instance of every module available in {@code mode}. */
	public static List<Module> create(ClientMode mode) {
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
		}

		if (mode == ClientMode.CLASSIC) {
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.classic.TabGUI());
			modules.add(new com.mentalfrostbyte.jello.module.impl.gui.classic.ActiveMods());
			modules.add(new com.mentalfrostbyte.jello.module.impl.render.classic.ESP());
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
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Freecam());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.ChestESP());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.Cape());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Weather());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.AntiVanish());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Timer());
		modules.add(new com.mentalfrostbyte.jello.module.impl.combat.InteractRange());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Disabler());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.FastBreak());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.FastPlace());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.Nuker());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.CakeEater());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.NewChunks());
		modules.add(new com.mentalfrostbyte.jello.module.impl.world.AntiCactus());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.GamePlay());
		modules.add(new com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner());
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
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.LightOverlay());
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
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.BossBarStack());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.CustomFOV());
		modules.add(new com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger());

		return modules;
	}
}

package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.GamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.miniblox.AutoBuy;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.logger.TimedMessage;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * GamePlay on Miniblox (a browser game, reached from Java through a translation-layer proxy): skywars AutoVote,
 * AutoL on kill lines, friend-request accept, Auto Join and AutoGG on "Click here to play again", and AutoBuy.
 * <p>"Compatibility" reads system lines only (the archived translation layer sent kill lines that way); otherwise
 * player chat lines count too, as upstream's {@code ChatType.CHAT}.
 */
public class MinibloxGamePlay extends Module {
	private static final String[] KILL_LINES = {
		"was slain by ", "burned to death while fighting ", "was shot by ", "burnt to a crisp while fighting ",
		"couldn't fly while escaping ", "thought they could survive in the void while escaping ",
		"fell to their death while escaping ", "died in the void while escaping "
	};

	private final BooleanSetting friendAccept;
	private final BooleanSetting autoVote;
	private final BooleanSetting compatibility;
	private final BooleanSetting useCustomUsername;
	private final InputSetting username;
	private final ModeSetting voteMode;
	private final BooleanSetting autoBuyEnabled;
	private final AutoBuy autoBuy;

	public MinibloxGamePlay() {
		super(ModuleCategory.MISC, "Miniblox", "Gameplay for Miniblox");
		this.registerSetting(this.friendAccept = new BooleanSetting("FriendAccept", "Automatically accept friend requests", false));
		this.registerSetting(this.autoVote = new BooleanSetting("AutoVote", "Automatically vote on the skywars gamemode poll", true));
		this.registerSetting(this.compatibility = new BooleanSetting("Compatibility",
			"Makes GamePlay compatible with the archived Miniblox Translation Layer by 7GrandDadPGN", false));
		this.registerSetting(this.useCustomUsername = new BooleanSetting("Use custom username",
			"Check this custom username instead of your session/Minecraft account's username?", false));
		this.registerSetting(this.username = new InputSetting("Username (if custom username enabled)", "Your Miniblox username", ""));
		this.registerSetting(this.voteMode = new ModeSetting("Mode", "Mode to vote on Skywars", "Insane (2)", "Normal (1)", "Insane (2)"));
		this.registerSetting(this.autoBuyEnabled = new BooleanSetting("AutoBuy", "Automatically buys stuff", false));
		BooleanSetting armor = new BooleanSetting("Armor", "Buy & Upgrade armor?", true);
		BooleanSetting chainmailArmor = new BooleanSetting("Chainmail Armor", "", false);
		BooleanSetting ironArmor = new BooleanSetting("Iron Armor", "", true);
		BooleanSetting diamondArmor = new BooleanSetting("Diamond Armor", "", true);
		BooleanSetting sword = new BooleanSetting("Sword", "Buy & Upgrade swords?", true);
		BooleanSetting stoneSword = new BooleanSetting("Stone Sword", "Stone", false);
		BooleanSetting ironSword = new BooleanSetting("Iron Sword", "Iron", true);
		BooleanSetting diamondSword = new BooleanSetting("Diamond Sword", "Diamond", true);
		BooleanSetting upgrades = new BooleanSetting("Upgrades", "Buy upgrades?", true);
		BooleanSetting sharpness = new BooleanSetting("Sharpness", "", true);
		BooleanSetting protection = new BooleanSetting("Protection", "", true);
		BooleanSetting haste = new BooleanSetting("Haste", "", true);
		BooleanSetting healPool = new BooleanSetting("Heal Pool", "", true);
		BooleanSetting forge = new BooleanSetting("Forge", "", true);
		for (BooleanSetting setting : new BooleanSetting[]{armor, chainmailArmor, ironArmor, diamondArmor, sword, stoneSword, ironSword,
			diamondSword, upgrades, sharpness, protection, haste, healPool, forge}) {
			this.registerSetting(setting);
		}
		this.autoBuy = new AutoBuy(armor, chainmailArmor, ironArmor, diamondArmor, sword, stoneSword, ironSword, diamondSword,
			upgrades, sharpness, protection, haste, healPool, forge);
	}

	private GamePlay parent() {
		return (GamePlay) this.access();
	}

	@EventTarget
	public void onWorldLoad(EventLoadWorld event) {
		this.autoBuy.onWorldLoad();
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.autoBuyEnabled.getCurrentValue()) {
			this.autoBuy.onTick();
		}
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (mc.player == null) {
			return;
		}
		Component message = GamePlayChat.systemChat(event.packet);
		if (message == null && !this.compatibility.getCurrentValue()) {
			message = GamePlayChat.playerChat(event.packet);
		}
		if (message != null) {
			Component line = message;
			mc.execute(() -> this.onChat(line));
		}
	}

	private void onChat(Component message) {
		if (mc.player == null || !this.isEnabled()) {
			return;
		}
		GamePlay parent = this.parent();
		String text = message.getString().replaceAll("§.", "");
		String playerName = (this.useCustomUsername.getCurrentValue() ? this.username.getCurrentValue() : mc.player.getName().getString())
			.toLowerCase(Locale.ROOT);

		if (this.autoVote.getCurrentValue() && text.equals("Poll started: Choose a gamemode")) {
			GamePlayChat.send("Normal (1)".equals(this.voteMode.getCurrentValue()) ? "/vote 1" : "/vote 2");
		}

		if (parent.getBooleanValueFromSettingName("AutoL")) {
			String lower = text.toLowerCase(Locale.ROOT);
			boolean kill = lower.contains("has been eliminated by") && lower.endsWith(playerName + "!");
			for (String line : KILL_LINES) {
				kill |= lower.contains(line + playerName);
			}
			if (kill) {
				parent.processAutoLMessage(text);
			}
		}

		if (this.friendAccept.getCurrentValue() && text.contains("[ACCEPT] - [DENY] - [IGNORE]")) {
			for (String command : GamePlayChat.runCommands(message)) {
				if (command.contains("/f accept")) {
					GamePlayChat.send(command);
				}
			}
		}

		if (text.contains("Click here to play again")) {
			if (parent.getBooleanValueFromSettingName("Auto Join")) {
				for (String command : GamePlayChat.runCommands(message)) {
					parent.updateTimedMessage(new TimedMessage(command, (long) parent.getNumberValueBySettingName("Auto Join delay") * 1000L));
				}
			}
			if (parent.getBooleanValueFromSettingName("AutoGG")) {
				parent.initializeAutoL();
			}
		}
	}
}

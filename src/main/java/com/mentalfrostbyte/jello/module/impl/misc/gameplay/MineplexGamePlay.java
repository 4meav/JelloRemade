package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.GamePlay;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * GamePlay on Mineplex: AutoL on "killed by &lt;you&gt;" lines, AutoGG five seconds after "&lt;Team&gt; won the game!".
 * <p>Fixes vs upstream: AutoGG was read from this mode, which has no such setting, so it never fired; it is the
 * parent's. The timer is started when a win is seen (upstream never started it).
 */
public class MineplexGamePlay extends Module {
	private static final String[] TEAMS = {"Green", "Red", "Blue", "Yellow"};
	private final TimerUtil timer = new TimerUtil();
	private boolean foundTeam;

	public MineplexGamePlay() {
		super(ModuleCategory.MISC, "Mineplex", "Gameplay for Mineplex");
	}

	private GamePlay parent() {
		return (GamePlay) this.access();
	}

	@Override
	public void onEnable() {
		this.foundTeam = false;
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		Component message = GamePlayChat.systemChat(event.packet);
		if (message != null && mc.player != null) {
			mc.execute(() -> this.onChat(message.getString()));
		}
	}

	private void onChat(String text) {
		if (mc.player == null || !this.isEnabled()) {
			return;
		}
		GamePlay parent = this.parent();
		String playerName = mc.player.getName().getString().toLowerCase(Locale.ROOT);
		if (parent.getBooleanValueFromSettingName("AutoL") && text.toLowerCase(Locale.ROOT).contains("killed by " + playerName + " ")) {
			parent.processAutoLMessage(text);
		}
		for (String team : TEAMS) {
			if (text.equals(team + " won the game!")) {
				this.timer.reset();
				this.timer.start();
				this.foundTeam = true;
			}
		}
	}

	@EventTarget
	public void onWorldLoad(EventLoadWorld event) {
		this.foundTeam = false;
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.foundTeam && this.timer.getElapsedTime() > 5000L) {
			this.foundTeam = false;
			this.timer.reset();
			if (this.parent().getBooleanValueFromSettingName("AutoGG")) {
				this.parent().initializeAutoL();
			}
		}
	}
}

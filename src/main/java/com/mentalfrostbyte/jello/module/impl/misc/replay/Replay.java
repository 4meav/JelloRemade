package com.mentalfrostbyte.jello.module.impl.misc.replay;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;

/**
 * Replay (Jello and Jello Legit). While on, every server you join is recorded to {@code sigma5/replays/} as raw clientbound
 * packets plus a 20 Hz sample of your own movement; recording is passive (nothing is changed or delayed) and the disk
 * work happens on its own thread. A recording starts at the connection's configuration phase, so turn the module on
 * <i>before</i> joining. Watching them back is the "Replays" screen (bind a key to it in the Keybind Manager); the
 * viewer is experimental.
 */
public class Replay extends Module {
	public Replay() {
		super(ModuleCategory.MISC, "Replay", "Records your multiplayer sessions (turn it on before joining) so you can watch them back from the Replays screen");
		this.registerSetting(new BooleanSetting("Notifications", "Tell you when a recording starts and when it is saved", true));
		ReplayRecorder.install();
		ReplayPlayback.install();
		ReplayRecorder.setNotifications(() -> this.getBooleanValueFromSettingName("Notifications"));
	}

	@Override
	public void onEnable() {
		ReplayRecorder.setArmed(true);
		if (mc.getConnection() != null && !ReplayPlayback.isActive() && this.getBooleanValueFromSettingName("Notifications")
				&& Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification("Replay", JelloText.t("modtext.replay.startsNext", "Recording starts with your next server join")));
		}
	}

	@Override
	public void onDisable() {
		ReplayRecorder.setArmed(false);
	}
}

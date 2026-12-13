package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Team View: a small marker in the team's colour above teammates (players on the same scoreboard team as you) so
 * teams are easy to tell apart. It is drawn as a line of the name tag: only for players whose name tag vanilla shows,
 * and it is depth tested, so it never shows through walls.
 */
public class TeamView extends Module {
	private static final String[] SYMBOLS = {"▼", "◆", "●", "★"};

	public TeamView() {
		super(ModuleCategory.RENDER, "Team View", "Colored marker above your teammates");
		this.registerSetting(new ModeSetting("Marker", "Shape of the marker", "Arrow", "Arrow", "Diamond", "Dot", "Star"));
	}

	/** The module when it is registered and enabled, else null. */
	public static @Nullable TeamView active() {
		TeamView module = Client.getInstance().getModule(TeamView.class);
		return module != null && module.isEnabled() ? module : null;
	}

	/** The marker for {@code entity}, or null when it is not a teammate. Render thread. */
	public @Nullable Component markerFor(Entity entity) {
		if (!(entity instanceof Player player) || player == mc.player || mc.player == null) {
			return null;
		}
		if (player.getTeam() == null || !player.getTeam().equals(mc.player.getTeam())) {
			return null;
		}
		int index = ((ModeSetting) this.settingMap.get("Marker")).getModeIndex();
		int color = player.getTeamColor();
		return Component.literal(SYMBOLS[Math.min(index, SYMBOLS.length - 1)])
			.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color & 0xFFFFFF)));
	}
}

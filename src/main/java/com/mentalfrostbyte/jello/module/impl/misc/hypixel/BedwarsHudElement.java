package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The Bed Wars HUD panel: a dark rounded card with the resources row, one line per team and the team upgrades. */
final class BedwarsHudElement implements HudColumn.Member {
	static final String ID = "pvp.bedwars";
	private static final int WIDTH = 190;
	private static final int PAD = 10;
	private static final int ICON = 20;
	private static final int ROW = 20;
	private static final int TEXT = RenderUtil2.applyAlpha(-1, 0.92F);
	private static final int DIM = RenderUtil2.applyAlpha(-1, 0.6F);
	private static final int GOOD = 0xFF55FF55;
	private static final int BAD = 0xFFFF5555;

	private final BedwarsHud module;

	BedwarsHudElement(BedwarsHud module) {
		this.module = module;
	}

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String displayName() {
		return "Bed Wars";
	}

	@Override
	public boolean hideInDebug() {
		return true;
	}

	@Override
	public boolean isVisible() {
		return this.module.isActiveInGame();
	}

	@Override
	public Size size() {
		return new Size(WIDTH, this.height(this.module.teams().size(), this.module.upgrades().size()));
	}

	private int height(int teams, int upgrades) {
		int height = PAD + ROW;
		if (this.module.getBooleanValueFromSettingName("Resources")) {
			height += ICON + 8;
		}
		if (this.module.getBooleanValueFromSettingName("Teams") && teams > 0) {
			height += teams * ROW - 2 + 8;
		}
		if (this.module.getBooleanValueFromSettingName("Upgrades") && upgrades > 0) {
			height += upgrades * ROW - 2 + 8;
		}
		return height + PAD - 4;
	}

	@Override
	public void render(float partialTicks) {
		this.draw(this.module.iron(), this.module.gold(), this.module.diamonds(), this.module.emeralds(), this.module.teams(), this.module.upgrades());
	}

	@Override
	public void renderPreview(float partialTicks) {
		this.draw(64, 12, 3, 1,
			List.of(new BedwarsHud.TeamStatus('R', "Red", "✓", true), new BedwarsHud.TeamStatus('B', "Blue", "2", false),
				new BedwarsHud.TeamStatus('G', "Green", "✗", false)),
			Map.of("Sharpened Swords", "Sharpened Swords", "Reinforced Armor", "Reinforced Armor II"));
	}

	private void draw(int iron, int gold, int diamonds, int emeralds, List<BedwarsHud.TeamStatus> teams, Map<String, String> upgrades) {
		TrueTypeFont font = ResourceRegistry.JelloLightFont18;
		int height = this.height(teams.size(), upgrades.size());
		RenderUtil.drawRoundedRect(0.0F, 0.0F, (float) WIDTH, (float) height, 8.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F));
		int y = PAD - 2;
		RenderUtil.drawString(ResourceRegistry.JelloLightFont20, (float) PAD, (float) y, "Bed Wars", TEXT);
		y += ROW;

		if (this.module.getBooleanValueFromSettingName("Resources")) {
			ItemStack[] icons = {new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.DIAMOND), new ItemStack(Items.EMERALD)};
			int[] counts = {iron, gold, diamonds, emeralds};
			int column = (WIDTH - PAD * 2) / 4;
			for (int i = 0; i < icons.length; i++) {
				int x = PAD + i * column;
				RenderUtil.renderItem(icons[i], x, y, ICON, ICON);
				RenderUtil.drawString(font, (float) (x + ICON + 3), (float) (y + 1), Integer.toString(counts[i]), TEXT);
			}
			y += ICON + 8;
		}

		if (this.module.getBooleanValueFromSettingName("Teams") && !teams.isEmpty()) {
			for (BedwarsHud.TeamStatus team : teams) {
				RenderUtil.drawString(font, (float) PAD, (float) y, team.letter() + " " + team.name() + (team.you() ? " (you)" : ""), teamColor(team.letter()));
				String state = team.bedAlive() ? "Bed" : team.eliminated() ? "Out" : team.state() + " left";
				int color = team.bedAlive() ? GOOD : team.eliminated() ? DIM : BAD;
				RenderUtil.drawString(font, (float) (WIDTH - PAD - font.getWidth(state)), (float) y, state, color);
				y += ROW;
			}
			y += 6;
		}

		if (this.module.getBooleanValueFromSettingName("Upgrades") && !upgrades.isEmpty()) {
			List<String> lines = new ArrayList<>(upgrades.values());
			for (String line : lines) {
				RenderUtil.drawString(font, (float) PAD, (float) y, line, DIM);
				y += ROW;
			}
		}
	}

	private static int teamColor(char letter) {
		return switch (letter) {
			case 'R' -> 0xFFFF5555;
			case 'B' -> 0xFF5555FF;
			case 'G' -> 0xFF55FF55;
			case 'Y' -> 0xFFFFFF55;
			case 'A' -> 0xFF55FFFF;
			case 'W' -> 0xFFFFFFFF;
			case 'P' -> 0xFFFF55FF;
			default -> 0xFFAAAAAA;
		};
	}
}

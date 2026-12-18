package com.mentalfrostbyte.jello.module.impl.world.workstation;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;

/**
 * Renames items while an anvil is open (Jello 6, lane j6-world): every item in "Items" that does not have the name yet
 * goes in the anvil, gets the name and comes back out, while you have the levels for it. Name tags are the default, for
 * AutoNametag.
 */
public class AutoRename extends Module {
	private static final int NO_RESULT_TICKS = 30;

	private final InputSetting name;
	private final ItemListSetting items;
	private final NumberSetting<Float> delay;

	private final Set<Item> skipped = new HashSet<>();
	private int containerId = -1;
	private int cooldown;
	private int waitTicks;
	private boolean warnedLevels;

	public AutoRename() {
		super(ModuleCategory.WORLD, "AutoRename", "Renames items while an anvil is open");
		this.registerSetting(this.name = new InputSetting("Name", "The new name", "Jello"));
		this.registerSetting(this.items = new ItemListSetting("Items", "Items to rename", Items.NAME_TAG));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between clicks", 3.0F, 1.0F, 20.0F, 1.0F));
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gameMode == null || !(player.containerMenu instanceof AnvilMenu menu)) {
			this.containerId = -1;
			return;
		}
		String wantedName = this.name.getCurrentValue().trim();
		if (wantedName.isEmpty()) {
			return;
		}
		if (wantedName.length() > AnvilMenu.MAX_NAME_LENGTH) {
			wantedName = wantedName.substring(0, AnvilMenu.MAX_NAME_LENGTH);
		}
		if (menu.containerId != this.containerId) {
			this.containerId = menu.containerId;
			this.skipped.clear();
			this.warnedLevels = false;
			this.cooldown = Math.round(this.delay.getCurrentValue());
		}
		if (this.cooldown > 0) {
			this.cooldown--;
			return;
		}
		if (!menu.getCarried().isEmpty()) {
			return;
		}
		int delayTicks = Math.round(this.delay.getCurrentValue());

		ItemStack result = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
		if (!result.isEmpty() && wantedName.equals(result.getHoverName().getString())) {
			if (player.getAbilities().instabuild || player.experienceLevel >= menu.getCost()) {
				MenuSlots.quickMove(menu, player, AnvilMenu.RESULT_SLOT);
				this.cooldown = delayTicks;
				this.waitTicks = 0;
			} else if (!this.warnedLevels) {
				this.warnedLevels = true;
				WorldActions.chat(this.getName(), JelloText.t("modtext.autorename.needsLevels", "needs {0} levels", menu.getCost()));
			}
			return;
		}

		ItemStack input = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		if (input.isEmpty()) {
			this.waitTicks = 0;
			String target = wantedName;
			int slot = MenuSlots.findInInventory(menu, player, stack -> this.items.contains(stack.getItem())
					&& !this.skipped.contains(stack.getItem()) && !target.equals(stack.getHoverName().getString()));
			if (slot != -1) {
				MenuSlots.quickMove(menu, player, slot);
				this.cooldown = delayTicks;
			}
			return;
		}

		// An item is in: (re)send the name until the result shows it.
		menu.setItemName(wantedName);
		player.connection.send(new ServerboundRenameItemPacket(wantedName));
		this.cooldown = delayTicks;
		if (++this.waitTicks > NO_RESULT_TICKS / Math.max(1, delayTicks)) {
			this.skipped.add(input.getItem());
			MenuSlots.quickMove(menu, player, AnvilMenu.INPUT_SLOT);
			this.waitTicks = 0;
		}
	}
}

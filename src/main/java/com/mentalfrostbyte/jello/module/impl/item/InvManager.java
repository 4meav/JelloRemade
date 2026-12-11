package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractSkullBlock;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.Locale;

/**
 * InvManager: keeps the best weapon in hotbar slot 1, optionally sorts the best pickaxe/axe/hoe into slots 2-4, equips
 * a shield, and throws out junk, one click per "Delay". It keeps its 1.16 name and ClickGUI row (parity decision);
 * "InventoryTweaks", its name in earlier builds of this client, is a config alias.
 * <p>Port notes (upstream {@code module.impl.item.InvManager}):
 * <ul>
 *   <li>Item kinds come from tags and data components ({@code ItemTags.SWORDS/PICKAXES/...}, EQUIPPABLE, FOOD) instead of
 *       {@code SwordItem}/{@code ToolItem}/{@code ArmorItem}; upstream's English-name substring tests are item-id tests.</li>
 *   <li>One click per tick at most. Upstream throttled the weapon slot with a millisecond timer compared against a tick
 *       count (so it hardly waited); every action now waits "Delay" seconds since the last inventory click.</li>
 *   <li>Shovels count as tools (the best one is kept, like pickaxes, axes and hoes); upstream threw every shovel away.</li>
 *   <li>Auto Shield SWAPs the shield into the offhand; upstream picked it up and clicked slot 45 a tick later.</li>
 *   <li>Armor is junk only when it does not beat the worn piece and every worn piece is already the best;
 *       an elytra is never armor junk.</li>
 *   <li>"Clean Type" and "Fake Items" were not read upstream either; they stay so configs load.</li>
 *   <li>FakeInv: the 1.11 "open inventory" packet is gone; after the last click a close packet is sent, as upstream.</li>
 * </ul>
 */
public class InvManager extends Module {
    /** Menu slots of hotbar slots 1-4: weapon, then the "Organize" pickaxe, axe and hoe (upstream field23654-23657). */
    private static final int WEAPON_SLOT = 36;
    private static final int PICKAXE_SLOT = 37;
    private static final int AXE_SLOT = 38;
    private static final int HOE_SLOT = 39;

    /** Upstream's junk names, as item-id fragments ("dyePowder" never matched upstream and is left out). */
    private static final List<String> JUNK_ID_PARTS = List.of(
            "tnt", "stick", "egg", "string", "cake", "mushroom", "flint", "feather", "bucket", "chest", "snow", "fish",
            "enchant", "experience_bottle", "shears", "anvil", "torch", "seeds", "leather", "sugar_cane", "music_disc",
            "glass_bottle", "slime_ball", "gunpowder", "piston"
    );

    private boolean fakeInventoryUsed;

    public InvManager() {
        super(ModuleCategory.ITEM, "InvManager", "Drops all useless items from your inventory");
        this.addLegacyName("InventoryTweaks");
        this.registerSetting(new ModeSetting("Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
        this.registerSetting(new NumberSetting<Float>("Delay", "Inventory clicks delay", 0.3F, 0.01F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<Float>("Block Cap", "Maximum blocks.", 150.0F, 0.0F, 256.0F, 10.0F));
        this.registerSetting(new ModeSetting("Clean Type", "Clean type", 0, "Skywars", "All"));
        this.registerSetting(new BooleanSetting("Fake Items", "Bypass for fake items (AAC).", false));
        this.registerSetting(new BooleanSetting("Cleaner", "Cleans your inventory.", true));
        this.registerSetting(new BooleanSetting("Sword", "Keeps only sword as weapon.", true));
        this.registerSetting(new ModeSetting("Tools", "How tools are handled.", 0, "Keep", "Organize", "Throw"));
        this.registerSetting(new BooleanSetting("Archery", "Cleans bows and arrows.", true));
        this.registerSetting(new BooleanSetting("Food", "Cleans food. Keeps Golden Apples.", false));
        this.registerSetting(new BooleanSetting("Heads", "Cleans Heads.", false));
        this.registerSetting(new BooleanSetting("Auto Shield", "Automatically equip shields for 1.9+.", false));
    }

    @Override
    public void onEnable() {
        this.fakeInventoryUsed = false;
    }

    @Override
    public void onDisable() {
        this.closeFakeInventory();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || AutoArmor.busy) {
            return;
        }

        String mode = this.getStringSettingValueByName("Mode");
        int delayTicks = (int) (this.getNumberValueBySettingName("Delay") * 20.0F);
        if (!ItemModuleUtil.canUseInventory(mode) || ItemModuleUtil.ticksSinceClick() < Math.max(1, delayTicks)) {
            return;
        }

        if (this.act()) {
            this.fakeInventoryUsed = ItemModuleUtil.MODE_FAKE_INV.equals(mode);
        } else {
            this.closeFakeInventory();
        }
    }

    /** At most one click: weapon slot, tool slots ("Organize"), shield, then the cleaner. */
    private boolean act() {
        boolean swordsOnly = this.getBooleanValueFromSettingName("Sword");
        if (this.sortWeapon(swordsOnly)) {
            return true;
        }

        if (this.getStringSettingValueByName("Tools").equals("Organize")
                && (this.sortTool(PICKAXE_SLOT, ItemTags.PICKAXES, swordsOnly) || this.sortTool(AXE_SLOT, ItemTags.AXES, swordsOnly)
                || this.sortTool(HOE_SLOT, ItemTags.HOES, swordsOnly))) {
            return true;
        }

        if (this.getBooleanValueFromSettingName("Auto Shield") && this.equipShield()) {
            return true;
        }

        if (this.getBooleanValueFromSettingName("Cleaner")) {
            InventoryMenu menu = mc.player.inventoryMenu;
            for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
                ItemStack stack = menu.getSlot(slot).getItem();
                if (!stack.isEmpty() && this.isJunk(stack, slot)) {
                    InvManagerUtil.clickSlot(slot);
                    return true;
                }
            }
        }
        return false;
    }

    /** Upstream method16432: the best weapon goes to hotbar slot 1 unless that slot already holds a best weapon. */
    private boolean sortWeapon(boolean swordsOnly) {
        InventoryMenu menu = mc.player.inventoryMenu;
        ItemStack held = menu.getSlot(WEAPON_SLOT).getItem();
        if (!held.isEmpty() && ItemModuleUtil.weaponScore(held) > 0.0F && ItemModuleUtil.isBestWeapon(held, swordsOnly)) {
            return false;
        }

        for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (slot != WEAPON_SLOT && !stack.isEmpty() && ItemModuleUtil.weaponScore(stack) > 0.0F
                    && ItemModuleUtil.isBestWeapon(stack, swordsOnly)) {
                InvManagerUtil.clickSlot(slot, WEAPON_SLOT - InventoryMenu.USE_ROW_SLOT_START);
                return true;
            }
        }
        return false;
    }

    /** Upstream method16438-16440: the best tool of {@code kind} goes to {@code target} unless one is already there. */
    private boolean sortTool(int target, TagKey<Item> kind, boolean swordsOnly) {
        InventoryMenu menu = mc.player.inventoryMenu;
        ItemStack held = menu.getSlot(target).getItem();
        if (held.is(kind) && ItemModuleUtil.isBestToolOfKind(held)) {
            return false;
        }

        for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (slot != target && slot != WEAPON_SLOT && stack.is(kind) && ItemModuleUtil.isBestToolOfKind(stack)
                    && !ItemModuleUtil.isBestWeapon(stack, swordsOnly)) {
                InvManagerUtil.clickSlot(slot, target - InventoryMenu.USE_ROW_SLOT_START);
                return true;
            }
        }
        return false;
    }

    /** Auto Shield: a shield from the inventory into an empty offhand. */
    private boolean equipShield() {
        if (!mc.player.getOffhandItem().isEmpty()) {
            return false;
        }

        InventoryMenu menu = mc.player.inventoryMenu;
        for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
            if (menu.getSlot(slot).getItem().is(Items.SHIELD)) {
                InvManagerUtil.clickSlot(slot, Inventory.SLOT_OFFHAND);
                return true;
            }
        }
        return false;
    }

    /** Upstream method16434: whether the stack in menu {@code slot} should be thrown out. */
    private boolean isJunk(ItemStack stack, int slot) {
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (name.contains("(right click)") || name.contains("(clique direito)") || name.contains("(click derecho)")
                || name.contains("§k||")) {
            return false; // server menu items
        }

        boolean swordsOnly = this.getBooleanValueFromSettingName("Sword");
        if (ItemModuleUtil.weaponScore(stack) > 0.0F && ItemModuleUtil.isBestWeapon(stack, swordsOnly)) {
            return false;
        }
        if (stack.is(Items.SHIELD) && this.getBooleanValueFromSettingName("Auto Shield")) {
            return false;
        }
        if (!this.getStringSettingValueByName("Tools").equals("Throw") && ItemModuleUtil.isBestToolOfKind(stack)) {
            return false;
        }

        EquipmentSlot armorSlot = ItemModuleUtil.armorSlot(stack);
        if (armorSlot != null && !ItemModuleUtil.isElytra(stack)) {
            return this.isJunkArmor(stack, armorSlot);
        }

        if (stack.getItem() instanceof BlockItem blockItem
                && (BlockUtil.blocksToNotPlace.contains(blockItem.getBlock()) || this.placeableBlockCount() > (int) this.getNumberValueBySettingName("Block Cap"))) {
            return true;
        }
        if (stack.is(Items.WATER_BUCKET) || stack.is(Items.BUCKET)) {
            // AutoMLG (lane M2; may have become a NoFall mode) keeps one. Looked up by name on purpose.
            Module autoMlg = ItemModuleUtil.findModule("AutoMLG");
            if (autoMlg != null && autoMlg.isEnabled()) {
                return this.count(stack.getItem()) > 1;
            }
        }
        if ((stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION))
                && ItemModuleUtil.hasNegativeEffects(stack)) {
            return true;
        }
        if (stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
            return false;
        }
        if (stack.has(DataComponents.FOOD) && this.getBooleanValueFromSettingName("Food") && !stack.is(Items.GOLDEN_APPLE)) {
            return true;
        }
        if (ItemModuleUtil.toolKind(stack) != null || stack.is(ItemTags.SWORDS)) {
            return true; // not the best of its kind (checked above)
        }
        if ((stack.is(Items.BOW) || stack.is(Items.CROSSBOW) || stack.is(ItemTags.ARROWS)) && this.getBooleanValueFromSettingName("Archery")) {
            return true;
        }
        if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof AbstractSkullBlock) {
            return this.getBooleanValueFromSettingName("Heads");
        }

        String id = ItemModuleUtil.itemPath(stack);
        if (id.contains("chest") && name.contains("collect")) {
            return false;
        }
        for (String part : JUNK_ID_PARTS) {
            if (id.contains(part)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Armor that does not beat the worn piece. While any worn piece is not the best one (AutoArmor still has work) and
     * while nothing is worn in that slot, nothing is junk.
     */
    private boolean isJunkArmor(ItemStack stack, EquipmentSlot armorSlot) {
        ItemStack worn = mc.player.getItemBySlot(armorSlot);
        if (worn.isEmpty() || ItemModuleUtil.armorScore(stack) > ItemModuleUtil.armorScore(worn)) {
            return false;
        }

        Inventory inventory = mc.player.getInventory();
        for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
            float wornScore = ItemModuleUtil.armorScore(mc.player.getItemBySlot(slot));
            for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
                ItemStack other = inventory.getItem(index);
                if (ItemModuleUtil.armorSlot(other) == slot && !ItemModuleUtil.isElytra(other)
                        && ItemModuleUtil.armorScore(other) > wornScore) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Upstream method16436: placeable blocks carried (blocks on the do-not-place list do not count). */
    private int placeableBlockCount() {
        int total = 0;
        Inventory inventory = mc.player.getInventory();
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.getItem() instanceof BlockItem blockItem && !BlockUtil.blocksToNotPlace.contains(blockItem.getBlock())) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** Upstream method16437. */
    private int count(Item item) {
        int total = 0;
        Inventory inventory = mc.player.getInventory();
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private void closeFakeInventory() {
        if (this.fakeInventoryUsed) {
            ItemModuleUtil.closeFakeInventory();
            this.fakeInventoryUsed = false;
        }
    }
}

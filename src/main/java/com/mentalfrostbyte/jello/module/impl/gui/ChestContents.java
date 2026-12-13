package com.mentalfrostbyte.jello.module.impl.gui;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.containersearch.ChestCard;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * New (no upstream code): "nearby chest contents". Looking at a container the user opened before (chest, barrel,
 * shulker box, ender chest) within reach + 2 shows a white card above it with what was inside and how long ago it was
 * seen, a dashed leader line and a soft outline on the block; remembered containers farther away (within "Tag range")
 * get a small glass tag with their most valuable item ("Value order", first is most valuable). Reads ContainerSearch's
 * container memory ({@link ContainerCache}), which records while this module is on; containers never opened show
 * nothing, and nothing is ever opened. Drawing: {@link ChestCard}.
 * <p>Off by default. Legit-safe: it only repeats what the user saw in those containers.
 */
public class ChestContents extends Module {
    public static final String VALUE_ORDER = "Value order";

    public ChestContents() {
        super(ModuleCategory.GUI, "ChestContents", "Shows what was in containers you opened when you look at them");
        this.registerSetting(new BooleanSetting("Tags", "Small tags with the best item on remembered containers nearby", true));
        this.registerSetting(new NumberSetting<Integer>("Tag range", "How far away remembered containers get a tag", 24.0F, 4.0F, 64.0F, 1.0F));
        this.registerSetting(new ItemListSetting(VALUE_ORDER, "Most valuable first; a tag shows the first of these in the container",
                defaultValueOrder()));
    }

    private static Item[] defaultValueOrder() {
        return new Item[]{Items.NETHERITE_BLOCK, Items.NETHERITE_INGOT, Items.ANCIENT_DEBRIS, Items.NETHER_STAR, Items.BEACON,
                Items.ELYTRA, Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE, Items.DIAMOND_BLOCK, Items.DIAMOND,
                Items.EMERALD_BLOCK, Items.EMERALD, Items.SHULKER_BOX, Items.ENCHANTED_BOOK, Items.GOLDEN_APPLE, Items.GOLD_BLOCK,
                Items.GOLD_INGOT, Items.IRON_BLOCK, Items.IRON_INGOT, Items.LAPIS_LAZULI, Items.REDSTONE, Items.EXPERIENCE_BOTTLE,
                Items.ENDER_PEARL, Items.COPPER_INGOT, Items.COAL};
    }

    public static @Nullable ChestContents active() {
        ChestContents module = Client.getInstance().getModule(ChestContents.class);
        return module != null && module.isEnabled() ? module : null;
    }

    @SuppressWarnings("unchecked")
    public List<Item> valueOrder() {
        return (List<Item>) this.getSettingMap().get(VALUE_ORDER).getCurrentValue();
    }

    public boolean tags() {
        return this.getBooleanValueFromSettingName("Tags");
    }

    public float tagRange() {
        return this.getNumberValueBySettingName("Tag range");
    }

    @Override
    public void initialize() {
        ContainerCache.install();
        ChestCard.install();
    }

    @Override
    public void onEnable() {
        ContainerCache.install();
        ChestCard.install();
    }

    @Override
    public void onDisable() {
        ChestCard.clear();
    }

    /** Projects the card and tags while the world matrices are active; {@link ChestCard} draws them in the HUD. */
    @EventTarget
    public void onRender3D(EventRender3D event) {
        ChestCard.project(this);
    }
}

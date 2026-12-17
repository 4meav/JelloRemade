package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * UHC Overlay (Jello Legit visuals): gold, golden apples and heads lying on the ground are drawn bigger ("Size", 1.5×
 * by default), with the same spin and bob, so a death pile reads at a glance; other drops stay as they are. Only the
 * item's model is scaled ({@code mixin.legitmods.LegitItemEntityRendererMixin}); the item, its pickup box and what is
 * hidden behind walls are untouched. "Labels" names each one with its count ("Golden Apple ×3"), and a renamed item by
 * its own name ("Golden Head").
 */
public class UhcOverlay extends Module {
    /** The module while it is on, for the item renderer mixin. */
    public static volatile @Nullable UhcOverlay active;

    private static final Set<Item> GOLD = Set.of(Items.GOLD_INGOT, Items.GOLD_NUGGET, Items.GOLD_BLOCK);
    private static final Set<Item> ORE = Set.of(Items.GOLD_ORE, Items.DEEPSLATE_GOLD_ORE, Items.NETHER_GOLD_ORE, Items.RAW_GOLD,
            Items.RAW_GOLD_BLOCK);
    private static final Set<Item> APPLES = Set.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
    private static final Set<Item> HEADS = Set.of(Items.PLAYER_HEAD, Items.ZOMBIE_HEAD, Items.SKELETON_SKULL,
            Items.WITHER_SKELETON_SKULL, Items.CREEPER_HEAD, Items.PIGLIN_HEAD, Items.DRAGON_HEAD);
    private static final double LABEL_RANGE = 24.0;

    private final NumberSetting<Float> size;
    private final BooleanSetting gold;
    private final BooleanSetting ore;
    private final BooleanSetting apples;
    private final BooleanSetting heads;
    private final BooleanSetting carrots;
    private final BooleanSetting labels;

    private final List<WorldLabels.Label> placed = new ArrayList<>();

    public UhcOverlay() {
        super(ModuleCategory.RENDER, "UHC Overlay", "Bigger gold, apples and heads on the ground");
        this.registerSetting(this.size = new NumberSetting<Float>("Size", "How much bigger, as a multiple", 1.5F, 1.1F, 3.0F, 0.1F));
        this.registerSetting(this.gold = new BooleanSetting("Gold ingots and nuggets", "Gold ingots, nuggets and blocks", true));
        this.registerSetting(this.ore = new BooleanSetting("Gold ore and raw gold", "Gold ore of every kind and raw gold", true));
        this.registerSetting(this.apples = new BooleanSetting("Golden apples", "Golden and enchanted golden apples", true));
        this.registerSetting(this.heads = new BooleanSetting("Heads", "Player heads, golden heads and mob heads", true));
        this.registerSetting(this.carrots = new BooleanSetting("Golden carrots", "Golden carrots", false));
        this.registerSetting(this.labels = new BooleanSetting("Labels", "Each one's name and count over it", true));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
        this.placed.clear();
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    private boolean picks(ItemStack stack) {
        Item item = stack.getItem();
        return GOLD.contains(item) && this.gold.getCurrentValue()
                || ORE.contains(item) && this.ore.getCurrentValue()
                || APPLES.contains(item) && this.apples.getCurrentValue()
                || HEADS.contains(item) && this.heads.getCurrentValue()
                || item == Items.GOLDEN_CARROT && this.carrots.getCurrentValue();
    }

    /** For the item renderer mixin: how big to draw this dropped item. */
    public float scaleFor(ItemStack stack) {
        return this.picks(stack) ? this.size.getCurrentValue() : 1.0F;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.placed.clear();
        if (!this.labels.getCurrentValue() || mc.player == null || mc.level == null) {
            return;
        }
        float scale = this.size.getCurrentValue();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ItemEntity item) || item.distanceTo(mc.player) > LABEL_RANGE || !this.picks(item.getItem())) {
                continue;
            }
            // just over the item's top: it bobs up to 0.2 and a big model reaches about half a block
            Vec3 anchor = item.position().add(0.0, 0.1 + 0.45 * scale, 0.0);
            float[] at = WorldLabels.project(anchor, false);
            if (at != null) {
                ItemStack stack = item.getItem();
                String text = stack.getHoverName().getString() + (stack.getCount() > 1 ? " ×" + stack.getCount() : "");
                double depth = item.distanceTo(mc.player);
                float alpha = (float) Math.min(1.0, (LABEL_RANGE - depth) / 4.0);
                this.placed.add(new WorldLabels.Label(at[0], at[1], text, 0, depth, alpha));
            }
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        WorldLabels.draw(this.placed);
    }
}

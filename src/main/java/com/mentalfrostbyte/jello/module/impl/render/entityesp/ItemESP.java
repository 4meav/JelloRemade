package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import net.minecraft.world.phys.Vec3;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.AABB;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Item ESP: a box and a name/count tag on dropped items, through walls. Stacks of the same item (same components)
 * lying within "Merge Distance" of each other share one box and one tag with the summed count. Colour is the item's
 * rarity colour (common items use "Color"), or "Color" for all. Boxes as ChestESP "Box" (filled α .14, 2 px wire),
 * tags in the NameTags style.
 */
public class ItemESP extends Module {
    /** The item model floats (bobs) above its 0.25 bounding box; the box grows up by this much to cover it. */
    private static final double ITEM_MODEL_RISE = 0.3;
    private final List<Group> lastGroups = new ArrayList<>();
    /** The camera the last groups' boxes are relative to. */
    private Vec3 lastEye;

    public ItemESP() {
        super(ModuleCategory.RENDER, "ItemESP", "Shows dropped items through walls");
        this.registerSetting(new NumberSetting("Range", "How far items are shown", 48.0F, 8.0F, 128.0F, 4.0F));
        this.registerSetting(new NumberSetting("Merge Distance", "Stacks of the same item this close share a box (0 = off)", 1.0F, 0.0F, 4.0F, 0.25F));
        this.registerSetting(new ModeSetting("Color Mode", "Rarity colours common items with Color", "Rarity", "Rarity", "Custom"));
        this.registerSetting(new ColorSetting("Color", "Box colour", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.registerSetting(new BooleanSetting("Labels", "Shows the item name and count", true));
    }

    /** One merged group: the shown stack, the summed count, how many entities it covers, its camera-relative box. */
    public record Group(ItemStack stack, int count, int entities, AABB box, int color) {
    }

    @Override
    public void onDisable() {
        this.lastGroups.clear();
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.lastGroups.clear();
        this.lastGroups.addAll(this.groups());
        this.lastEye = WorldRender.cameraPos();
        if (this.lastGroups.isEmpty()) {
            return;
        }

        GL11.glLineWidth(3.0F);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glAlphaFunc(519, 0.0F);
        for (Group group : this.lastGroups) {
            RenderUtil.render3DColoredBox(group.box(), RenderUtil.applyAlpha(group.color(), 0.14F));
            RenderUtil.renderWireframeBox(group.box(), 2.0F, RenderUtil.applyAlpha(group.color(), 0.5F));
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
    }

    /** The tags of the groups the last world pass boxed, far ones first. */
    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        if (mc.player == null || this.lastEye == null || !this.getBooleanValueFromSettingName("Labels")) {
            return;
        }
        List<Group> farFirst = new ArrayList<>(this.lastGroups);
        farFirst.sort(Comparator.comparingDouble((Group group) -> distanceSq(group.box())).reversed());
        for (Group group : farFirst) {
            AABB box = group.box();
            float scale = (float) Math.max(1.0, Math.sqrt(distanceSq(box) / 30.0));
            String caption = group.count() > 1 ? "x" + group.count() : null;
            JelloTag.billboard(event.labels, this.lastEye.x + (box.minX + box.maxX) / 2.0, this.lastEye.y + box.maxY + 0.1,
                    this.lastEye.z + (box.minZ + box.maxZ) / 2.0, scale,
                    group.stack().getHoverName().getString().replaceAll("§.", ""), caption, group.color());
        }
    }

    /** The merged groups of the last frame (dev harness check). */
    public List<Group> lastGroups() {
        return this.lastGroups;
    }

    private List<Group> groups() {
        double range = this.getNumberValueBySettingName("Range");
        List<ItemEntity> items = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof ItemEntity item && item.isAlive() && !item.getItem().isEmpty()
                    && mc.player.distanceToSqr(item) <= range * range) {
                items.add(item);
            }
        }
        List<Group> groups = new ArrayList<>();
        List<List<ItemEntity>> clusters = ItemClusters.cluster(items,
                (a, b) -> ItemStack.isSameItemSameComponents(a.getItem(), b.getItem()),
                (a, b) -> a.distanceToSqr(b), this.getNumberValueBySettingName("Merge Distance"));
        for (List<ItemEntity> cluster : clusters) {
            int count = 0;
            AABB box = null;
            for (ItemEntity item : cluster) {
                count += item.getItem().getCount();
                PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(item);
                AABB itemBox = item.getBoundingBox().move(rel.x - item.getX(), rel.y - item.getY(), rel.z - item.getZ());
                box = box == null ? itemBox : box.minmax(itemBox);
            }
            ItemStack stack = cluster.getFirst().getItem();
            AABB shown = box.inflate(0.05).expandTowards(0.0, ITEM_MODEL_RISE, 0.0);
            groups.add(new Group(stack, count, cluster.size(), shown, this.colorFor(stack)));
        }
        return groups;
    }

    private int colorFor(ItemStack stack) {
        Rarity rarity = stack.getRarity();
        if ("Custom".equals(this.getStringSettingValueByName("Color Mode")) || rarity == Rarity.COMMON) {
            return this.parseSettingValueToIntBySettingName("Color") | 0xFF000000;
        }
        return rarityColor(rarity);
    }

    /** The tooltip colour of {@code rarity} (yellow, aqua, light purple; white for common). */
    static int rarityColor(Rarity rarity) {
        return switch (rarity) {
            case UNCOMMON -> 0xFFFFFF55;
            case RARE -> 0xFF55FFFF;
            case EPIC -> 0xFFFF55FF;
            default -> 0xFFFFFFFF;
        };
    }

    private static double distanceSq(AABB cameraRelative) {
        double x = (cameraRelative.minX + cameraRelative.maxX) / 2.0;
        double y = (cameraRelative.minY + cameraRelative.maxY) / 2.0;
        double z = (cameraRelative.minZ + cameraRelative.maxZ) / 2.0;
        return x * x + y * y + z * z;
    }
}

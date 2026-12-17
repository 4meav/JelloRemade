package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Loot Beams (Jello Legit visuals): a coloured beam of light over valuable drops, by value. Purple: netherite,
 * totems and enchanted golden apples, plus enchanted gear with "Also: Enchanted gear". Cyan: diamonds. Gold: gold and
 * golden apples. Everything else gets no beam. Beams are drawn in the world and depth-tested, so a hill or a wall hides
 * them as it hides the item; labels show only where the item can be seen. Jello 6 draws a soft core with a glow and a
 * glow on the ground, Jello 5 a flat band. "Flash before despawn" blinks the beam in the item's last ten seconds, as
 * the client counts its age (from when it came into view).
 */
public class LootBeams extends Module {
    private static final String ENCHANTED = "Enchanted gear";
    private static final String NOTHING = "Nothing";
    /** {@code ItemEntity.LIFETIME}: ticks from drop to despawn. */
    private static final int LIFETIME = 6000;
    private static final int FLASH_TICKS = 200;

    private static final Set<Item> TOP = Set.of(Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE);
    private static final Set<Item> GOLD = Set.of(Items.GOLDEN_APPLE, Items.GOLD_INGOT, Items.GOLD_BLOCK);

    private final ColorSetting topColor;
    private final ColorSetting diamondColor;
    private final ColorSetting goldColor;
    private final ModeSetting also;
    private final NumberSetting<Float> height;
    private final NumberSetting<Float> range;
    private final BooleanSetting labels;
    private final BooleanSetting hideClose;
    private final BooleanSetting flash;

    private final List<WorldLabels.Label> placed = new ArrayList<>();

    public LootBeams() {
        super(ModuleCategory.RENDER, "Loot Beams", "A coloured beam over valuable drops");
        this.registerSetting(this.topColor = new ColorSetting("Netherite, totems, god apples", "The top tier's colour", 0xFFB67CFF));
        this.registerSetting(this.diamondColor = new ColorSetting("Diamonds", "The diamond tier's colour", 0xFF4FD8E8));
        this.registerSetting(this.goldColor = new ColorSetting("Gold and golden apples", "The gold tier's colour", 0xFFF5C542));
        this.registerSetting(this.also = new ModeSetting("Also", "Enchanted gear joins the top tier", ENCHANTED, ENCHANTED, NOTHING));
        this.registerSetting(this.height = new NumberSetting<Float>("Height", "How tall the beams are, in blocks", 6.0F, 2.0F, 16.0F, 0.5F));
        this.registerSetting(this.range = new NumberSetting<Float>("Range", "How far away drops get a beam, in blocks", 32.0F, 8.0F, 64.0F, 1.0F));
        this.registerSetting(this.labels = new BooleanSetting("Labels", "The item's name over its beam", true));
        this.registerSetting(this.hideClose = new BooleanSetting("Hide when close", "Fades a beam out when you stand next to it", true));
        this.registerSetting(this.flash = new BooleanSetting("Flash before despawn", "The beam blinks in the item's last ten seconds", true));
    }

    @Override
    public void onDisable() {
        this.placed.clear();
        super.onDisable();
    }

    /** The beam's colour for this stack, or 0 for none. */
    private int tier(ItemStack stack) {
        Item item = stack.getItem();
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        if (TOP.contains(item) || id.contains("netherite")) {
            return this.topColor.getCurrentValue();
        }
        if (ENCHANTED.equals(this.also.getCurrentValue()) && stack.isEnchanted() && isGear(stack)) {
            return this.topColor.getCurrentValue();
        }
        if (id.contains("diamond")) {
            return this.diamondColor.getCurrentValue();
        }
        if (GOLD.contains(item)) {
            return this.goldColor.getCurrentValue();
        }
        return 0;
    }

    /** Armour, weapons and tools: what can be worn or wears down. */
    private static boolean isGear(ItemStack stack) {
        return stack.has(DataComponents.EQUIPPABLE) || stack.isDamageableItem();
    }

    private static String name(ItemStack stack) {
        String name = stack.getHoverName().getString();
        if (stack.isEnchanted()) {
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
                return name + " · " + Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString();
            }
        }
        return stack.getCount() > 1 ? name + " ×" + stack.getCount() : name;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.placed.clear();
        if (mc.player == null || mc.level == null) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        boolean six = HudLook.six();
        float range = this.range.getCurrentValue();
        double tall = this.height.getCurrentValue();
        long now = SigmaClock.millis();
        try (Ui6World world = Ui6World.begin()) {
            world.depth(true);
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof ItemEntity item)) {
                    continue;
                }
                double distance = item.distanceTo(mc.player);
                int colour = distance <= range ? this.tier(item.getItem()) : 0;
                if (colour == 0) {
                    continue;
                }
                float alpha = (float) Math.min(1.0, (range - distance) / 4.0);
                if (this.hideClose.getCurrentValue()) {
                    double flat = Math.sqrt(item.distanceToSqr(mc.player.getX(), item.getY(), mc.player.getZ()));
                    alpha *= (float) Math.max(0.0, Math.min(1.0, flat - 1.5));
                }
                if (this.flash.getCurrentValue() && blinkedOut(item, now)) {
                    alpha = 0.0F;
                }
                if (alpha <= 0.01F) {
                    continue;
                }
                Vec3 base = item.getPosition(1.0F);
                drawBeam(world, cam, base, tall, colour | 0xFF000000, alpha, six);
                if (this.labels.getCurrentValue()) {
                    float[] at = WorldLabels.project(base.add(0.0, 1.15, 0.0), false);
                    if (at != null) {
                        this.placed.add(new WorldLabels.Label(at[0], at[1], name(item.getItem()), colour, distance, alpha));
                    }
                }
            }
        }
    }

    /** True while the item is in the "off" half of a blink in its last ten seconds. */
    private static boolean blinkedOut(ItemEntity item, long now) {
        int age = item.getAge();
        if (age < 0 || LIFETIME - age > FLASH_TICKS) {
            return false;
        }
        return now % 500L >= 300L;
    }

    /**
     * A band standing on the item and turned to face the camera, bright at the foot and clear at the top. Jello 6 adds
     * a wider faint glow around it and a soft glow on the ground.
     */
    private static void drawBeam(Ui6World world, Vec3 cam, Vec3 base, double tall, int colour, float alpha, boolean six) {
        double bx = base.x - cam.x;
        double by = base.y + 0.25 - cam.y;
        double bz = base.z - cam.z;
        // across the beam, flat and at right angles to the view
        double vx = bx;
        double vz = bz;
        double len = Math.sqrt(vx * vx + vz * vz);
        double rx = len < 1.0E-4 ? 1.0 : -vz / len;
        double rz = len < 1.0E-4 ? 0.0 : vx / len;
        double half = six ? 0.12 : 0.08;
        if (six) {
            world.additive(true);
            glowBand(world, bx, by, bz, rx, rz, half * 2.6, half * 1.6, tall, colour, 0.35F * alpha);
            groundGlow(world, bx, by - 0.2, bz, half * 4.0, colour, 0.35F * alpha);
            world.additive(false);
            band(world, bx, by, bz, rx, rz, half, half * 0.7, tall, colour, alpha);
        } else {
            band(world, bx, by, bz, rx, rz, half, half, tall, colour, 0.85F * alpha);
        }
    }

    /** Two quads: 95% at the foot to 45% at 55% of the height, then to clear at the top. */
    private static void band(Ui6World world, double x, double y, double z, double rx, double rz, double footHalf, double topHalf,
                             double tall, int colour, float alpha) {
        double midY = y + tall * 0.55;
        double topY = y + tall;
        double midHalf = footHalf + (topHalf - footHalf) * 0.55;
        int foot = HudUx.alpha(colour, 0.95F * alpha);
        int mid = HudUx.alpha(colour, 0.45F * alpha);
        int top = HudUx.alpha(colour, 0.0F);
        world.start(Ui6World.Mode.QUADS);
        world.vertex(x - rx * footHalf, y, z - rz * footHalf, foot);
        world.vertex(x + rx * footHalf, y, z + rz * footHalf, foot);
        world.vertex(x + rx * midHalf, midY, z + rz * midHalf, mid);
        world.vertex(x - rx * midHalf, midY, z - rz * midHalf, mid);
        world.vertex(x - rx * midHalf, midY, z - rz * midHalf, mid);
        world.vertex(x + rx * midHalf, midY, z + rz * midHalf, mid);
        world.vertex(x + rx * topHalf, topY, z + rz * topHalf, top);
        world.vertex(x - rx * topHalf, topY, z - rz * topHalf, top);
        world.end();
    }

    /** The glow around the core: like {@link #band}, but clear at its sides too, so it has no hard edge. */
    private static void glowBand(Ui6World world, double x, double y, double z, double rx, double rz, double footHalf,
                                 double topHalf, double tall, int colour, float alpha) {
        double midY = y + tall * 0.55;
        double topY = y + tall;
        double midHalf = footHalf + (topHalf - footHalf) * 0.55;
        int foot = HudUx.alpha(colour, 0.95F * alpha);
        int mid = HudUx.alpha(colour, 0.45F * alpha);
        int clear = HudUx.alpha(colour, 0.0F);
        world.start(Ui6World.Mode.QUADS);
        for (int side = -1; side <= 1; side += 2) {
            // from the middle line out to one edge; the two halves are wound the same way
            double fx = rx * footHalf * side, fz = rz * footHalf * side;
            double mx = rx * midHalf * side, mz = rz * midHalf * side;
            double tx = rx * topHalf * side, tz = rz * topHalf * side;
            if (side < 0) {
                world.vertex(x + fx, y, z + fz, clear);
                world.vertex(x, y, z, foot);
                world.vertex(x, midY, z, mid);
                world.vertex(x + mx, midY, z + mz, clear);
                world.vertex(x + mx, midY, z + mz, clear);
                world.vertex(x, midY, z, mid);
                world.vertex(x, topY, z, clear);
                world.vertex(x + tx, topY, z + tz, clear);
            } else {
                world.vertex(x, y, z, foot);
                world.vertex(x + fx, y, z + fz, clear);
                world.vertex(x + mx, midY, z + mz, clear);
                world.vertex(x, midY, z, mid);
                world.vertex(x, midY, z, mid);
                world.vertex(x + mx, midY, z + mz, clear);
                world.vertex(x + tx, topY, z + tz, clear);
                world.vertex(x, topY, z, clear);
            }
        }
        world.end();
    }

    /** A flat disc on the ground, strongest in the middle. */
    private static void groundGlow(Ui6World world, double x, double y, double z, double radius, int colour, float alpha) {
        int centre = HudUx.alpha(colour, alpha);
        int rim = HudUx.alpha(colour, 0.0F);
        world.start(Ui6World.Mode.TRIANGLE_FAN);
        world.vertex(x, y, z, centre);
        for (int i = 0; i <= 24; i++) {
            double a = Math.PI * 2.0 * i / 24.0;
            world.vertex(x + Math.cos(a) * radius, y, z + Math.sin(a) * radius, rim);
        }
        world.end();
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        WorldLabels.draw(this.placed);
    }
}

package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Shared engine of the block-placing combat modules (SelfTrap, AutoWeb, AutoAnvil, Surround, AutoTrap, HoleFiller).
 * A module says which positions should hold a block ({@link #wanted}); on motion pre this picks the ones it can reach
 * this tick and aims at the first, on motion post it selects the block, clicks through {@link BlockPlacer} and goes back
 * to the slot you had. Settings are read by name when the module registers them ("Range", "Blocks per tick", "Delay",
 * "Rotate", "Air place", "Placement preview", "Block"), so each module keeps the order of its mockup dialog.
 * <p>The event bus registers only the methods a class declares itself, so every module re-declares
 * {@link #onMotion}, {@link #onRender3D} and {@link #onRender2D} with {@code @EventTarget}, calling {@code super}.
 */
public abstract class BlockPlaceModule extends Module {
    private static final long FADE_MS = 450L;

    private final List<BlockPlacer.Target> planned = new ArrayList<>();
    private final Map<BlockPos, Long> placed = new HashMap<>();
    protected final CombatRender.Labels labels = new CombatRender.Labels();
    protected List<BlockPos> lastWanted = List.of();
    protected List<BlockPos> lastPending = List.of();
    private int slot = CombatHelper.NONE;
    private int cooldown;

    protected BlockPlaceModule(String name, String description) {
        super(ModuleCategory.COMBAT, name, description);
    }

    /** "Block": which blast-proof block to use. */
    protected static ModeSetting blockSetting() {
        return new ModeSetting("Block", "The block to place", 0, "Obsidian", "Ender chest", "Any");
    }

    /** Positions that should hold a block this tick, most important first (filled ones are fine to include). */
    protected abstract List<BlockPos> wanted(LocalPlayer player, ClientLevel level);

    /** The item to place. Default: the "Block" setting, or any blast-proof block. */
    protected boolean isItem(ItemStack stack) {
        String mode = this.has("Block") ? this.getStringSettingValueByName("Block") : "Any";
        return switch (mode) {
            case "Obsidian" -> CombatHelper.places(stack, Blocks.OBSIDIAN) || CombatHelper.places(stack, Blocks.CRYING_OBSIDIAN);
            case "Ender chest" -> CombatHelper.places(stack, Blocks.ENDER_CHEST);
            default -> CombatHelper.isBlastProofBlock(stack);
        };
    }

    /** Called each tick after planning with the counts, before placing (a module may turn itself off here). */
    protected void afterPlan(int wanted, int pending) {
    }

    /** The preview label, e.g. "AutoTrap · 4 to place"; null for none. */
    protected @Nullable String label(int wanted, int pending) {
        return null;
    }

    /** How a block still to place is drawn (dashed in Jello 6, a thin white outline in Jello 5). */
    protected void drawPending(Ui6World world, BlockPos pos) {
        CombatRender.pending(world, CombatRender.block(pos));
    }

    /** Extra world drawing of a module (a target highlight). */
    protected void renderExtra(Ui6World world) {
    }

    protected boolean has(String setting) {
        return this.settingMap.containsKey(setting);
    }

    protected double range() {
        return this.has("Range") ? this.getNumberValueBySettingName("Range") : 4.5;
    }

    private int perTick() {
        return this.has("Blocks per tick") ? Math.max(1, (int) this.getNumberValueBySettingName("Blocks per tick")) : 1;
    }

    private int delay() {
        return this.has("Delay") ? (int) this.getNumberValueBySettingName("Delay") : 0;
    }

    private boolean rotate() {
        return this.has("Rotate") && this.getBooleanValueFromSettingName("Rotate");
    }

    private boolean airPlace() {
        return this.has("Air place") && this.getBooleanValueFromSettingName("Air place");
    }

    protected boolean preview() {
        return this.has("Placement preview") && this.getBooleanValueFromSettingName("Placement preview");
    }

    @Override
    public void onDisable() {
        this.planned.clear();
        this.placed.clear();
        this.labels.clear();
        this.lastWanted = List.of();
        this.lastPending = List.of();
        super.onDisable();
    }

    /** Re-declare with {@code @EventTarget} in the module: the event bus only scans a class's own methods. */
    public void onMotion(EventMotion event) {
        if (!event.isPre()) {
            this.execute();
            return;
        }
        this.planned.clear();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null || !player.isAlive()) {
            return;
        }

        List<BlockPos> wanted = this.wanted(player, level);
        List<BlockPos> pending = new ArrayList<>();
        for (BlockPos pos : wanted) {
            if (level.getBlockState(pos).canBeReplaced()) {
                pending.add(pos);
            }
        }
        this.lastWanted = wanted;
        this.lastPending = pending;
        this.afterPlan(wanted.size(), pending.size());
        if (!this.isEnabled() || pending.isEmpty()) {
            return;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return;
        }

        this.slot = CombatHelper.findHotbar(this::isItem);
        if (this.slot == CombatHelper.NONE) {
            return;
        }
        ItemStack stack = player.getInventory().getItem(this.slot);
        if (!(stack.getItem() instanceof BlockItem item)) {
            return;
        }
        BlockState state = item.getBlock().defaultBlockState();
        Vec3 eye = player.getEyePosition();
        int limit = this.perTick();
        for (BlockPos pos : pending) {
            if (!level.isUnobstructed(state, pos, CollisionContext.empty())) {
                continue;
            }
            BlockPlacer.Target target = BlockPlacer.find(level, eye, pos, this.range(), this.airPlace());
            if (target == null) {
                continue;
            }
            this.planned.add(target);
            if (this.planned.size() >= limit) {
                break;
            }
        }
        if (!this.planned.isEmpty() && this.rotate()) {
            CombatHelper.rotate(event, CombatHelper.aim(this.planned.get(0).hit()));
        }
    }

    private void execute() {
        LocalPlayer player = mc.player;
        if (this.planned.isEmpty() || player == null) {
            return;
        }
        List<BlockPlacer.Target> targets = new ArrayList<>(this.planned);
        this.planned.clear();
        CombatHelper.withSlot(this.slot, true, () -> {
            for (BlockPlacer.Target target : targets) {
                if (BlockPlacer.place(mc, player, target)) {
                    this.placed.put(target.pos(), System.currentTimeMillis());
                }
            }
        });
        this.cooldown = this.delay();
    }

    /** Re-declare with {@code @EventTarget} in the module. */
    public void onRender3D(EventRender3D event) {
        this.labels.clear();
        if (!this.preview() || mc.level == null) {
            return;
        }
        long now = System.currentTimeMillis();
        try (Ui6World world = Ui6World.begin()) {
            world.depth(false).lineWidth(1.6F);
            for (BlockPos pos : this.lastPending) {
                this.drawPending(world, pos);
            }
            for (Iterator<Map.Entry<BlockPos, Long>> it = this.placed.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<BlockPos, Long> entry = it.next();
                float left = 1.0F - (now - entry.getValue()) / (float) FADE_MS;
                if (left <= 0.0F) {
                    it.remove();
                    continue;
                }
                CombatRender.solid(world, CombatRender.block(entry.getKey()), CombatRender.BLUE, left);
            }
            this.renderExtra(world);
        }

        String text = this.label(this.lastWanted.size(), this.lastPending.size());
        if (text != null && !this.lastWanted.isEmpty()) {
            this.labels.add(this.labelAt(this.lastWanted), new CombatRender.Part(text, CombatRender.WHITE));
        }
    }

    /** Where the label goes: over the middle of the planned blocks, by default. */
    protected Vec3 labelAt(List<BlockPos> wanted) {
        AABB bounds = null;
        for (BlockPos pos : wanted) {
            AABB box = new AABB(pos);
            bounds = bounds == null ? box : bounds.minmax(box);
        }
        return new Vec3((bounds.minX + bounds.maxX) / 2.0, bounds.maxY + 0.35, (bounds.minZ + bounds.maxZ) / 2.0);
    }

    /** Re-declare with {@code @EventTarget} in the module. */
    public void onRender2D(EventRender2DCustom event) {
        this.labels.draw();
    }
}

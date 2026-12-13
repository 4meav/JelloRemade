package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.containersearch.ChestCard;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Look info's Block info: a white card for the block in the crosshair, or a glass line for an entity. Hidden when
 * looking at air; it fades out with the last thing it showed. The card's size springs, the health and distance tween.
 */
final class BlockInfoCard implements SigmaHudElement {
    private static final float PAD = 12.0F;
    private static final float ICON = 32.0F;
    private static final float SMALL_ICON = 12.0F;
    private static final float PILL_H = 28.0F;

    /** What the card shows. */
    private sealed interface View permits BlockView, EntityView {
    }

    private record BlockView(ItemStack icon, String name, String namespace, ItemStack toolIcon, String tool, boolean haveTool,
                             boolean toolWarn, String time, Drops.Result drop) implements View {
    }

    private record EntityView(int id, String name, boolean living, float health, float maxHealth, float distance) implements View {
    }

    private final LookInfo module;
    private final Spring shown = new Spring(0.0F, Spring.SOFT_OMEGA);
    /** 0 while Chest Contents shows its card for the looked-at container; fades the card out quickly then. */
    private final Spring handOver = new Spring(1.0F, Spring.FAST_OMEGA);
    private final Spring width = new Spring(0.0F, Spring.SOFT_OMEGA);
    private final Spring height = new Spring(0.0F, Spring.SOFT_OMEGA);
    private final Spring health = new Spring(0.0F);
    private final Spring distance = new Spring(0.0F);
    private @Nullable View view;

    BlockInfoCard(LookInfo module) {
        this.module = module;
    }

    @Override
    public String id() {
        return "sigma.look.blockinfo";
    }

    @Override
    public String displayName() {
        return "Block info";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public int defaultOffsetY() {
        return 14;
    }

    @Override
    public boolean isVisible() {
        return this.module.showsBlockInfo();
    }

    @Override
    public Size size() {
        float s = InfoStyle.scale();
        if (this.shown.get() < 0.01F && this.shown.target() == 0.0F) {
            float[] sample = this.measure(sample());
            return new Size((int) Math.ceil(sample[0] * s), (int) Math.ceil(sample[1] * s));
        }
        return new Size((int) Math.ceil(this.width.get() * s), (int) Math.ceil(this.height.get() * s));
    }

    @Override
    public void render(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        View next = mc.player != null && mc.level != null ? this.look(mc, partialTicks) : null;
        // Chest Contents' card already names the looked-at container: hand over to it (a quick cross-fade).
        boolean yielding = next instanceof BlockView && ChestCard.showingCard();
        this.handOver.target(yielding ? 0.0F : 1.0F);
        if (yielding) {
            next = null;
        }
        boolean editing = InfoStyle.editorOpen();
        if (next == null && editing) {
            next = sample();
        }

        if (next != null) {
            boolean appearing = this.shown.get() < 0.02F;
            if (next instanceof EntityView entity) {
                if (appearing || !(this.view instanceof EntityView old) || old.id() != entity.id()) {
                    this.health.snap(entity.health());
                    this.distance.snap(entity.distance());
                }
                this.health.target(entity.health());
                this.distance.target(entity.distance());
            }
            this.view = next;
            float[] size = this.measure(next);
            if (appearing) {
                this.width.snap(size[0]);
                this.height.snap(size[1]);
            }
            this.width.target(size[0]);
            this.height.target(size[1]);
            this.shown.target(1.0F);
        } else {
            this.shown.target(0.0F);
        }

        float a = this.shown.get() * this.handOver.get();
        View view = this.view;
        if (a < 0.01F || view == null) {
            return;
        }

        float s = InfoStyle.scale();
        InfoStyle.push(s);
        try {
            float w = this.width.get();
            float h = this.height.get();
            if (view instanceof BlockView block) {
                this.drawBlock(block, w, h, a);
            } else if (view instanceof EntityView entity) {
                this.drawEntity(entity, w, h, a);
            }
        } finally {
            InfoStyle.pop();
        }
    }

    // ---- what is in the crosshair ---------------------------------------------------------------------------------

    private @Nullable View look(Minecraft mc, float partialTicks) {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(blockHit.getBlockPos());
            return state.isAir() ? null : block(mc, state, blockHit.getBlockPos());
        }
        if (hit instanceof EntityHitResult entityHit && hit.getType() == HitResult.Type.ENTITY && this.module.showsEntities()) {
            Entity entity = entityHit.getEntity();
            float distance = (float) hit.getLocation().distanceTo(mc.player.getEyePosition(partialTicks));
            String name = entity.getDisplayName().getString();
            if (entity instanceof LivingEntity living) {
                return new EntityView(entity.getId(), name, true, living.getHealth(), living.getMaxHealth(), distance);
            }
            return new EntityView(entity.getId(), name, false, 0.0F, 0.0F, distance);
        }
        return null;
    }

    private static BlockView block(Minecraft mc, BlockState state, BlockPos pos) {
        LocalPlayer player = mc.player;
        ItemStack icon = new ItemStack(state.getBlock().asItem());
        String name = state.getBlock().getName().getString();
        String namespace = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
        ItemStack held = player.getMainHandItem();
        boolean harvests = !state.requiresCorrectToolForDrops() || held.isCorrectToolForDrops(state);
        Drops.Result drop = Drops.of(state, harvests, ItemModuleUtil.enchantLevel(held, Enchantments.FORTUNE),
                ItemModuleUtil.enchantLevel(held, Enchantments.SILK_TOUCH) > 0);

        float hardness = state.getDestroySpeed(mc.level, pos);
        if (hardness < 0.0F) {
            return new BlockView(icon, name, namespace, ItemStack.EMPTY, "Unbreakable", false, false, "", drop);
        }

        String time;
        float perTick = state.getDestroyProgress(player, mc.level, pos);
        if (player.getAbilities().instabuild || perTick >= 1.0F) {
            time = "instant";
        } else if (perTick <= 0.0F) {
            time = "never";
        } else {
            time = InfoStyle.seconds((float) Math.ceil(1.0F / perTick) / 20.0F);
        }

        String kind = toolKind(state);
        if (kind == null) {
            return new BlockView(icon, name, namespace, ItemStack.EMPTY, "Any tool", false, false, time, drop);
        }
        String tier = tier(state);
        String tool = tier == null ? kind : tier + "+ " + kind;
        ItemStack best = bestTool(player.getInventory(), state);
        boolean have = !best.isEmpty();
        return new BlockView(icon, name, namespace, have ? best : defaultTool(kind), tool, have,
                !have && state.requiresCorrectToolForDrops(), time, drop);
    }

    private static @Nullable String toolKind(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            return "Pickaxe";
        } else if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            return "Axe";
        } else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            return "Shovel";
        } else if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            return "Hoe";
        } else if (state.is(BlockTags.LEAVES) || state.is(BlockTags.WOOL)) {
            return "Shears";
        } else if (state.is(Blocks.COBWEB)) {
            return "Sword";
        }
        return null;
    }

    private static @Nullable String tier(BlockState state) {
        if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            return "Diamond";
        } else if (state.is(BlockTags.NEEDS_IRON_TOOL)) {
            return "Iron";
        } else if (state.is(BlockTags.NEEDS_STONE_TOOL)) {
            return "Stone";
        }
        return null;
    }

    private static ItemStack defaultTool(String kind) {
        return new ItemStack(switch (kind) {
            case "Axe" -> Items.IRON_AXE;
            case "Shovel" -> Items.IRON_SHOVEL;
            case "Hoe" -> Items.IRON_HOE;
            case "Shears" -> Items.SHEARS;
            case "Sword" -> Items.IRON_SWORD;
            default -> Items.IRON_PICKAXE;
        });
    }

    /** The fastest item you carry that is the right tool (and harvests the block if it needs the right tool), or empty. */
    private static ItemStack bestTool(Inventory inventory, BlockState state) {
        ItemStack best = ItemStack.EMPTY;
        float bestSpeed = 1.0F;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state))) {
                continue;
            }
            float speed = ItemModuleUtil.miningSpeed(stack, state);
            if (speed > bestSpeed) {
                best = stack;
                bestSpeed = speed;
            }
        }
        return best;
    }

    private static BlockView sample() {
        return new BlockView(new ItemStack(Items.DIAMOND_ORE), "Diamond Ore", "minecraft", new ItemStack(Items.IRON_PICKAXE), "Iron+ Pickaxe",
                true, false, "0.8 s", new Drops.Result(new ItemStack(Items.DIAMOND), "Drops 1 Diamond", "Fortune III up to 4", false));
    }

    // ---- layout ---------------------------------------------------------------------------------------------------

    private static final String DOT = "  ·  ";

    /** {width, height} of the card or line for {@code view}. */
    private float[] measure(View view) {
        if (view instanceof BlockView block) {
            float title = UxRender.width(UxRender.LIGHT20, block.name()) + 18 + UxRender.width(UxRender.LIGHT12, block.namespace());
            float text = Math.max(title, Math.max(this.toolLineWidth(block), this.dropLineWidth(block)));
            float iconW = block.icon().isEmpty() ? 0.0F : ICON + 12.0F;
            float h = PAD + UxRender.height(UxRender.LIGHT20) + 5 + UxRender.height(UxRender.LIGHT14) * 2 + 3 + PAD;
            return new float[]{Math.max(200.0F, PAD + iconW + text + PAD), Math.max(h, ICON + 2 * PAD)};
        }
        EntityView entity = (EntityView) view;
        return new float[]{14 + this.entityLineWidth(entity, entity.health(), entity.distance()) + 14, PILL_H};
    }

    private float toolLineWidth(BlockView block) {
        float w = (block.toolIcon().isEmpty() ? 0 : SMALL_ICON + 4) + UxRender.width(UxRender.LIGHT14, block.tool());
        if (block.haveTool()) {
            w += 8 + 10 + 3 + UxRender.width(UxRender.LIGHT14, "you have it");
        } else if (block.toolWarn()) {
            w += UxRender.width(UxRender.LIGHT14, DOT + "none on you");
        }
        if (!block.time().isEmpty()) {
            w += UxRender.width(UxRender.LIGHT14, DOT + block.time());
        }
        return w;
    }

    private float dropLineWidth(BlockView block) {
        Drops.Result drop = block.drop();
        float w = (drop.icon().isEmpty() ? 0 : SMALL_ICON + 4) + UxRender.width(UxRender.LIGHT14, drop.text());
        if (!drop.detail().isEmpty()) {
            w += UxRender.width(UxRender.LIGHT14, DOT + drop.detail());
        }
        return w;
    }

    private static String healthText(float health) {
        return String.valueOf((int) Math.ceil(Math.max(0.0F, health) - 0.05F));
    }

    private static String distanceText(float distance) {
        return String.format(java.util.Locale.ROOT, "%.1f m", distance);
    }

    private float entityLineWidth(EntityView entity, float health, float distance) {
        float w = UxRender.width(UxRender.LIGHT18, entity.name());
        if (entity.living()) {
            w += UxRender.width(UxRender.LIGHT18, DOT) + UxRender.tabularWidth(UxRender.LIGHT18, healthText(health) + " / " + healthText(entity.maxHealth()))
                    + 4 + 11;
        }
        w += UxRender.width(UxRender.LIGHT14, DOT) + UxRender.tabularWidth(UxRender.LIGHT14, distanceText(distance));
        return w;
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    private void drawBlock(BlockView block, float w, float h, float a) {
        InfoStyle.card(0, 0, w, h, 10.0F, a);
        UxRender.clip(0, 0, w, h);
        try {
            int text = UxRender.TEXT;
            int grey = UxRender.alpha(text, 0.55F * a);
            boolean items = a > 0.5F;
            float x = PAD;
            if (!block.icon().isEmpty()) {
                if (items) {
                    UxRender.item(block.icon(), x, (h - ICON) / 2.0F, ICON);
                }
                x += ICON + 12;
            }

            float y = PAD - 1;
            UxRender.text(UxRender.LIGHT20, x, y, block.name(), UxRender.alpha(text, a));
            UxRender.text(UxRender.LIGHT12, w - PAD - UxRender.width(UxRender.LIGHT12, block.namespace()), y + 3, block.namespace(),
                    UxRender.alpha(text, 0.35F * a));
            y += UxRender.height(UxRender.LIGHT20) + 5;

            // Tool line: [tool] Pickaxe  ✓ you have it  ·  0.8 s
            float lx = x;
            int lineH = UxRender.height(UxRender.LIGHT14);
            if (!block.toolIcon().isEmpty()) {
                if (items) {
                    UxRender.item(block.toolIcon(), lx, y + (lineH - SMALL_ICON) / 2.0F, SMALL_ICON);
                }
                lx += SMALL_ICON + 4;
            }
            UxRender.text(UxRender.LIGHT14, lx, y, block.tool(), grey);
            lx += UxRender.width(UxRender.LIGHT14, block.tool());
            if (block.haveTool()) {
                lx += 8;
                int green = UxRender.alpha(UxRender.GREEN, a);
                InfoStyle.check(lx, y + (lineH - 10) / 2.0F, 10, 1.4F, green);
                lx += 10 + 3;
                UxRender.text(UxRender.LIGHT14, lx, y, "you have it", green);
                lx += UxRender.width(UxRender.LIGHT14, "you have it");
            } else if (block.toolWarn()) {
                UxRender.text(UxRender.LIGHT14, lx, y, DOT + "none on you", UxRender.alpha(UxRender.ORANGE, a));
                lx += UxRender.width(UxRender.LIGHT14, DOT + "none on you");
            }
            if (!block.time().isEmpty()) {
                UxRender.text(UxRender.LIGHT14, lx, y, DOT + block.time(), grey);
            }
            y += lineH + 3;

            // Drops line: [item] Drops 1 Diamond  ·  Fortune III up to 4
            Drops.Result drop = block.drop();
            lx = x;
            if (!drop.icon().isEmpty()) {
                if (items) {
                    UxRender.item(drop.icon(), lx, y + (lineH - SMALL_ICON) / 2.0F, SMALL_ICON);
                }
                lx += SMALL_ICON + 4;
            }
            UxRender.text(UxRender.LIGHT14, lx, y, drop.text(), grey);
            lx += UxRender.width(UxRender.LIGHT14, drop.text());
            if (!drop.detail().isEmpty()) {
                UxRender.text(UxRender.LIGHT14, lx, y, DOT + drop.detail(), drop.warn() ? UxRender.alpha(UxRender.ORANGE, a) : grey);
            }
        } finally {
            UxRender.unclip();
        }
    }

    private void drawEntity(EntityView entity, float w, float h, float a) {
        InfoStyle.glass(0, 0, w, h, h / 2.0F, a);
        UxRender.clip(0, 0, w, h);
        try {
            int white = UxRender.alpha(0xFFFFFFFF, a);
            int soft = UxRender.alpha(0xFFFFFFFF, 0.6F * a);
            float x = 14;
            float y18 = (h - UxRender.height(UxRender.LIGHT18)) / 2.0F;
            float y14 = (h - UxRender.height(UxRender.LIGHT14)) / 2.0F + 1;
            UxRender.text(UxRender.LIGHT18, x, y18, entity.name(), white);
            x += UxRender.width(UxRender.LIGHT18, entity.name());
            if (entity.living()) {
                UxRender.text(UxRender.LIGHT18, x, y18, DOT, soft);
                x += UxRender.width(UxRender.LIGHT18, DOT);
                String hp = healthText(this.health.get()) + " / " + healthText(entity.maxHealth());
                UxRender.tabular(UxRender.LIGHT18, x, y18, hp, white);
                x += UxRender.tabularWidth(UxRender.LIGHT18, hp) + 4;
                InfoStyle.heart(x, h / 2.0F - 5.0F, 11.0F, white);
                x += 11;
            }
            UxRender.text(UxRender.LIGHT14, x, y14, DOT, soft);
            x += UxRender.width(UxRender.LIGHT14, DOT);
            UxRender.tabular(UxRender.LIGHT14, x, y14, distanceText(this.distance.get()), soft);
        } finally {
            UxRender.unclip();
        }
    }
}

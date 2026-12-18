package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * Your 27 backpack slots (not the hotbar) as a small glass 9 x 3 grid with the items and their counts, so you can
 * check supplies without opening the inventory. View only: it never moves an item. "Only while sneaking" shows it
 * while you hold sneak. Legit-safe. M6's "Inventory" HUD element is the 1.16-styled sibling; this is the Jello glass
 * one, as a module.
 */
public class MiniInventory extends Module {
    static final String ONLY_SNEAKING = "Only while sneaking";

    private final Grid grid = new Grid(this);

    public MiniInventory() {
        super(ModuleCategory.GUI, "Mini Inventory", "Shows your backpack slots as a small grid");
        this.registerSetting(new BooleanSetting(ONLY_SNEAKING, "Shows the grid only while you sneak", false));
        HudRegistry.register(this.grid);
    }

    /**
     * The height, with a gap, that the grid takes above the hotbar: while it is on, unmoved and in that default place
     * (not beside the hotbar). 0 otherwise. The Speedometer starts above it.
     */
    static int heightAboveHotbar() {
        Client client = Client.getInstance();
        MiniInventory module = client == null ? null : client.getModule(MiniInventory.class);
        return module == null || !module.grid.isVisible() ? 0 : module.grid.heightAboveHotbar();
    }

    /**
     * The grid, a movable HUD element. Its default place is just above the hotbar, under the crosshair. A small window
     * (854 x 480, say) has no room there between the Break ring and the action bar, so the grid moves beside the
     * hotbar, on the side away from the offhand slot, shrunk to fit; if even that is too small to read, it hides. Once
     * the user moves it in the HUD editor it stays where they put it, at full size.
     */
    static final class Grid implements SigmaHudElement {
        private static final int COLUMNS = 9;
        private static final int ROWS = 3;
        private static final float PAD = 7.0F;
        private static final float SLOT = 24.0F;
        private static final float GAP = 3.0F;
        private static final float ITEM = 18.0F;
        private static final float WIDTH = PAD * 2 + COLUMNS * SLOT + (COLUMNS - 1) * GAP;
        private static final float HEIGHT = PAD * 2 + ROWS * SLOT + (ROWS - 1) * GAP;
        /**
         * Vanilla draws the action bar message from 72 GUI pixels above the bottom (its top; the held item's name is
         * lower, at 59, in survival); the hotbar is 182 wide.
         */
        private static final int ACTION_BAR_GUI = 72;
        private static final int HOTBAR_HALF_GUI = 91;
        private static final int OFFHAND_GUI = 29;
        private static final float MARGIN = 8.0F;
        /** Below this the counts and icons are too small to read: hide instead. */
        private static final float MIN_FIT = 0.7F;

        /** Where the grid goes by default: offsets for {@link Anchor#BOTTOM_CENTER}, a size factor, or hidden. */
        private record Place(int offsetX, int offsetY, float fit, boolean hidden) {
        }

        private final MiniInventory module;
        private final Spring shown = new Spring(0.0F, Spring.SOFT_OMEGA);

        Grid(MiniInventory module) {
            this.module = module;
        }

        @Override
        public String id() {
            return "sigma.inventory.mini";
        }

        @Override
        public String displayName() {
            return "Mini inventory";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_CENTER;
        }

        @Override
        public int defaultOffsetX() {
            return this.place().offsetX();
        }

        @Override
        public int defaultOffsetY() {
            return this.place().offsetY();
        }

        /** Fit factor and hidden state apply only to the default place; a place the user chose keeps full size. */
        private Place place() {
            if (HudLayoutStore.getOverride(this.id()) != null) {
                return new Place(0, 0, 1.0F, false);
            }
            float s = InfoStyle.scale();
            double gui = HudState.guiScale();
            int screenW = HudState.width();
            int screenH = HudState.height();

            // Above the hotbar, clear of the action bar and the held item's name, as long as that keeps it below the
            // Break ring.
            int aboveHotbar = (int) Math.ceil(ACTION_BAR_GUI * gui) + 4;
            float ringBottom = screenH / 2.0F + BreakRing.HALF_HEIGHT * s + 4.0F;
            if (screenH - aboveHotbar - HEIGHT * s >= ringBottom) {
                return new Place(0, aboveHotbar, 1.0F, false);
            }

            // Beside the hotbar, on the right (on the left the chat would cover it), past the offhand slot when the
            // main hand is the left one.
            Minecraft mc = Minecraft.getInstance();
            boolean offhandRight = mc.options != null && mc.options.mainHand().get() == HumanoidArm.LEFT;
            float left = screenW / 2.0F + (float) ((HOTBAR_HALF_GUI + (offhandRight ? OFFHAND_GUI : 0)) * gui) + MARGIN;
            float fit = Math.min(1.0F, (screenW - MARGIN - left) / (WIDTH * s));
            int width = (int) Math.ceil(WIDTH * s * fit);
            return new Place(Math.round(left) - (screenW - width) / 2, 6, fit, fit < MIN_FIT);
        }

        int heightAboveHotbar() {
            Place place = this.place();
            int aboveHotbar = (int) Math.ceil(ACTION_BAR_GUI * HudState.guiScale()) + 4;
            if (HudLayoutStore.getOverride(this.id()) != null || place.hidden() || place.offsetY() != aboveHotbar) {
                return 0;
            }
            return (int) Math.ceil(HEIGHT * InfoStyle.scale()) + 6;
        }

        @Override
        public boolean isVisible() {
            return InfoStyle.live(this.module);
        }

        @Override
        public boolean hideInDebug() {
            return true;
        }

        @Override
        public Size size() {
            float s = InfoStyle.scale() * this.place().fit();
            return new Size((int) Math.ceil(WIDTH * s), (int) Math.ceil(HEIGHT * s));
        }

        @Override
        public void render(float partialTicks) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return;
            }
            boolean editing = InfoStyle.editorOpen();
            Place place = this.place();
            boolean wanted = editing || !place.hidden() && (!this.module.getBooleanValueFromSettingName(ONLY_SNEAKING) || mc.player.isShiftKeyDown());
            this.shown.target(wanted ? 1.0F : 0.0F);
            float a = this.shown.get();
            if (a < 0.01F) {
                return;
            }

            float s = InfoStyle.scale() * place.fit();
            InfoStyle.push(s);
            try {
                HudUx.frame(() -> this.draw(mc, a));
            } finally {
                InfoStyle.pop();
            }
        }

        private void draw(Minecraft mc, float a) {
            InfoStyle.glass(0, 0, WIDTH, HEIGHT, 10.0F, a);
            boolean items = a > 0.5F;
            for (int row = 0; row < ROWS; row++) {
                for (int column = 0; column < COLUMNS; column++) {
                    float x = PAD + column * (SLOT + GAP);
                    float y = PAD + row * (SLOT + GAP);
                    HudUx.round(x, y, SLOT, SLOT, 5.0F, HudUx.alpha(0xFFFFFFFF, 0.06F * a));
                    ItemStack stack = mc.player.getInventory().getItem(COLUMNS + row * COLUMNS + column);
                    if (stack.isEmpty() || !items) {
                        continue;
                    }

                    float inset = (SLOT - ITEM) / 2.0F;
                    HudUx.item(stack, x + inset, y + inset, ITEM);
                    if (stack.isDamageableItem() && stack.getDamageValue() > 0) {
                        float left = 1.0F - (float) stack.getDamageValue() / stack.getMaxDamage();
                        int color = left < 0.15F ? HudUx.RED : left < 0.3F ? HudUx.ORANGE : 0xFFFFFFFF;
                        HudUx.round(x + 4, y + SLOT - 3.5F, (SLOT - 8) * left, 1.5F, 0.75F, HudUx.alpha(color, 0.9F * a));
                    }
                    if (stack.getCount() > 1) {
                        String count = String.valueOf(stack.getCount());
                        HudUx.text(HudUx.LIGHT12, x + SLOT - 1.5F - HudUx.width(HudUx.LIGHT12, count),
                                y + SLOT - HudUx.height(HudUx.LIGHT12) + 1.0F, count, HudUx.alpha(0xFFFFFFFF, 0.95F * a));
                    }
                }
            }
        }
    }
}

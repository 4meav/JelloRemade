package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups;

import com.mentalfrostbyte.jello.i18n.ModuleText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels.ModListView;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels.ModListViewSize;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.compat.gl.GL11;

import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class PanelGroup extends AnimatedIconPanel {
    /** Puts another feature's button in each new panel's title bar (Build a module's "+"); null while it isn't installed. */
    private static @Nullable Consumer<PanelGroup> titleButton;
    /** What that button takes of the title bar, from the right edge: the title stays clear of it. */
    public int titleReserve;
    public final ModuleCategory category;
    public ModListView modListView;
    public float field21195;
    public int field21197;
    public int field21198;
    private int field21199;
    private final List<Class9476> field21200 = new ArrayList<>();
    /**
     * The panel's slot {x, y, width, height} while the window is too small for the 200x320 grid (ClickGuiScreen sets
     * it each frame), or null. The panel then sits in that slot and cannot be dragged; its own place is kept and saved.
     */
    public int[] compactSlot;
    private int homeX;
    private int homeY;
    private boolean homeKept;

    public PanelGroup(CustomGuiScreen var1, String var2, int var3, int var4, ModuleCategory category) {
        super(var1, var2, var3, var4, 200, 350, true);
        this.setWidthA(200);
        this.setHeightA(350);
        this.field20886 = true;
        this.category = category;
        this.method13505();
        if (titleButton != null) {
            titleButton.accept(this);
        }
    }

    public static void setTitleButton(@Nullable Consumer<PanelGroup> add) {
        titleButton = add;
    }

    /** The title's font: the 1.16 size, smaller only where the title would run into the title bar's button. */
    private TrueTypeFont titleFont(String title) {
        if (this.titleReserve > 0) {
            for (TrueTypeFont font : List.of(ResourceRegistry.JelloLightFont25, ResourceRegistry.JelloLightFont22,
                    ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont18)) {
                if (GuiUx.width(font, title) <= this.getWidthA() - 20 - this.titleReserve) {
                    return font;
                }
            }
            return ResourceRegistry.JelloLightFont14;
        }
        return ResourceRegistry.JelloLightFont25;
    }

    public void method13504() {
        this.runThisOnDimensionUpdate(() -> {
            this.removeChildren(this.modListView);
            this.addToList(this.modListView = new ModListView(this, "modListView", 0, 60, this.getWidthA(), this.getHeightA() - 60, this.category));
        });
    }

    private void method13505() {
        this.addToList(this.modListView = new ModListView(this, "modListView", 0, 60, this.getWidthA(), this.getHeightA() - 60, this.category));
        this.modListView.setSize(new ModListViewSize());
        this.modListView.setSize((var0, var1) -> {
            var0.setYA(60);
            var0.setHeightA(var1.getHeightA() - 60);
        });
    }

    @Override
    public JsonObject toConfigWithExtra(JsonObject config) {
        JsonObject saved = super.toConfigWithExtra(config);
        if (this.homeKept && saved.has("x")) {
            saved.addProperty("x", this.homeX);
            saved.addProperty("y", this.homeY);
        }
        return saved;
    }

    @Override
    public void loadConfig(JsonObject config) {
        super.loadConfig(config);
        this.homeKept = false;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        int[] slot = this.compactSlot;
        if (slot == null && this.homeKept) {
            this.homeKept = false;
            this.setXA(this.homeX);
            this.setYA(this.homeY);
            this.field21197 = this.homeX;
            this.field21198 = this.homeY;
        }

        if (!(this.field21195 >= 1.0F)) {
            this.method13215(false);
            this.field20909 = false;
        } else if (slot != null) {
            if (!this.homeKept) {
                this.homeX = this.getXA();
                this.homeY = this.getYA();
                this.homeKept = true;
            }
            this.field21197 = slot[0];
            this.field21198 = slot[1];
            this.method13215(false);
        } else {
            this.field21197 = this.getXA();
            this.field21198 = this.getYA();
            this.method13215(true);
        }

        float baseW = slot != null ? slot[2] : 200.0F;
        float baseH = slot != null ? slot[3] : 320.0F;
        int var9 = (int) (baseW + 140.0F * (1.0F - this.field21195));
        int var10 = (int) (baseH + 320.0F * 0.1F * (1.0F - this.field21195));
        int var11 = this.field21198;
        int var12 = (int) ((float) this.field21197 - ((float) var9 - baseW) / 2.0F + 0.5F);
        if (this.field21195 < 1.0F) {
            if (var12 < 0) {
                var12 = 0;
            }

            if (var12 + var9 > this.parent.getWidthA()) {
                var12 = this.parent.getWidthA() - var9;
            }

            if (var11 + var10 > this.parent.getHeightA()) {
                var11 = this.parent.getHeightA() - var10;
            }
        }

        this.setWidthA(var9);
        this.setHeightA(var10);
        this.setXA(var12);
        this.setYA(var11);
        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        super.method13224();
        super.method13225();
        if (!(this.field21195 > 0.8F)) {
            if (this.field21195 < 0.2F) {
                this.field21199 = 30;
            }
        } else {
            this.field21199 = 20;
        }

        if (GuiUx.six()) {
            this.drawGlass(partialTicks);
        } else {
            this.drawPaper(partialTicks);
        }

        GL11.glPushMatrix();
        super.draw(partialTicks * partialTicks);
        GL11.glPopMatrix();
        if (this.modListView.method13513() > 0) {
            if (GuiUx.six()) {
                GuiUx.box(this.getXA() + 12, this.getYA() + 59, this.getWidthA() - 24, 1.0F,
                        GuiUx.alpha(GuiUx.palette().ink(), partialTicks * this.field21195 * 0.12F));
            } else {
                GuiUx.image(
                        (float) this.getXA(),
                        (float) (this.getYA() + 60),
                        (float) this.getWidthA(),
                        18.0F,
                        Resources.shadowBottomPNG,
                        RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks * this.field21195 * 0.5F)
                );
            }
        }
    }

    /** Jello 5: the white panel over its soft shadow, with the title bar a shade lighter. */
    private void drawPaper(float partialTicks) {
        int var4 = (int) (1.0F + 10.0F * (1.0F - this.field21195));
        GuiUx.shadow(
                (float) (this.getXA() + (var4 - 1)),
                (float) (this.getYA() + (var4 - 1)),
                (float) (this.getWidthA() - (var4 - 1) * 2),
                (float) (this.getHeightA() - (var4 - 1) * 2),
                (float) this.field21199 + (1.0F - this.field21195) * (float) var4,
                partialTicks
        );
        GuiUx.rect(
                (float) this.getXA(),
                (float) this.getYA(),
                (float) (this.getXA() + this.getWidthA()),
                (float) (this.getYA() + 60),
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), Math.min(1.0F, partialTicks * 0.9F * this.field21195))
        );
        GuiUx.box(
                (float) this.getXA(),
                (float) this.getYA() + 60.0F * this.field21195,
                (float) this.getWidthA(),
                (float) this.getHeightA() - 60.0F * this.field21195,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
        );
        String title = ModuleText.category(this.getCategory());
        GuiUx.text(
                this.titleFont(title),
                (float) (this.getXA() + 20),
                (float) (this.getYA() + 30),
                title,
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), partialTicks * 0.5F * this.field21195),
                FontSizeAdjust.field14488,
                FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
        );
    }

    /** Jello 6: one frosted pane with rounded corners and the category in bold. */
    private void drawGlass(float partialTicks) {
        GuiUx.glass(this.getXA(), this.getYA(), this.getWidthA(), this.getHeightA(), GuiUx.radius("surface"), "panel",
                partialTicks);
        GuiUx.text(
                ResourceRegistry.JelloMediumFont20,
                (float) (this.getXA() + 20),
                (float) (this.getYA() + 30),
                ModuleText.category(this.getCategory()),
                GuiUx.alpha(GuiUx.palette().ink(), partialTicks * this.field21195),
                FontSizeAdjust.field14488,
                FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
        );
    }

    public ModuleCategory getCategory() {
        return this.category;
    }

    public final void method13507(Class9476 var1) {
        this.field21200.add(var1);
    }

    public final void method13508(Module var1) {
        for (Class9476 var5 : this.field21200) {
            var5.method36568(var1);
        }
    }

    public interface Class9476 {
       void method36568(Module var1);
    }
}

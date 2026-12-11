package com.mentalfrostbyte.jello.gui.impl.jello.ingame.options;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The Maps list. Kept from the old client: 70 px rows that ease into place (21 % per frame at 60 fps), drag by
 * the handle to reorder, drag onto the trashcan (bottom-left, slides in while dragging) to delete.
 * W2: rows come from the C6 WaypointStore; a search + dimension filter hides rows (hidden rows take no space);
 * reorder and delete go to the store; click selects (MapsScreen opens the edit card); the row's Goto button
 * calls {@link #onGoto}.
 */
public class WaypointList extends ScrollableContentPanel {
    private List<Waypoint> field21209 = new ArrayList<Waypoint>();
    public final int field21210 = 70;
    public Animation field21211 = new Animation(300, 300);
    public boolean field21212;
    public Waypoint field21213;
    /** W2: row click (select + edit card). */
    public Consumer<com.mentalfrostbyte.jello.waypoint.Waypoint> onSelect = wp -> {
    };
    /** W2: row Goto/Stop button. */
    public Consumer<com.mentalfrostbyte.jello.waypoint.Waypoint> onGoto = wp -> {
    };
    private String query = "";
    private @Nullable ResourceKey<Level> dimension;
    private boolean wasDragging;

    public WaypointList(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
        super(var1, var2, var3, var4, var5, var6);
        this.field21211.changeDirection(Animation.Direction.BACKWARDS);
        this.field20883 = true;
        this.setListening(false);
        this.method13511();
    }

    public void method13511() {
        boolean var3 = false;
    }

    /** W2: replaces the old addWaypoint(name, pos, color). Rows are keyed by waypoint id. */
    public void addWaypoint(com.mentalfrostbyte.jello.waypoint.Waypoint wp) {
        String var6 = "waypoint " + wp.id();
        if (this.buttonList.method13221(var6) == null) {
            Waypoint var7 = new Waypoint(
                    this, var6, this.xA, this.visibleCount() * this.field21210, this.widthA, this.field21210, wp
            );
            var7.field21288 = var7.getYA();
            var7.setSelfVisible(this.matches(wp));
            this.field21209.add(var7);
            this.addToList(var7);
            var7.onClick((var2x, var3x) -> {
                if (!var7.method13216()) {
                    this.onSelect.accept(var7.waypoint);
                }
            });
            var7.goButton.onClick((screen, button) -> this.onGoto.accept(var7.waypoint));
            var7.onPress(
                    var3x -> {
                        WaypointStore store = W2Services.waypoints();
                        if (store != null) {
                            store.remove(var7.waypoint.id());
                        }

                        this.buttonList.method13237(var7);
                        this.field21209.remove(var3x);
                    }
            );
        }
    }

    /** W2: syncs rows with the store after an outside change (add, edit, remove), keeping row order and animation. */
    public void sync(List<com.mentalfrostbyte.jello.waypoint.Waypoint> waypoints) {
        List<UUID> ids = new ArrayList<>();
        for (com.mentalfrostbyte.jello.waypoint.Waypoint wp : waypoints) {
            ids.add(wp.id());
            Waypoint row = this.row(wp.id());
            if (row == null) {
                this.addWaypoint(wp);
            } else {
                row.setWaypoint(wp);
            }
        }

        for (Waypoint row : new ArrayList<>(this.field21209)) {
            if (!ids.contains(row.waypoint.id())) {
                this.buttonList.method13237(row);
                this.field21209.remove(row);
            }
        }

        this.applyFilter();
    }

    /** W2: search text and dimension filter; null dimension = all. */
    public void setFilter(String query, @Nullable ResourceKey<Level> dimension) {
        this.query = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        this.dimension = dimension;
        this.applyFilter();
    }

    public void setSelected(@Nullable UUID id) {
        for (Waypoint row : this.field21209) {
            row.selected = id != null && id.equals(row.waypoint.id());
        }
    }

    public @Nullable Waypoint row(UUID id) {
        for (Waypoint row : this.field21209) {
            if (row.waypoint.id().equals(id)) {
                return row;
            }
        }

        return null;
    }

    private void applyFilter() {
        for (Waypoint row : this.field21209) {
            row.setSelfVisible(this.matches(row.waypoint));
        }
    }

    private boolean matches(com.mentalfrostbyte.jello.waypoint.Waypoint wp) {
        if (this.dimension != null && wp.dim() != this.dimension) {
            return false;
        }

        return this.query.isEmpty() || wp.name().toLowerCase(Locale.ROOT).contains(this.query);
    }

    private int visibleCount() {
        int count = 0;
        for (Waypoint row : this.field21209) {
            if (row.isSelfVisible()) {
                count++;
            }
        }

        return count;
    }

    /** W2: true when the filter hides every row (MapPanel draws the empty-state line). */
    public boolean isEmptyView() {
        return this.visibleCount() == 0;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.field21209.sort((var0, var1x) -> var0.field21288 < var1x.field21288 + var0.getHeightA() / 2 ? -1 : 1);
        int var5 = 0;
        if (this.field21213 != null && !this.field21213.method13216() && this.field21212) {
            this.field21213.method13608();
            this.field21213 = null;
            this.field21212 = false;
        }

        for (Waypoint var7 : this.field21209) {
            if (!var7.isSelfVisible()) {
                continue;
            }

            if (!var7.method13216() && var7.field21290.getDirection() == Animation.Direction.BACKWARDS) {
                var7.field21288 = var5 + 5;
            } else {
                var7.field21288 = var7.getYA();
            }

            var5 += var7.getHeightA();
        }

        boolean dragging = false;
        for (Waypoint var11 : this.field21209) {
            if (var11.method13216()) {
                dragging = true;
                this.field21211.changeDirection(Animation.Direction.FORWARDS);
                if (newHeight > this.method13271() + 10
                        && newHeight < this.method13271() + 50
                        && newWidth < this.method13272() + this.getHeightA() - 10
                        && newWidth > this.method13272() + this.getHeightA() - 50) {
                    this.field21212 = true;
                    this.field21213 = var11;
                } else {
                    this.field21212 = false;
                    this.field21213 = null;
                }
                break;
            }
        }

        if (!dragging) {
            if (this.wasDragging) {
                this.persistOrder();
            }

            this.field21211.changeDirection(Animation.Direction.BACKWARDS);
        }

        this.wasDragging = dragging;
    }

    /**
     * W2: the old code rewrote the whole file (and reversed it) every frame after a drag. Now one reorder call
     * when the drag ends; hidden rows keep their slots, visible rows take the visible order.
     */
    private void persistOrder() {
        WaypointStore store = W2Services.waypoints();
        if (store == null) {
            return;
        }

        List<UUID> full = new ArrayList<>();
        for (com.mentalfrostbyte.jello.waypoint.Waypoint wp : store.all()) {
            full.add(wp.id());
        }

        List<UUID> visible = new ArrayList<>();
        for (Waypoint row : this.field21209) {
            if (row.isSelfVisible()) {
                visible.add(row.waypoint.id());
            }
        }

        int next = 0;
        for (int i = 0; i < full.size() && next < visible.size(); i++) {
            if (visible.contains(full.get(i))) {
                full.set(i, visible.get(next++));
            }
        }

        store.reorder(full);
    }

    @Override
    public void draw(float partialTicks) {
        float var4 = Math.min(1.0F, 0.21F * (60.0F / (float) Minecraft.getInstance().getFps()));

        for (Waypoint var6 : this.field21209) {
            if (!var6.method13216()) {
                float var7 = (float) (var6.getYA() - var6.field21288) * var4;
                if (Math.round(var7) == 0 && var7 > 0.0F) {
                    var7 = 1.0F;
                } else if (Math.round(var7) == 0 && var7 < 0.0F) {
                    var7 = -1.0F;
                }

                var6.setYA(Math.round((float) var6.getYA() - var7));
            }
        }

        super.draw(partialTicks);
        if (this.isEmptyView()) {
            String empty = this.query.isEmpty() ? "No waypoints here yet" : "Nothing matches \"" + this.query + "\"";
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (this.xA + 30), (float) (this.yA + 20), empty,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F * partialTicks));
        }

        int var8 = Math.round(QuadraticEasing.easeInQuad(1.0F - this.field21211.calcPercent(), 0.0F, 1.0F, 1.0F) * 30.0F);
        RenderUtil.drawImage(
                (float) (this.xA - var8 + 18),
                (float) (this.heightA - 46),
                22.0F,
                26.0F,
                Resources.trashcanPNG,
                RenderUtil2.applyAlpha(!this.field21212 ? ClientColors.DEEP_TEAL.getColor() : ClientColors.PALE_YELLOW.getColor(), this.field21211.calcPercent() * 0.5F),
                false
        );
    }
}

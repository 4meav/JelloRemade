package com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.IconSelect;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.others.BadgeSelect;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.compat.gl.GL11;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * The Maps popover. The old one (create a waypoint at a right-clicked map spot) is kept as "create" mode,
 * drawn exactly as before: 214 px wide, 10 px radius, the select arrow, the 25 px-inset separator at y 68, the
 * name field, the colour badges and the "Add" text button. W2 adds an icon row (+30 px), Y in the coordinates
 * field ("x z" or "x y z") and the dimension. "Edit" mode is the detail card for an existing waypoint: same
 * frame, 260 x 340, edits apply live, plus Copy / Share / Delete and the big Goto (Stop while it is the goal).
 */
public class WaypointPanel extends Element {
    private final List<Button> field20723 = new ArrayList<Button>();
    private final Date field20724;
    private boolean field20725 = false;
    private Date field20726;
    public Vec3i field20727;
    public TextField field20728;
    public TextField field20729;
    public BadgeSelect field20730;
    private final List<Class9073> field20731 = new ArrayList<Class9073>();

    // ---- W2 ----
    public IconSelect iconSelect;
    /** Dimension a created waypoint gets (the player's). */
    private final ResourceKey<Level> dimension;
    /** Edit mode: the waypoint being edited (kept current), else null. */
    public @Nullable Waypoint editing;
    private ActionButton gotoButton;
    private TextButton copyButton;
    private TextButton shareButton;
    private TextButton deleteButton;
    private TextButton sendButton;
    private TextButton cancelShareButton;
    private TextButton hubButton;
    private boolean sharing;
    private long deleteArmedAt;
    private long copiedAt;
    private @Nullable String error;
    /** Opens the Baritone Hub (MapsScreen wires it). */
    public Runnable onOpenHub = () -> {
    };
    /** Called after Delete removes the waypoint (MapsScreen closes the card). */
    public Runnable onDeleted = () -> {
    };

    /** Old constructor: create at a map spot (Y unknown). */
    public WaypointPanel(CustomGuiScreen var1, String var2, int var3, int var4, Vec3i var5) {
        this(var1, var2, var3, var4, new BlockPos(var5.getX(), 0, var5.getZ()), false, W2Services.playerDimension());
    }

    /** W2: create mode with an optional known Y ("Add at my position"). */
    public WaypointPanel(CustomGuiScreen var1, String var2, int var3, int var4, BlockPos pos, boolean yKnown, ResourceKey<Level> dimension) {
        super(var1, var2, var3 - 107, var4 + 10, 214, 218, ColorHelper.field27961, "", false);
        this.dimension = dimension;
        this.field20727 = pos;
        this.place();
        this.field20724 = new Date();
        this.setReAddChildren(true);
        this.setListening(false);
        TextButton var8;
        this.addToList(
                var8 = new TextButton(
                        this,
                        "addButton",
                        this.widthA - 66,
                        this.heightA - 60,
                        ResourceRegistry.JelloLightFont25.getWidth(JelloText.t("screens.common.add", "Add")),
                        50,
                        ColorHelper.field27961,
                        JelloText.t("screens.common.add", "Add"),
                        ResourceRegistry.JelloLightFont25
                )
        );
        var8.onClick((var1x, var2x) -> {
            Waypoint created = this.buildWaypoint();
            if (created != null) {
                this.method13132(created);
            }
        });
        this.addToList(this.field20729 = new TextField(this, "Name", 20, 7, this.widthA - 40, 60, TextField.field20741, JelloText.t("screens.waypoints.defaultName", "My waypoint"), JelloText.t("screens.waypoints.defaultName", "My waypoint")));
        this.field20729.method13148();
        this.field20729.setRoundedThingy(false);
        this.addToList(this.field20730 = new BadgeSelect(this, "badgeSelect", 0, 86));
        this.addToList(this.iconSelect = new IconSelect(this, "iconSelect", 0, 116, WaypointIcons.PIN));
        String coords = yKnown ? pos.getX() + " " + pos.getY() + " " + pos.getZ() : pos.getX() + " " + pos.getZ();
        this.addToList(
                this.field20728 = new TextField(
                        this,
                        "Coords",
                        20,
                        this.heightA - 58,
                        this.widthA - 100,
                        20,
                        TextField.field20741,
                        coords,
                        coords
                )
        );
        this.field20728.setRoundedThingy(false);
        this.field20728.setFont(ResourceRegistry.JelloLightFont18);
    }

    /** W2: edit mode for an existing waypoint, anchored at its map pin. */
    public WaypointPanel(CustomGuiScreen parent, String name, int anchorX, int anchorY, Waypoint waypoint) {
        super(parent, name, anchorX - 130, anchorY + 10, 260, 340, ColorHelper.field27961, "", false);
        this.dimension = waypoint.dim();
        this.editing = waypoint;
        this.field20727 = waypoint.pos();
        this.place();
        this.field20724 = new Date();
        this.setReAddChildren(true);
        this.setListening(false);

        this.addToList(this.field20729 = new TextField(this, "Name", 20, 7, this.widthA - 40, 60, TextField.field20741, waypoint.name(), JelloText.t("screens.waypoints.name", "Name")));
        this.field20729.setRoundedThingy(false);
        this.field20729.addChangeListener(field -> {
            String text = field.getText().trim();
            if (!text.isEmpty()) {
                this.apply(this.editing.withName(text));
            }
        });
        this.addToList(this.field20730 = new BadgeSelect(this, "badgeSelect", 0, 86, waypoint.color()));
        this.field20730.onPress(element -> this.apply(this.editing.withLook(this.field20730.field21296, this.editing.icon())));
        this.addToList(this.iconSelect = new IconSelect(this, "iconSelect", 0, 116, waypoint.icon()));
        this.iconSelect.onPress(element -> this.apply(this.editing.withLook(this.editing.color(), this.iconSelect.selected)));

        String coords = W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()).replace("~", "").replace("  ", " ");
        this.addToList(this.field20728 = new TextField(this, "Coords", 20, 140, this.widthA - 40, 26, TextField.field20741, coords, "x y z"));
        this.field20728.setRoundedThingy(false);
        this.field20728.setFont(ResourceRegistry.JelloLightFont18);
        this.field20728.addChangeListener(field -> {
            int[] parsed = W2Services.parseCoords(field.getText());
            if (parsed != null) {
                boolean yKnown = parsed[1] != Integer.MIN_VALUE;
                this.apply(this.editing.withPos(new BlockPos(parsed[0], yKnown ? parsed[1] : this.editing.pos().getY(), parsed[2]), yKnown));
            }
        });

        this.addToList(this.copyButton = new TextButton(this, "copy", 20, 196, w18(JelloText.t("screens.common.copy", "Copy")), 24, ColorHelper.field27961, JelloText.t("screens.common.copy", "Copy"), ResourceRegistry.JelloLightFont18));
        this.copyButton.onClick((screen, button) -> {
            W2Services.copyToClipboard(W2Services.shareText(this.editing));
            this.copiedAt = System.currentTimeMillis();
        });
        this.addToList(this.shareButton = new TextButton(this, "share", 80, 196, w18(JelloText.t("screens.waypoints.share", "Share")), 24, ColorHelper.field27961, JelloText.t("screens.waypoints.share", "Share"), ResourceRegistry.JelloLightFont18));
        this.shareButton.onClick((screen, button) -> this.setSharing(true));
        ColorHelper red = new ColorHelper(ClientColors.PALE_YELLOW.getColor());
        this.addToList(this.deleteButton = new TextButton(this, "delete", this.widthA - 20 - w18(JelloText.t("screens.waypoints.deleteConfirm", "Delete?")), 196, w18(JelloText.t("screens.waypoints.deleteConfirm", "Delete?")), 24, red, JelloText.t("screens.common.delete", "Delete"), ResourceRegistry.JelloLightFont18));
        this.deleteButton.onClick((screen, button) -> this.onDeleteClicked());
        this.addToList(this.sendButton = new TextButton(this, "send", 20, 196, w18(JelloText.t("screens.waypoints.sendToChat", "Send to chat")), 24, ColorHelper.field27961, JelloText.t("screens.waypoints.sendToChat", "Send to chat"), ResourceRegistry.JelloLightFont18));
        this.sendButton.onClick((screen, button) -> {
            if (!W2Services.sendChat(W2Services.shareText(this.editing))) {
                this.error = JelloText.t("screens.waypoints.notConnected", "Not connected to a server");
            }

            this.setSharing(false);
        });
        this.addToList(this.cancelShareButton = new TextButton(this, "cancelShare", this.widthA - 20 - w18(JelloText.t("screens.common.cancel", "Cancel")), 196, w18(JelloText.t("screens.common.cancel", "Cancel")), 24, ColorHelper.field27961, JelloText.t("screens.common.cancel", "Cancel"), ResourceRegistry.JelloLightFont18));
        this.cancelShareButton.onClick((screen, button) -> this.setSharing(false));
        this.setSharing(false);

        this.addToList(this.gotoButton = new ActionButton(this, "goto", 20, 232, this.widthA - 40, 44, ActionButton.BLUE, W2Services.gotoLabel()));
        this.gotoButton.onClick((screen, button) -> this.onGotoClicked());
        this.addToList(this.hubButton = new TextButton(this, "hub", 20, 304, w18(JelloText.t("screens.waypoints.hub", "Baritone Hub »")), 24, ColorHelper.field27961, JelloText.t("screens.waypoints.hub", "Baritone Hub »"), ResourceRegistry.JelloLightFont14));
        this.hubButton.onClick((screen, button) -> this.onOpenHub.run());
    }

    /** Old placement (below the anchor, or above when it would leave the window) plus a horizontal clamp. */
    private void place() {
        int windowWidth = Minecraft.getInstance().getWindow().getScreenWidth();
        if (this.yA + this.heightA <= Minecraft.getInstance().getWindow().getScreenHeight()) {
            this.yA += 10;
        } else {
            this.yA = this.yA - (this.heightA + 27);
            this.field20725 = true;
        }

        this.yA = Math.max(10, this.yA);
        this.xA = Math.max(10, Math.min(this.xA, windowWidth - this.widthA - 10));
    }

    private void apply(Waypoint updated) {
        this.editing = updated;
        WaypointStore store = W2Services.waypoints();
        store.update(updated);
    }

    private void setSharing(boolean sharing) {
        this.sharing = sharing;
        this.copyButton.setSelfVisible(!sharing);
        this.shareButton.setSelfVisible(!sharing);
        this.deleteButton.setSelfVisible(!sharing);
        this.sendButton.setSelfVisible(sharing);
        this.cancelShareButton.setSelfVisible(sharing);
    }

    private void onDeleteClicked() {
        long now = System.currentTimeMillis();
        if (now - this.deleteArmedAt < 3000L) {
            WaypointStore store = W2Services.waypoints();
            store.remove(this.editing.id());

            this.onDeleted.run();
        } else {
            this.deleteArmedAt = now;
        }
    }

    private boolean isGoal() {
        return this.editing != null && W2Services.isActiveGoal(this.editing);
    }

    private void onGotoClicked() {
        this.error = W2Services.gotoOrStop(this.editing);
    }

    /** Shows a Goto failure that happened outside the panel (the list's Go button). */
    public void showError(@Nullable String error) {
        this.error = error;
    }

    /** Builds the C6 waypoint from the create fields; null when the coordinates do not parse. */
    private @Nullable Waypoint buildWaypoint() {
        int[] parsed = W2Services.parseCoords(this.field20728.getText());
        BlockPos pos;
        boolean yKnown;
        if (parsed == null) {
            pos = new BlockPos(this.field20727.getX(), this.field20727.getY(), this.field20727.getZ());
            yKnown = false;
        } else {
            yKnown = parsed[1] != Integer.MIN_VALUE;
            pos = new BlockPos(parsed[0], yKnown ? parsed[1] : 64, parsed[2]);
        }

        String name = this.field20729.getText().trim().isEmpty() ? JelloText.t("screens.waypoints.defaultName", "My waypoint") : this.field20729.getText().trim();
        return new Waypoint(UUID.randomUUID(), name, pos, yKnown, this.dimension, this.field20730.field21296, this.iconSelect.selected, Waypoint.Type.MANUAL, true);
    }

    public Vec3i method13130() {
        int[] parsed = W2Services.parseCoords(this.field20728.getText());
        if (parsed != null) {
            return new Vec3i(parsed[0], parsed[1] == Integer.MIN_VALUE ? 0 : parsed[1], parsed[2]);
        }

        return this.field20727;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (this.editing != null) {
            boolean goal = this.isGoal();
            this.gotoButton.restyle(goal ? JelloText.t("screens.common.stop", "Stop") : W2Services.gotoLabel(this.editing), goal ? ActionButton.RED : ActionButton.BLUE);
            this.gotoButton.setEnabled(W2Services.inWorld());
            this.deleteButton.setText(System.currentTimeMillis() - this.deleteArmedAt < 3000L ? JelloText.t("screens.waypoints.deleteConfirm", "Delete?") : JelloText.t("screens.common.delete", "Delete"));
            this.copyButton.setText(System.currentTimeMillis() - this.copiedAt < 1500L ? JelloText.t("screens.waypoints.copied", "Copied") : JelloText.t("screens.common.copy", "Copy"));
        }
    }

    @Override
    public void draw(float partialTicks) {
        partialTicks = Animation.calculateProgressWithReverse(this.field20724, this.field20726, 250.0F, 120.0F);
        float var4 = EasingFunctions.easeOutBack(partialTicks, 0.0F, 1.0F, 1.0F);
        this.method13279(0.8F + var4 * 0.2F, 0.8F + var4 * 0.2F);
        this.method13284((int) ((float) this.widthA * 0.2F * (1.0F - var4)) * (!this.field20725 ? 1 : -1));
        super.method13224();
        int var5 = 10;
        int var6 = RenderUtil2.applyAlpha(-723724, QuadraticEasing.easeOutQuad(partialTicks, 0.0F, 1.0F, 1.0F));
        RenderUtil.drawRoundedRect(
                (float) (this.xA + var5 / 2),
                (float) (this.yA + var5 / 2),
                (float) (this.widthA - var5),
                (float) (this.heightA - var5),
                35.0F,
                partialTicks
        );
        RenderUtil.drawRoundedRect(
                (float) (this.xA + var5 / 2),
                (float) (this.yA + var5 / 2),
                (float) (this.xA - var5 / 2 + this.widthA),
                (float) (this.yA - var5 / 2 + this.heightA),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), partialTicks * 0.25F)
        );
        RenderUtil.drawRoundedRect((float) this.xA, (float) this.yA, (float) this.widthA, (float) this.heightA, (float) var5, var6);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) this.xA, (float) this.yA, 0.0F);
        GL11.glRotatef(!this.field20725 ? -90.0F : 90.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-this.xA), (float) (-this.yA), 0.0F);
        RenderUtil.drawImage(
                (float) (this.xA + (!this.field20725 ? 0 : this.heightA)),
                (float) this.yA + (float) ((this.widthA - 47) / 2) * (!this.field20725 ? 1.0F : -1.58F),
                18.0F,
                47.0F,
                Resources.selectPNG,
                var6
        );
        GL11.glPopMatrix();
        RenderUtil.drawRoundedRect(
                (float) (this.xA + 25),
                (float) (this.yA + 68),
                (float) (this.xA + this.widthA - 25),
                (float) (this.yA + 69),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.05F * partialTicks)
        );
        if (this.editing != null) {
            this.drawEditDetails(partialTicks);
        } else {
            // W2: the dimension the new waypoint will be saved in, under the coordinates field (the popover is 18 px taller).
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (this.xA + 20), (float) (this.yA + this.heightA - 32),
                    W2Services.dimensionName(this.dimension), RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F * partialTicks));
        }

        super.draw(partialTicks);
    }

    /** Edit-mode text that is not a widget: the dimension/distance line, the share preview, the status/error line. */
    private void drawEditDetails(float partialTicks) {
        Waypoint wp = this.editing;
        float x = (float) (this.xA + 20);
        if (this.sharing) {
            JelloDraw.note(x, (float) (this.yA + 174), JelloText.t("screens.waypoints.sendsToChat", "Sends to chat: {0}", W2Services.shareText(wp)), partialTicks);
        } else {
            StringBuilder line = new StringBuilder(W2Services.dimensionName(wp.dim()));
            double distance = W2Services.distanceTo(wp.pos(), wp.dim(), wp.yKnown());
            if (distance >= 0) {
                line.append(" · ").append(W2Services.formatDistance(distance));
            }

            ResourceKey<Level> other = wp.dim() == Level.OVERWORLD ? Level.NETHER : wp.dim() == Level.NETHER ? Level.OVERWORLD : null;
            BlockPos converted = other == null ? null : W2Services.convert(wp.pos(), wp.dim(), other);
            if (converted != null) {
                line.append(" · ").append(W2Services.dimensionName(other)).append(' ').append(converted.getX()).append(' ').append(converted.getZ());
            }

            JelloDraw.note(x, (float) (this.yA + 174), line.toString(), partialTicks);
        }

        RenderUtil.drawRoundedRect(
                (float) (this.xA + 25), (float) (this.yA + 224), (float) (this.xA + this.widthA - 25), (float) (this.yA + 225),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.05F * partialTicks)
        );
        String status;
        PathStatus path = W2Services.pathing().status();
        if (this.error != null) {
            status = this.error;
        } else if (this.isGoal()) {
            status = JelloDraw.join(JelloDraw.stateLabel(path.state()), W2Services.formatEta(path.etaTicks()), W2Services.formatDistance(path.distance()));
            JelloDraw.bar((float) (this.xA + 20), (float) (this.yA + 280), (float) (this.widthA - 40), path.progress(), JelloDraw.stateColor(path.state()), partialTicks);
        } else if (!W2Services.hasBaritone()) {
            String reason = W2Services.pathing().unavailableReason();
            status = reason != null ? reason : JelloText.t("screens.waypoints.guideMode", "Guide mode: arrow and distance only");
        } else {
            status = null;
        }

        if (status != null) {
            JelloDraw.note(x, (float) (this.yA + 288), status, partialTicks);
        }
    }

    public final void method13131(Class9073 var1) {
        this.field20731.add(var1);
    }

    public final void method13132(Waypoint created) {
        for (Class9073 var7 : this.field20731) {
            var7.method33814(this, created);
        }
    }

    /** W2: the create callback now hands over the finished C6 waypoint. */
    public interface Class9073 {
       void method33814(WaypointPanel var1, Waypoint created);
    }

    /** Width of a Light 18 action label. */
    private static int w18(String text) {
        return ResourceRegistry.JelloLightFont18.getWidth(text);
    }
}

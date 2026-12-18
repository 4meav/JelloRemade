package com.mentalfrostbyte.jello.gui.impl.jello.via;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.JelloLabel;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The Jello Portal on the multiplayer screen (port of upstream {@code gui.impl.jello.viamcp.JelloPortalScreen}, which
 * replaced the 1.16 {@code MultiplayerScreen} in both main menus): "Jello Portal:" and a version slider in the header,
 * next to a left-shifted title. Upstream drove ViaMCP; this drives ViaFabricPlus through {@link ViaCompat}.
 * <ul>
 *   <li>Shown only in Jello mode and only while ViaFabricPlus is present (Classic mode keeps ViaFabricPlus' own
 *   button, by the user's scope decision).</li>
 *   <li>Moving the slider sets ViaFabricPlus' global version, the same call its own version screen makes; nothing
 *   else ever changes it. Changes made elsewhere (ViaFabricPlus' screen) move the slider.</li>
 *   <li>A server pinned to a version in ViaFabricPlus' edit-server screen keeps its pin (ViaFabricPlus applies it on
 *   connect); selecting it shows the pin in the slider's tooltip.</li>
 *   <li>Keeps clear of other header buttons, ViaFabricPlus' "ViaFabricPlus" button included ({@link PortalLayout}).</li>
 * </ul>
 * Installed by {@code mixin.via.JoinMultiplayerScreenMixin}.
 */
public final class JelloPortal {
    public static final String LABEL = "Jello Portal:";

    private final JelloPortalSlider slider;
    private final StringWidget label;
    private final Font font;
    private final Consumer<AbstractWidget> adder;
    private @Nullable TargetVersion shownPin;
    private @Nullable ServerData shownPinFor;

    private JelloPortal(Font font, Consumer<AbstractWidget> adder) {
        this.font = font;
        this.adder = adder;
        TargetVersion current = ViaCompat.targetVersion();
        List<TargetVersion> stops = PortalLayout.sliderVersions(ViaCompat.availableVersions(), current);
        this.slider = new JelloPortalSlider(0, PortalLayout.SLIDER_Y, PortalLayout.SLIDER_WIDTH, stops, current, ViaCompat::setTargetVersion);
        this.label = new JelloLabel(Component.literal(LABEL), font);
        this.label.setY(PortalLayout.TEXT_Y);
    }

    /** Jello mode with ViaFabricPlus present. */
    public static boolean shouldShow() {
        Client client = Client.getInstance();
        return client != null && client.clientMode.isJello() && ViaCompat.isPresent();
    }

    /** Creates the portal and adds its widgets through {@code adder} (the screen's addRenderableWidget), or null. */
    public static @Nullable JelloPortal attach(Font font, Consumer<AbstractWidget> adder) {
        if (!shouldShow()) {
            return null;
        }
        JelloPortal portal = new JelloPortal(font, adder);
        adder.accept(portal.label);
        adder.accept(portal.slider);
        return portal;
    }

    public JelloPortalSlider slider() {
        return this.slider;
    }

    public StringWidget label() {
        return this.label;
    }

    /** The ViaFabricPlus pin of the selected server shown in the tooltip, or null. */
    public @Nullable TargetVersion shownPin() {
        return this.shownPin;
    }

    /**
     * Places the portal and the screen title, keeping clear of every other widget in the header.
     *
     * @param children the screen's widgets (the title is the {@link StringWidget} showing {@code title})
     */
    public void layout(int width, int headerHeight, Component title, List<? extends GuiEventListener> children) {
        StringWidget titleWidget = null;
        List<PortalLayout.Box> obstacles = new ArrayList<>();
        for (GuiEventListener child : children) {
            if (!(child instanceof AbstractWidget widget) || widget == this.slider || widget == this.label) {
                continue;
            }
            if (widget instanceof StringWidget text && titleWidget == null && Objects.equals(text.getMessage(), title)) {
                titleWidget = text;
                continue;
            }
            if (widget.isVisible() && widget.getY() < headerHeight && widget.getY() + widget.getHeight() > 0) {
                obstacles.add(new PortalLayout.Box(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
            }
        }

        PortalLayout.Placement placement = PortalLayout.compute(width, this.font.width(title), this.font.width(LABEL), obstacles);
        this.slider.setPosition(placement.sliderX(), PortalLayout.SLIDER_Y);
        this.slider.setWidth(placement.sliderWidth());
        this.slider.setVisible(placement.showSlider());
        this.label.setPosition(placement.labelX(), PortalLayout.TEXT_Y);
        this.label.setVisible(placement.showLabel());
        if (titleWidget != null) {
            titleWidget.setVisible(placement.showTitle());
            titleWidget.setPosition(placement.titleX(), placement.showSlider() ? PortalLayout.TEXT_Y : titleWidget.getY());
        }
    }

    /** Every tick: follow outside version changes and show the selected server's ViaFabricPlus pin. */
    public void tick(@Nullable ServerData selected) {
        this.slider.sync(ViaCompat.targetVersion());

        TargetVersion pin = selected == null ? null : ViaCompat.serverVersion(selected);
        if (selected != this.shownPinFor || !Objects.equals(pin, this.shownPin)) {
            this.shownPinFor = selected;
            this.shownPin = pin;
            this.slider.setTooltip(pin == null ? null : Tooltip.create(Component.literal(
                    JelloText.t("screens.portal.pinned", "\"{0}\" connects with {1} (set for this server in {2})", selected.name, pin.name(), ViaCompat.modName()))));
        }
    }

    /** TODO(release-remove): lets the SIGMA_VIA_TEST harness stand in for ViaFabricPlus' header button. */
    public void addDevWidget(AbstractWidget widget) {
        this.adder.accept(widget);
    }
}

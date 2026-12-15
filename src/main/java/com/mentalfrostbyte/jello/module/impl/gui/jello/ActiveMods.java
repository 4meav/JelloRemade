package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderGUI;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.NotNull;
import org.newdawn.slick.TrueTypeFont;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Jello array list, top right. Port of upstream {@code module/impl/gui/jello/ActiveMods} (f07acc6b), verbatim except:
 * <ul>
 *   <li>26.3 names: hideGUI/showDebugInfo via {@link HudState}; window size in Sigma units; scoreboard API.</li>
 *   <li>{@code onGUI}: 1.16 translated the global GL matrix around the scoreboard draw. On 26.3 the translate goes
 *       through {@code EventRenderGUI}'s graphics pose (contract change request CR-M6-1, lane A fires it by wrapping
 *       {@code VanillaHudElements.SCOREBOARD}).</li>
 *   <li>F3 right column: {@code overlayDebug.debugInfoRight.size()} comes from the {@code mixin.hud} line counter.</li>
 *   <li>HUD editor: the list registers as a movable element ({@link ModuleHudElement}).</li>
 *   <li>Module suffixes (CR-A-1): the list is sorted by the whole line's width (1.16: the name's), so the stair step
 *       holds. It is re-sorted when the enabled set or a suffix's text changes.</li>
 *   <li>"Animations" (1.16: a 150 ms scale-in): rows slide in from the right edge and back out, fading, and every row
 *       glides to its slot when the list reorders or a row above it comes or goes. Both run on lane UX's shared
 *       {@link Spring}, so the list moves like the UX screens. A row that is switched on gives a 300 ms accent glow,
 *       started on the frame the activate sound plays. At rest every row sits exactly on its 1.16 slot, so a still
 *       list draws exactly as in 1.16. With Animations off rows appear, vanish and reorder at once, as in 1.16.</li>
 * </ul>
 */
public class ActiveMods extends Module {
    /** Length of the glow a row gives when its module is switched on. */
    private static final long PULSE_MS = 300L;
    private int totalHeight;
    public TrueTypeFont font = ResourceRegistry.JelloLightFont20;
    private final List<Module> activeModules = new ArrayList<>();
    /** Enabled modules and their suffixes at the last sort; a change re-sorts. */
    private int sortedState;
    private final Map<Module, Row> rows = new HashMap<>();

    /** One list row's motion: how far it is shown (0 hidden, 1 in place), its top, and its last switch-on. */
    private static final class Row {
        final Spring shown;
        final Spring y = new Spring(0.0F, Spring.DEFAULT_OMEGA);
        /** The row was drawn last frame, so it glides to a new slot instead of jumping there. */
        boolean placed;
        boolean wasEnabled;
        long pulseStart = Long.MIN_VALUE;

        Row(boolean enabled) {
            this.shown = new Spring(enabled ? 1.0F : 0.0F, Spring.SOFT_OMEGA);
            this.wasEnabled = enabled;
        }
    }
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.activemods");

    public ActiveMods() {
        super(ModuleCategory.GUI, "ActiveMods", "Renders active mods");
        this.registerSetting(new ModeSetting("Size", "The font size", 0, "Normal", "Small", "Tiny"));
        this.registerSetting(new BooleanSetting("Animations", "Slide, reorder and toggle animations", true));
        this.registerSetting(new BooleanSetting("Sound", "Toggle sound", true));
        this.getSettingMap().get("Size").addObserver(set -> this.setFontSize());
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    @Override
    public void onEnable() {
        this.setFontSize();
    }

    private void setFontSize() {
        switch (getStringSettingValueByName("Size")) {
            case "Normal":
                this.font = ResourceRegistry.JelloLightFont20;
                break;
            case "Small":
                this.font = ResourceRegistry.JelloLightFont18;
                break;
            default:
                this.font = ResourceRegistry.JelloLightFont14;
        }
    }

    @Override
    public void initialize() {
        this.activeModules.clear();
        this.rows.clear();

        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getCategory() != ModuleCategory.GUI) {
                this.activeModules.add(module);
                this.rows.put(module, new Row(module.isEnabled()));
            }
        }

        this.activeModules.sort(LINE_WIDTH);
        this.sortedState = this.enabledState();
    }

    /** Order-independent: which modules are on and what their suffixes say. */
    private int enabledState() {
        int state = 0;
        for (Module module : this.activeModules) {
            if (module.isEnabled()) {
                state += 31 * System.identityHashCode(module) + Objects.hashCode(module.getSuffix());
            }
        }
        return state;
    }

    @EventTarget
    public void onGUI(EventRenderGUI event) {
        if (Client.getInstance().clientMode == ClientMode.CLASSIC) return;
        if (!this.isEnabled()) return;
        if (mc.player != null) {
            if (!event.pre) {
                shiftScoreboard(event, (float) (-this.totalHeight));
            } else {
                Collection<PlayerScoreEntry> scores = getScores();
                int offset = 0;

                for (Module module : this.activeModules) {
                    if (module.isEnabled()) {
                        offset++;
                    }
                }

                int y = 23 + offset * (this.font.getHeight() + 1) + com.mentalfrostbyte.jello.atlas.hud.AtlasHudEntry.topRightReserved();
                int totalScores = scores.size();

                // 1.16 read the framebuffer height (= window height at scaleFactor 1).
                int windowHeight = mc.getWindow().getHeight();
                int windowCenterY = windowHeight / 2 - (9 + 5) * (totalScores - 3 + 2);

                if (y <= windowCenterY || this.hudElement.isMoved()) {
                    this.totalHeight = 0;
                } else {
                    this.totalHeight = (y - windowCenterY) / 2;
                    shiftScoreboard(event, (float) this.totalHeight);
                }
            }
        }
    }

    /**
     * 1.16 {@code GL11.glTranslatef(0, dy, 0)} around {@code renderScoreboard}: lane A fires EventRenderGUI pre/post
     * around the sidebar with the HUD's extractor, so the pre shift is undone by the post shift.
     */
    private static void shiftScoreboard(EventRenderGUI event, float dy) {
        event.getGraphics().pose().translate(0.0F, dy);
    }

    private @NotNull Collection<PlayerScoreEntry> getScores() {
        Scoreboard scoreboard = mc.level.getScoreboard();
        Objective scoreobjective = null;
        PlayerTeam playerTeam = scoreboard.getPlayersTeam(mc.player.getScoreboardName());

        if (playerTeam != null && playerTeam.getColor().isPresent()) {
            scoreobjective = scoreboard.getDisplayObjective(playerTeam.getColor().get().displaySlot());
        }

        Objective scoreObjective = scoreobjective != null ? scoreobjective : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        // 1.16 getSortedScores(null) returned an empty list.
        return scoreObjective == null ? Collections.emptyList() : scoreboard.listPlayerScores(scoreObjective);
    }

    @EventTarget
    public void onRender(EventRender2DOffset event) {
        if (Client.getInstance().clientMode == ClientMode.CLASSIC) return;
        if (mc.player != null) {
            boolean animated = this.getBooleanValueFromSettingName("Animations");
            long now = SigmaClock.millis();
            for (Module module : this.activeModules) {
                Row row = this.row(module);
                boolean enabled = module.isEnabled();
                if (enabled && !row.wasEnabled) {
                    row.pulseStart = now; // Module.setEnabled played the activate sound this frame
                }
                row.wasEnabled = enabled;
                row.shown.target(enabled ? 1.0F : 0.0F);
                if (!animated) {
                    row.shown.snap(enabled ? 1.0F : 0.0F);
                }
            }

            boolean resorted = false;
            int state = this.enabledState();
            if (state != this.sortedState) {
                this.sortedState = state;
                List<Module> before = new ArrayList<>(this.activeModules);
                this.activeModules.sort(LINE_WIDTH);
                resorted = !before.equals(this.activeModules);
            }

            if (!HudState.isHudHidden() && this.hudElement.isShown()) {
                int margin = 10;
                float scale = 1;
                int screenWidth = HudState.width();
                int screenHeight = margin - 4;

                if (this.font == ResourceRegistry.JelloLightFont14) {
                    margin -= 3;
                }

                if (HudState.isDebugOpen()) {
                    screenHeight = (int) ((double) (DebugOverlayLines.rightLineCount() * 9) * HudState.guiScale() + 7.0);
                }

                screenHeight += com.mentalfrostbyte.jello.atlas.hud.AtlasHudEntry.topRightReserved(); // under MiniMap 2
                int startY = screenHeight;
                int maxWidth = 0;
                float listHeight = 0.0F;
                for (Module module : this.activeModules) {
                    float shown = shownOf(this.row(module));
                    if (shown > 0.0F) {
                        maxWidth = Math.max(maxWidth, this.font.getWidth(lineOf(module)));
                        listHeight += (this.font.getHeight() + scale) * room(shown);
                    }
                }
                this.hudElement.track(screenWidth - margin - maxWidth, startY, maxWidth, Math.max(1, Math.round(listHeight)));
                this.hudElement.pushPlacement();

                int color = RenderUtil2.applyAlpha(-1, 0.95F);

                for (Module module : this.activeModules) {
                    Row row = this.row(module);
                    float transparency = shownOf(row);
                    if (transparency <= 0.0F) {
                        row.placed = false;
                        continue;
                    }

                    // The row's slot is screenHeight; it glides there when the slot moves (Animations on).
                    if (!animated || !row.placed || !resorted && row.y.settled()) {
                        // Rows track the opening and closing of rows above them directly (that is already smooth);
                        // they glide on a spring only when the list reorders.
                        row.y.snap((float) screenHeight);
                    } else if (row.y.target() != (float) screenHeight) {
                        row.y.target((float) screenHeight);
                    }
                    row.placed = true;
                    int rowY = Math.round(row.y.get());

                    String moduleName = lineOf(module);
                    int lineWidth = this.font.getWidth(moduleName);
                    // Slides in from the right edge: a hidden row sits one line width plus the margin to the right.
                    float slide = (1.0F - transparency) * (float) (lineWidth + margin);
                    GL11.glAlphaFunc(519, 0.0F);
                    float pulse = animated ? pulseOf(row, now) : 0.0F;
                    if (pulse > 0.0F) {
                        // Soft accent pill on the row's slot (it does not slide), feathered by three nested layers,
                        // fading out over PULSE_MS.
                        float left = (float) (screenWidth - margin - lineWidth);
                        float right = (float) (screenWidth - margin);
                        for (int layer = 0; layer < 3; layer++) {
                            float grow = 6.0F - 2.5F * layer;
                            RenderUtil.drawRoundedRect(left - grow, (float) rowY - grow / 2.0F, right - left + grow * 2.0F,
                                    (float) this.font.getHeight() + grow, Math.min(6.0F, grow + 2.0F),
                                    RenderUtil2.applyAlpha(UxRender.ACCENT, 0.16F * pulse));
                        }
                    }
                    GL11.glPushMatrix();
                    GL11.glTranslatef(slide, 0.0F, 0.0F);

                    float scaleFactor = (float) Math.sqrt(Math.min(1.2F, (float) lineWidth / 63.0F));
                    float shadowX = (float) screenWidth - (float) lineWidth * 1.5F - (float) margin - 20.0F;
                    RenderUtil.drawImage(
                            shadowX,
                            (float) (rowY - 20),
                            (float) lineWidth * 3.0F,
                            this.font.getHeight() + scale + 40,
                            Resources.shadowPNG,
                            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.36F * transparency * scaleFactor)
                    );
                    String suffix = module.getSuffix();
                    boolean hasSuffix = suffix != null && !suffix.isEmpty();
                    RenderUtil.drawString(
                            this.font, (float) (screenWidth - margin - lineWidth), (float) rowY,
                            hasSuffix ? module.getFormattedName() : moduleName, transparency != 1.0F ? RenderUtil2.applyAlpha(-1, transparency * 0.95F) : color
                    );
                    if (hasSuffix) {
                        // CR-A-1: the module's suffix, right-aligned after the name, dimmer.
                        RenderUtil.drawString(
                                this.font, (float) (screenWidth - margin - this.font.getWidth(suffix)), (float) rowY, suffix, RenderUtil2.applyAlpha(-1, transparency * 0.5F)
                        );
                    }
                    if (pulse > 0.0F) {
                        // The text takes the accent tint too, fading back to white.
                        RenderUtil.drawString(this.font, (float) (screenWidth - margin - lineWidth), (float) rowY, moduleName,
                                RenderUtil2.applyAlpha(UxRender.ACCENT, 0.7F * pulse * transparency));
                    }
                    GL11.glPopMatrix();
                    screenHeight = (int) ((float) screenHeight + (this.font.getHeight() + scale) * room(transparency));
                }

                this.hudElement.popPlacement();
            }
        }
    }

    private Row row(Module module) {
        return this.rows.computeIfAbsent(module, m -> new Row(m.isEnabled()));
    }

    /** How far the row is shown, 0..1 (the spring never overshoots, but clamp anyway). */
    private static float shownOf(Row row) {
        float shown = row.shown.get();
        return shown < 0.002F ? 0.0F : Math.min(1.0F, shown);
    }

    /** The share of a line's height a row takes while shown {@code shown}: room opens ahead of the slide. */
    private static float room(float shown) {
        float hidden = 1.0F - shown;
        return 1.0F - hidden * hidden * hidden;
    }

    /** The switch-on glow, 1 at the switch-on falling to 0 after {@link #PULSE_MS} (ease-out). */
    private static float pulseOf(Row row, long now) {
        long age = now - row.pulseStart;
        if (row.pulseStart == Long.MIN_VALUE || age < 0L || age >= PULSE_MS) {
            return 0.0F;
        }
        float left = 1.0F - (float) age / (float) PULSE_MS;
        return left * left;
    }

    /** The name, then the module's suffix (CR-A-1) after a space. */
    private static String lineOf(Module module) {
        String suffix = module.getSuffix();
        return suffix == null || suffix.isEmpty() ? module.getFormattedName() : module.getFormattedName() + " " + suffix;
    }

    /**
     * Widest line first (1.16's {@code ModuleNameLengthComparator} compared the names' JelloLightFont20 widths; the
     * line now includes the suffix). Stable, so equal widths keep their order.
     */
    private static final Comparator<Module> LINE_WIDTH = (module1, module2) -> Integer.compare(
            ResourceRegistry.JelloLightFont20.getWidth(lineOf(module2)), ResourceRegistry.JelloLightFont20.getWidth(lineOf(module1)));
}

package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderGUI;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.DebugOverlayLines;
import com.mentalfrostbyte.jello.hud.dev.UiPerf;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.hud.ui6.ActiveModsView;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.NotNull;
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
 *   <li>Drawn on UI 6 ({@link ActiveModsView}), following the style switch; this class keeps the list's state.</li>
 * </ul>
 */
public class ActiveMods extends Module {
    /** Length of the glow a row gives when its module is switched on. */
    private static final long PULSE_MS = 300L;
    private int totalHeight;
    /** The "Size" setting as a font size: 20, 18 or 14. */
    private int fontSize = 20;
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

    /** Where the list ended on screen last frame (window pixels). */
    private int listBottom;

    /** The bottom of the list when it is showing in its own place, else 0: what sits under it moves down with it. */
    public int listBottom() {
        return this.isEnabled() && this.hudElement.isShown() && !this.hudElement.isMoved() ? this.listBottom : 0;
    }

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
        this.fontSize = switch (getStringSettingValueByName("Size")) {
            case "Normal" -> 20;
            case "Small" -> 18;
            default -> 14;
        };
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
        // A style switch changes the font, so the widest-first order is worked out again.
        int state = JelloUi.style().ordinal();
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

                int y = Math.round(23 + offset * (ActiveModsView.rowHeight(this.fontSize) + 1));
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
        UiPerf.begin(UiPerf.HUD_ACTIVEMODS); // TODO(release-remove)
        this.render();
        UiPerf.end(UiPerf.HUD_ACTIVEMODS); // TODO(release-remove)
    }

    private void render() {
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
                int size = this.fontSize;
                float margin = size == 14 ? 7.0F : 10.0F;
                float pitch = ActiveModsView.rowHeight(size) + 1.0F;
                int screenWidth = HudState.width();
                int screenHeight = 6;

                if (HudState.isDebugOpen()) {
                    screenHeight = (int) ((double) (DebugOverlayLines.rightLineCount() * 9) * HudState.guiScale() + 7.0);
                }

                int startY = screenHeight;
                float maxWidth = 0.0F;
                float listHeight = 0.0F;
                for (Module module : this.activeModules) {
                    float shown = shownOf(this.row(module));
                    if (shown > 0.0F) {
                        maxWidth = Math.max(maxWidth, ActiveModsView.width(lineOf(module), size));
                        listHeight += pitch * room(shown);
                    }
                }
                this.hudElement.track(screenWidth - Math.round(margin + maxWidth), startY, Math.round(maxWidth),
                        Math.max(1, Math.round(listHeight)));
                this.listBottom = startY + Math.round(listHeight);

                List<ActiveModsView.Row> drawn = new ArrayList<>();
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

                    String suffix = module.getSuffix();
                    drawn.add(new ActiveModsView.Row(Math.round(row.y.get()), module.getFormattedName(),
                            suffix == null ? "" : suffix, lineOf(module), transparency,
                            animated ? pulseOf(row, now) : 0.0F));
                    screenHeight = (int) ((float) screenHeight + pitch * room(transparency));
                }

                float right = screenWidth - margin;
                this.hudElement.pushPlacement();
                HudCanvas.draw(c -> drawn.forEach(row -> ActiveModsView.row(c, row, right, margin, size)));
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
     * Widest line first (1.16's {@code ModuleNameLengthComparator} compared the names' widths; the line now includes the
     * suffix). Stable, so equal widths keep their order.
     */
    private static final Comparator<Module> LINE_WIDTH = (module1, module2) -> Float.compare(
            ActiveModsView.width(lineOf(module2), 20), ActiveModsView.width(lineOf(module1), 20));
}

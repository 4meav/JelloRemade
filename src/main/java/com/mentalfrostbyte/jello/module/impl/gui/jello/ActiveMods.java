package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderGUI;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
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
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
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
 *       holds. It is re-sorted when the enabled set or a suffix's text changes, and a row that changes place glides
 *       there on a {@link Spring} (SNAPPY) instead of jumping. Without a re-sort the rows move exactly as in 1.16.</li>
 * </ul>
 */
public class ActiveMods extends Module {
    private int totalHeight;
    public HashMap<Module, Animation> animations = new HashMap<>();
    public TrueTypeFont font = ResourceRegistry.JelloLightFont20;
    private final List<Module> activeModules = new ArrayList<>();
    /** Enabled modules and their suffixes at the last sort; a change re-sorts. */
    private int sortedState;
    /** Each row's drawn top last frame, and its glide offset from its slot after a re-sort. */
    private final Map<Module, Integer> lastRowY = new HashMap<>();
    private final Map<Module, Spring> rowOffsets = new HashMap<>();
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.activemods");

    public ActiveMods() {
        super(ModuleCategory.GUI, "ActiveMods", "Renders active mods");
        this.registerSetting(new ModeSetting("Size", "The font size", 0, "Normal", "Small", "Tiny"));
        this.registerSetting(new BooleanSetting("Animations", "Scale in animation", true));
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

        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getCategory() != ModuleCategory.GUI) {
                this.activeModules.add(module);
                this.animations.put(module, new Animation(150, 150, Animation.Direction.BACKWARDS));

                if (!this.getBooleanValueFromSettingName("Animations")) {
                    continue;
                }
                this.animations.get(module).changeDirection(!module.isEnabled() ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);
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

                int y = 23 + offset * (this.font.getHeight() + 1);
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
            for (Module module : this.animations.keySet()) {
                if (this.getBooleanValueFromSettingName("Animations")) {
                    this.animations.get(module).changeDirection(!module.isEnabled() ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);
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

                int startY = screenHeight;
                int maxWidth = 0;
                float listHeight = 0.0F;
                for (Module module : this.activeModules) {
                    Animation animation = this.animations.get(module);
                    float shown = !this.getBooleanValueFromSettingName("Animations")
                            ? (module.isEnabled() ? 1.0F : 0.0F) : animation.calcPercent();
                    if (shown > 0.0F) {
                        maxWidth = Math.max(maxWidth, this.font.getWidth(lineOf(module)));
                        listHeight += (this.font.getHeight() + scale) * QuadraticEasing.easeInOutQuad(shown, 0.0F, 1.0F, 1.0F);
                    }
                }
                this.hudElement.track(screenWidth - margin - maxWidth, startY, maxWidth, Math.max(1, Math.round(listHeight)));
                this.hudElement.pushPlacement();

                int color = RenderUtil2.applyAlpha(-1, 0.95F);
                Map<Module, Integer> drawnRowY = new HashMap<>();

                for (Module module : this.activeModules) {
                    float animationScale = 1.0F;
                    float transparency = 1.0F;

                    if (!this.getBooleanValueFromSettingName("Animations")) {
                        if (!module.isEnabled()) {
                            continue;
                        }
                    } else {
                        Animation animation = this.animations.get(module);
                        if (animation.calcPercent() == 0.0F) {
                            continue;
                        }

                        transparency = animation.calcPercent();
                        animationScale = 0.86F + 0.14F * transparency;
                    }

                    String moduleName = lineOf(module);
                    // The row's slot is screenHeight; after a re-sort it glides there from where it was drawn.
                    Spring offset = this.rowOffsets.computeIfAbsent(module, m -> new Spring(Spring.SNAPPY).precision(0.25F));
                    Integer previousY = this.lastRowY.get(module);
                    if (resorted && previousY != null) {
                        offset.snapTo((float) (previousY - screenHeight));
                        offset.setTarget(0.0F);
                    }
                    int rowY = screenHeight + Math.round(offset.get());
                    drawnRowY.put(module, rowY);
                    GL11.glAlphaFunc(519, 0.0F);
                    GL11.glPushMatrix();

                    int xPos = screenWidth - margin - this.font.getWidth(moduleName) / 2;
                    int yPos = rowY + 12;

                    GL11.glTranslatef((float) xPos, (float) yPos, 0.0F);
                    GL11.glScalef(animationScale, animationScale, 1.0F);
                    GL11.glTranslatef((float) (-xPos), (float) (-yPos), 0.0F);

                    float scaleFactor = (float) Math.sqrt(Math.min(1.2F, (float) this.font.getWidth(moduleName) / 63.0F));
                    RenderUtil.drawImage(
                            (float) screenWidth - (float) this.font.getWidth(moduleName) * 1.5F - (float) margin - 20.0F,
                            (float) (rowY - 20),
                            (float) this.font.getWidth(moduleName) * 3.0F,
                            this.font.getHeight() + scale + 40,
                            Resources.shadowPNG,
                            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.36F * transparency * scaleFactor)
                    );
                    String suffix = module.getSuffix();
                    boolean hasSuffix = suffix != null && !suffix.isEmpty();
                    RenderUtil.drawString(
                            this.font, (float) (screenWidth - margin - this.font.getWidth(moduleName)), (float) rowY,
                            hasSuffix ? module.getFormattedName() : moduleName, transparency != 1.0F ? RenderUtil2.applyAlpha(-1, transparency * 0.95F) : color
                    );
                    if (hasSuffix) {
                        // CR-A-1: the module's suffix, right-aligned after the name, dimmer.
                        RenderUtil.drawString(
                                this.font, (float) (screenWidth - margin - this.font.getWidth(suffix)), (float) rowY, suffix, RenderUtil2.applyAlpha(-1, transparency * 0.5F)
                        );
                    }
                    GL11.glPopMatrix();
                    screenHeight = (int) ((float) screenHeight + (this.font.getHeight() + scale) * QuadraticEasing.easeInOutQuad(transparency, 0.0F, 1.0F, 1.0F));
                }

                // Only rows drawn this frame keep a place to glide from.
                this.lastRowY.clear();
                this.lastRowY.putAll(drawnRowY);
                this.hudElement.popPlacement();
            }
        }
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

package com.mentalfrostbyte.jello.module.impl.gui.classic;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.compat.gl.GL11;
import org.newdawn.slick.Color;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.hud.dev.UiPerf;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Classic array list. Port of upstream {@code module/impl/gui/classic/ActiveMods} (f07acc6b), verbatim except: GL and
 * RenderSystem calls go to {@code compat.gl} ({@code RenderSystem116}), the window width is in Sigma units, and the
 * list is a HUD-editor element. Category stays RENDER, as upstream.
 */
public class ActiveMods extends Module {
	private TreeMap<Module, Animation> animations = new TreeMap<>();
	/** Height drawn last frame, for the HUD editor's frame. */
	private int lastHeight;
	private TrueTypeFont bold18;
	private TrueTypeFont bold16;
	private Animation field23965;
	private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.classic.activemods");
	/** java.awt.Color(0, 192, 255, 255) and (0, 0, 0, 150), as ARGB. */
	private static final int OUTLINE_START = 0xFF00C0FF;
	private static final int ROW_BACKGROUND = 0x96000000;
	/** Each module's suffix line and width, made again only when what they are made from changes. */
	private final Map<Module, Suffix> suffixes = new IdentityHashMap<>();

	/** {@link #getModSuffix} and {@link #getModAndSuffixWidth} for one module, with what they were made from. */
	private static final class Suffix {
		String type;
		String mode;
		String moduleSuffix;
		String line = "";
		boolean built;
		int suffixWidth;
		String name;
		TrueTypeFont font18;
		TrueTypeFont font16;
		int width = -1;
	}

	public ActiveMods() {
		super(ModuleCategory.RENDER, "ActiveMods", "Shows active mods");
		this.registerSetting(new ModeSetting("Outline", "Outline", 0, "All", "Left", "Right", "None"));
		this.registerSetting(new ModeSetting("Animation", "Animation", 0, "Smooth", "Slide", "Both", "None"));
		this.registerSetting(new BooleanSetting("Sound", "Toggle sound", true));
		HudRegistry.register(this.hudElement);
	}

	public static int method16860(ActiveMods activeMods, Module module) {
		return activeMods.getModAndSuffixWidth(module);
	}

	@Override
	public void initialize() {
		this.method16853();
		this.method16852();
	}

	private void method16852() {
		this.field23965 = new Animation(2000, 2000, Animation.Direction.FORWARDS);
	}

	private void method16853() {
		this.animations.clear();
		this.bold18 = Resources.bold18;
		this.bold16 = Resources.bold16;
		this.animations = new TreeMap<>(new SortBySuffix(this));
	}

	@EventTarget
	public void onRender(EventRender2DOffset event) {
		UiPerf.begin(UiPerf.HUD_ACTIVEMODS); // TODO(release-remove)
		this.render();
		UiPerf.end(UiPerf.HUD_ACTIVEMODS); // TODO(release-remove)
	}

	private void render() {
		if (Client.getInstance().clientMode == ClientMode.JELLO) return;
		if (this.isEnabled() && mc.player != null && this.hudElement.isShown()) {
			String var4 = this.getStringSettingValueByName("Animation");
			String var5 = this.getStringSettingValueByName("Outline");
			this.method16855();
			if (this.field23965.calcPercent() == 1.0F) {
				this.field23965.updateStartTime(0.0F);
			}

			int var6 = -2;
			int var7 = HudState.width() - 2;
			int var8 = -2;
			int color;
			int color1 = OUTLINE_START;
			int var11 = -7;
			float var12 = this.field23965.calcPercent();
			int listWidth = 0;
			for (Module listed : this.animations.keySet()) {
				if (listed.isEnabled()) {
					listWidth = Math.max(listWidth, this.getModAndSuffixWidth(listed));
				}
			}
			this.hudElement.track(var7 - listWidth - 6, 0, listWidth + 8, Math.max(1, this.lastHeight));
			this.hudElement.pushPlacement();

			for (Entry<Module, Animation> animationEntry : this.animations.entrySet()) {
				Animation anim = (Animation) animationEntry.getValue();
				Module mod = (Module) animationEntry.getKey();
				if (mod.isEnabled() || anim.calcPercent() != 1.0F && !var4.equalsIgnoreCase("None")) {
					color = java.awt.Color.HSBtoRGB(var12, 1.0F, 1.0F);
					color1 = java.awt.Color.HSBtoRGB(var12, 1.0F, 1.0F);
					int var19 = this.getModAndSuffixWidth(mod);
					int textHeight = this.bold18.getHeight(mod.getName()) + var8;
					float var21 = 1.0F - QuadraticEasing.easeOutQuad(anim.calcPercent(), 0.0F, 1.0F, 1.0F);
					if (var4.equalsIgnoreCase("Smooth") || var4.equalsIgnoreCase("Both")) {
						textHeight = (int) ((float) textHeight * var21);
					}

					RenderSystem116.pushMatrix();
					if (var5.equalsIgnoreCase("Right")) {
						GL11.glTranslated(-3.0, 0.0, 0.0);
					}

					RenderUtil.drawRect(
							(float) (var7 - var19 - 3), (float) (var6 + 1), (float) (var7 + 2), (float) (var6 + textHeight + 1), ROW_BACKGROUND
					);
					if (!var5.equalsIgnoreCase("None")) {
						if (!var5.equalsIgnoreCase("All")) {
							if (!var5.equalsIgnoreCase("Left")) {
								if (var5.equalsIgnoreCase("Right")) {
									RenderUtil.drawRect((float) (var7 + 2), (float) (var6 + 1), (float) (var7 + 7), (float) (var6 + 1 + textHeight), color1);
								}
							} else {
								RenderUtil.drawRect((float) (var7 - var19 - 6), (float) (var6 + 1), (float) (var7 - var19 - 3), (float) (var6 + 1 + textHeight), color1);
							}
						} else {
							RenderUtil.drawRect((float) (var7 - var19 - 5), (float) (var6 + 1), (float) (var7 - var19 - 3), (float) (var6 + 1 + textHeight), color1);
							RenderUtil.drawRect((float) (var7 - var19 - 3), (float) (var6 + 1), (float) (var7 - var11 - 5), (float) (var6 + 3), color1);
						}
					}

					RenderSystem116.clearCurrentColor();
					RenderSystem116.enableBlend();
					if (var4.equalsIgnoreCase("Slide") || var4.equalsIgnoreCase("Both")) {
						GL11.glTranslated((float) var19 * QuadraticEasing.easeOutQuad(anim.calcPercent(), 0.0F, 1.0F, 1.0F), 0.0, 0.0);
					}

					RenderUtil.drawBlurredBackground(
							(float) (var7 - var19 - 3),
							(float) (var6 + 1),
							(float) var7,
							(float) (var6 + textHeight) - QuadraticEasing.easeOutQuad(anim.calcPercent(), 0.0F, 1.0F, 1.0F)
					);
					this.bold18.drawString((float) (var7 - var19), (float) var6, mod.getName(), new Color(color));
					this.bold16
							.drawString(
									(float) (var7 - this.suffixWidth(mod)),
									(float) var6 + 1.6F,
									this.suffixOf(mod).line,
									new Color(160, 160, 160)
							);
					RenderUtil.restoreScissor();
					RenderSystem116.disableBlend();
					var6 += textHeight;
					RenderSystem116.popMatrix();
					var11 = var19;
					var12 = (float) ((double) var12 + 0.0196078431372549);
					if (var12 > 1.0F) {
						var12 = 0.0F;
					}
				}
			}

			if (var5.equalsIgnoreCase("All") && var11 > 0) {
				RenderUtil.drawRect((float) (var7 - var11 - 5), (float) (var6 + 1), (float) (var7 + 2), (float) (var6 + 3), color1);
			}
			this.hudElement.popPlacement();
			this.lastHeight = var6 + 3;
		}
	}

	private void method16855() {
		if (this.animations.isEmpty()) {
			this.animations.clear();

			for (Module var4 : Client.getInstance().moduleManager.getModuleMap().values()) {
				if (var4 != this && var4.getCategory() != ModuleCategory.GUI) {
					Animation var5 = new Animation(200, 200, !var4.isEnabled() ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
					var5.updateStartTime(!var4.isEnabled() ? 1.0F : 0.0F);
					this.animations.put(var4, var5);
					Setting var6 = var4.getSettingMap().get("Type");
					if (var6 == null) {
						var6 = var4.getSettingMap().get("Mode");
						if (var6 != null) {
							var6.addObserver(var1 -> this.method16853());
						}
					} else {
						var6.addObserver(var1 -> this.method16853());
					}
				}
			}
		}

		for (Entry<Module, Animation> var8 : this.animations.entrySet()) {
			Module var9 = (Module) var8.getKey();
			Animation var11 = (Animation) var8.getValue();
			var11.changeDirection(!var9.isEnabled() ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
		}
	}

	private String getModSuffix(Module mod) {
		return this.suffixOf(mod).line;
	}

	/** The module's {@link Suffix}, its line made again when the Type or Mode setting or the module's suffix changes. */
	private Suffix suffixOf(Module mod) {
		Suffix cached = this.suffixes.computeIfAbsent(mod, m -> new Suffix());
		String type = stringSetting(mod, "Type");
		String mode = type == null ? stringSetting(mod, "Mode") : null;
		String moduleSuffix = mod.getSuffix();
		if (!cached.built || !Objects.equals(type, cached.type) || !Objects.equals(mode, cached.mode)
				|| !Objects.equals(moduleSuffix, cached.moduleSuffix)) {
			cached.type = type;
			cached.mode = mode;
			cached.moduleSuffix = moduleSuffix;
			cached.line = makeModSuffix(mod);
			cached.built = true;
			cached.width = -1;
		}
		return cached;
	}

	/**
	 * {@link Module#getStringSettingValueByName}, read straight from the setting map: most modules have no Type or Mode
	 * setting, and asking for a missing one by name makes a string every call.
	 */
	private static String stringSetting(Module mod, String name) {
		Setting setting = mod.getSettingMap().get(name);
		return setting != null && setting.getCurrentValue() instanceof String value ? value : null;
	}

	private static String makeModSuffix(Module mod) {
		String suffix = "";
		if (stringSetting(mod, "Type") == null) {
			if (stringSetting(mod, "Mode") != null) {
				suffix = suffix + " " + stringSetting(mod, "Mode");
			}
		} else {
			suffix = suffix + " " + stringSetting(mod, "Type");
		}

		String moduleSuffix = mod.getSuffix();
		if (moduleSuffix != null && !moduleSuffix.isEmpty()) {
			suffix = suffix + " " + moduleSuffix;
		}
		return suffix;
	}

	/** The width of the module's suffix line in bold16. */
	private int suffixWidth(Module mod) {
		this.getModAndSuffixWidth(mod);
		return this.suffixOf(mod).suffixWidth;
	}

	private int getModAndSuffixWidth(Module mod) {
		Suffix cached = this.suffixOf(mod);
		String name = mod.getName();
		if (cached.width < 0 || !name.equals(cached.name) || cached.font18 != this.bold18 || cached.font16 != this.bold16) {
			cached.name = name;
			cached.font18 = this.bold18;
			cached.font16 = this.bold16;
			cached.suffixWidth = this.bold16.getWidth(cached.line);
			cached.width = this.bold18.getWidth(name) + cached.suffixWidth;
		}
		return cached.width;
	}
}
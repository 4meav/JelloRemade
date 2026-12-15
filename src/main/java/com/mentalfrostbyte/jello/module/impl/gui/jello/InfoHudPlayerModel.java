package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Info HUD's player model, redesign 4 (approved by the user; no heading ring or heading text). New in the port: 1.16
 * drew a small model at the bottom left with an armour item column beside it.
 * <ul>
 *   <li><b>Model:</b> the real 3D player with a soft floor shadow, no box. Seen from the front: the body turns with the
 *       player while they turn and settles back (a reference yaw follows the body over about a third of a second), and
 *       the head keeps its yaw relative to the body and its pitch, so it shows where the player looks. Poses are the
 *       player's own (crouch, swim, glide, sleep); horizontal ones are turned side-on and centred on the element.
 *       A glass "Sneaking" chip sits under the feet while crouching.</li>
 *   <li><b>Armour:</b> a short bar per worn piece beside the body part it covers (helmet by the head ... boots by the
 *       feet), filled to its durability, with the percentage: white, orange under 30%, red under 15%. Empty slots and
 *       pieces without durability show nothing. The bars sit on the outer side: they flip when the element is in the
 *       right half of the screen.</li>
 *   <li><b>Effects:</b> slow, soft particles (3-6 unit diamonds at 35-90% opacity) swirl around the body in each
 *       effect's colour (HUD particles, not world ones), and a compact list of icons with name and time left sits on the
 *       inner side, white with a soft shadow. Nothing shows without effects.</li>
 *   <li><b>Placement:</b> {@value #WIDTH} x {@value #HEIGHT} Sigma units (1080p window pixels at 100% Jello UI scale),
 *       bottom left by default, above the music player while a song plays. Draggable in the HUD editor; fades to
 *       {@value #FADED} while a screen other than the HUD editor is open (the model through {@code GuiEntityAlphaPip}).
 *       Effect names longer than the inner side overflow towards the screen centre.</li>
 * </ul>
 * Information only (Legit-safe): nothing is sent or changed. Drawn on UI 6 in logical units (the model itself goes
 * through the vanilla entity renderer, between the two UI 6 layers), following the style switch.
 */
public final class InfoHudPlayerModel implements SigmaHudElement {
    public static final String ID = "sigma.infohud.player";
    public static final int WIDTH = 384;
    public static final int HEIGHT = 440;
    private static final int DEFAULT_INSET = 10;
    private static final int MUSIC_LIFT = 105;
    private static final float FADED = 0.25F;

    /** Units per block: the model is about 300 units tall. */
    private static final float SCALE = 160.0F;
    private static final float FLOOR_Y = 380.0F;
    /** Model centre from the element's outer (bar) side: room for the bars and "100%" with an 8 unit margin. */
    private static final float MODEL_X = 166.0F;
    /** Bar inner edge from the model centre: clear of the armoured arm (about 85 units). */
    private static final float BAR_OFFSET = 98.0F;
    private static final float BAR_WIDTH = 4.0F;
    private static final float BAR_TEXT_GAP = 8.0F;
    /** Effect icon centre from the model centre, beside the head and clear of the shoulder. */
    private static final float LIST_OFFSET = 118.0F;
    private static final float LIST_TOP = 92.0F;
    private static final float ROW_HEIGHT = 44.0F;
    private static final int MAX_ROWS = 5;
    private static final float ICON_RADIUS = 13.0F;
    /** Vanilla's effect icons are 18 x 18. */
    private static final float ICON_SIZE = 18.0F;

    private static final int WHITE = 0xF2FFFFFF;
    private static final int ORANGE = 0xFFFFA43A;
    private static final int RED = 0xFFFF5454;

    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** Per armour slot: bar bottom and top in blocks above the feet while standing, and how far a crouch lowers it. */
    private static final float[][] BAR_SPANS = {{1.46F, 1.80F, 0.37F}, {0.80F, 1.32F, 0.31F}, {0.40F, 0.70F, 0.14F}, {0.05F, 0.30F, 0.06F}};

    private static final int PARTICLES_PER_EFFECT = 10;
    private static final int MAX_PARTICLE_EFFECTS = 4;

    private final InfoHUD module;
    private final Map<Identifier, Ui6Texture> icons = new HashMap<>();
    private final Set<Identifier> missingIcons = new HashSet<>();
    private float referenceYaw = Float.NaN;
    private float opacity = 1.0F;
    private long lastFrameNanos;

    public InfoHudPlayerModel(InfoHUD module) {
        this.module = module;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Player Model";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_LEFT;
    }

    @Override
    public int defaultOffsetX() {
        return DEFAULT_INSET;
    }

    @Override
    public int defaultOffsetY() {
        return DEFAULT_INSET + (musicPlaying() ? MUSIC_LIFT : 0);
    }

    @Override
    public Size size() {
        return new Size(HudCanvas.sigma(WIDTH), HudCanvas.sigma(HEIGHT));
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled() && this.module.getBooleanValueFromSettingName("Show Player");
    }

    /** True while the element is shown at its default place (Info HUD then puts the coordinates beside it). */
    boolean isAtDefaultPlace() {
        return this.isVisible() && HudLayoutStore.getOverride(ID) == null;
    }

    static boolean musicPlaying() {
        return Client.getInstance().musicManager != null && Client.getInstance().musicManager.isPlayingSong();
    }

    @Override
    public void render(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        long now = System.nanoTime();
        float dt = this.lastFrameNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrameNanos) / 1.0E9F);
        this.lastFrameNanos = now;
        this.updateOpacity(mc.gui.screen(), dt);

        float k = HudCanvas.k();
        int width = HudCanvas.sigma(WIDTH);
        int screenX = HudLayoutStore.get(this).resolveX(HudState.width(), width);
        boolean flipped = screenX + width / 2 > HudState.width() / 2;
        float centerX = flipped ? WIDTH - MODEL_X : MODEL_X;

        EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, partialTicks);
        Placement placement = this.pose(state, centerX, dt);
        List<MobEffectInstance> effects = shownEffects(player);
        // Seconds, wrapped every ~2.8 hours: the raw epoch millis would leave a float no fractional part.
        double time = SigmaClock.millis() % 10_000_000L / 1000.0;

        HudCanvas.draw(c -> {
            c.opacity(this.opacity);
            this.drawShadow(c, centerX, placement.horizontal());
            this.drawParticles(c, effects, placement, time, false);
        });
        GuiBridge.drawEntityState(placement.originX() * k, placement.originY() * k, SCALE * k, state, 2.2F, new Quaternionf(),
                this.opacity);
        HudCanvas.draw(c -> {
            c.opacity(this.opacity);
            this.drawParticles(c, effects, placement, time, true);
            if (this.module.getBooleanValueFromSettingName("Show Armor")) {
                this.drawArmorBars(c, player, centerX, flipped, placement.crouching());
            }
            this.drawEffectList(c, effects, centerX, flipped);
            if (placement.crouching()) {
                this.drawSneakingChip(c, centerX);
            }
        });
    }

    // -------------------------------------------------------------------------------------------------------------
    // Model

    /** Where the model's feet go and how it is turned. */
    private record Placement(float originX, float originY, float midX, float midY, float horizontal, boolean crouching) {
    }

    /**
     * Turns the render state for the HUD view and places it. The renderer rotates every pose about the feet, so a
     * horizontal pose is shifted until its middle sits over the shadow: {@code d} is the feet-to-head direction on
     * screen and {@code t} the extra shift vanilla adds while swimming ({@code AvatarRenderer.setupRotations}).
     */
    private Placement pose(EntityRenderState state, float centerX, float dt) {
        if (!(state instanceof LivingEntityRenderState living)) {
            return new Placement(centerX, FLOOR_Y, centerX, FLOOR_Y - 0.9F * SCALE, 0.0F, false);
        }

        // The reference follows the body: a turn shows on the body, then the body settles back to face the viewer.
        float worldBody = living.bodyRot;
        if (Float.isNaN(this.referenceYaw)) {
            this.referenceYaw = worldBody;
        }
        this.referenceYaw += Mth.wrapDegrees(worldBody - this.referenceYaw) * (1.0F - (float) Math.exp(-dt / 0.35F));
        float bodyOffset = Mth.wrapDegrees(worldBody - this.referenceYaw);
        if (Math.abs(bodyOffset) > 60.0F) {
            bodyOffset = Math.signum(bodyOffset) * 60.0F;
            this.referenceYaw = worldBody - bodyOffset;
        }

        boolean crouching = living instanceof HumanoidRenderState humanoid && humanoid.isCrouching;
        float side = 0.0F;
        double angle = 0.0;
        float dx;
        float dy;
        float tx = 0.0F;
        float ty = 0.0F;
        if (living.hasPose(Pose.SLEEPING)) {
            // Bed east: lying head to the left, seen from the side (north or south would point the head at the viewer).
            living.bedOrientation = Direction.EAST;
            dx = -1.0F;
            dy = 0.0F;
        } else {
            if (living instanceof AvatarRenderState avatar && avatar.isFallFlying) {
                side = avatar.fallFlyingScale();
                angle = Math.toRadians(side * (-90.0F - avatar.xRot));
            } else if (living instanceof HumanoidRenderState humanoid && humanoid.swimAmount > 0.0F) {
                side = humanoid.swimAmount;
                angle = Math.toRadians(Mth.lerp(humanoid.swimAmount, 0.0F, humanoid.isInWater ? -90.0F - humanoid.xRot : -90.0F));
                if (humanoid.isVisuallySwimming) {
                    tx = (float) (-Math.sin(angle) + 0.3 * Math.cos(angle));
                    ty = (float) (Math.cos(angle) + 0.3 * Math.sin(angle));
                }
            }
            // Facing the viewer is a body yaw of 180; a quarter turn more faces left, so a horizontal body lies sideways.
            living.bodyRot = 180.0F + bodyOffset * (1.0F - side) + 90.0F * side;
            float sideways = (float) Math.sin(side * Math.PI / 2.0);
            dx = (float) Math.sin(angle) * sideways;
            dy = (float) -Math.cos(angle);
            tx *= sideways;
        }

        float horizontal = Math.abs(dx);
        float midX = centerX;
        float midY = FLOOR_Y - (0.9F - 0.45F * horizontal) * SCALE;
        float originX = midX - (tx + dx * 0.9F) * SCALE;
        float originY = midY - (ty + dy * 0.9F) * SCALE;
        return new Placement(originX, originY, midX, midY, horizontal, crouching);
    }

    private void updateOpacity(Screen screen, float dt) {
        boolean editor = screen instanceof SigmaScreenHost host && host.getRoot() instanceof HudEditorScreen;
        float target = screen != null && !editor ? FADED : 1.0F;
        this.opacity += (target - this.opacity) * (1.0F - (float) Math.exp(-dt / 0.12F));
        if (Math.abs(target - this.opacity) < 0.005F) {
            this.opacity = target;
        }
    }

    private void drawShadow(Ui6Canvas c, float centerX, float horizontal) {
        // Wider than the feet, so it shows around them: about 15% darker beside the boots, fading out by 80 units.
        float y = FLOOR_Y + 4.0F;
        float wide = 80.0F + 48.0F * horizontal;
        float narrow = 50.0F + 32.0F * horizontal;
        c.glow(centerX - wide * 0.8F, y - 8.0F, wide * 1.6F, 16.0F, 8.0F, 16.0F, 0x60000000);
        c.glow(centerX - narrow * 0.85F, y - 6.0F, narrow * 1.7F, 12.0F, 6.0F, 8.0F, 0x40000000);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Armour

    private void drawArmorBars(Ui6Canvas c, LocalPlayer player, float centerX, boolean flipped, boolean crouching) {
        Ui6Font font = HudLook.text();
        float barX = flipped ? centerX + BAR_OFFSET : centerX - BAR_OFFSET - BAR_WIDTH;
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
                continue;
            }

            float fraction = Mth.clamp(1.0F - (float) stack.getDamageValue() / stack.getMaxDamage(), 0.0F, 1.0F);
            int color = fraction < 0.15F ? RED : fraction < 0.30F ? ORANGE : WHITE;
            float lower = crouching ? BAR_SPANS[i][2] : 0.0F;
            float bottom = FLOOR_Y - (BAR_SPANS[i][0] - lower) * SCALE;
            float top = FLOOR_Y - (BAR_SPANS[i][1] - lower) * SCALE;
            float fillTop = bottom - (bottom - top) * fraction;

            // A faint dark edge keeps the white bar readable on snow, sand or sky.
            c.rect(barX - 1.0F, top - 1.0F, BAR_WIDTH + 2.0F, bottom - top + 2.0F, 0x24000000);
            c.rect(barX, top, BAR_WIDTH, bottom - top, 0x40FFFFFF);
            if (fraction > 0.0F) {
                // At least a dot, so a nearly broken piece still shows its colour.
                float fill = Math.min(fillTop, bottom - 2.0F);
                c.rect(barX, fill, BAR_WIDTH, bottom - fill, color);
            }

            String percent = Math.round(fraction * 100.0F) + "%";
            float textY = (top + bottom) / 2.0F - font.lineHeight(18) / 2.0F;
            float textX = flipped ? barX + BAR_WIDTH + BAR_TEXT_GAP : barX - BAR_TEXT_GAP - font.width(percent, 18);
            this.shadowedString(c, font, 18, textX, textY, percent, color);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Effects

    private static List<MobEffectInstance> shownEffects(LocalPlayer player) {
        List<MobEffectInstance> effects = new ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.showIcon()) {
                effects.add(effect);
            }
        }
        effects.sort(Comparator.comparing(InfoHudPlayerModel::effectName));
        return effects;
    }

    /**
     * Each effect sends a few particles up a slow spiral around the body: 4.5-6 unit diamonds in a soft halo of a darker
     * shade (so they read on sky and sand too), at 35% opacity when they appear at the feet, up to 70-90% midway, back to
     * 35% as they vanish at the shoulders. Those on the far side of the spiral are drawn behind the model. Deterministic in time, so the motion does not depend on the
     * frame rate.
     */
    private void drawParticles(Ui6Canvas c, List<MobEffectInstance> effects, Placement placement, double time, boolean front) {
        if (effects.isEmpty()) {
            return;
        }

        float column = (1.6F - 0.9F * placement.horizontal()) * SCALE;
        float bottom = FLOOR_Y - 6.0F;
        int count = Math.min(effects.size(), MAX_PARTICLE_EFFECTS);
        for (int e = 0; e < count; e++) {
            int rgb = effects.get(e).getEffect().value().getColor() & 0xFFFFFF;
            int shade = (rgb >> 16 & 0xFF) * 3 / 5 << 16 | (rgb >> 8 & 0xFF) * 3 / 5 << 8 | (rgb & 0xFF) * 3 / 5;
            for (int i = 0; i < PARTICLES_PER_EFFECT; i++) {
                int seed = e * 31 + i * 7 + 3;
                float speed = (0.35F + 0.2F * hash(seed, 1)) * (i % 2 == 0 ? 1.0F : -1.0F);
                double theta = hash(seed, 2) * Math.PI * 2.0 + speed * time;
                if (Math.sin(theta) > 0.0 != front) {
                    continue;
                }

                float period = 3.6F + 2.2F * hash(seed, 3);
                float life = (float) frac(time / period + hash(seed, 4));
                float radius = 44.0F + 40.0F * hash(seed, 5) + 36.0F * placement.horizontal();
                float x = placement.midX() + radius * (float) Math.cos(theta);
                float y = bottom - life * column + radius * 0.2F * (float) Math.sin(theta);
                float envelope = (float) Math.sin(Math.PI * life);
                float peak = 0.7F + 0.2F * hash(seed, 7);
                float alpha = 0.35F + (peak - 0.35F) * envelope;
                float size = (2.25F + 0.75F * hash(seed, 6)) * (0.85F + 0.15F * envelope);
                diamond(c, x, y, size * 2.4F, Math.round(alpha * 0.3F * 255.0F) << 24 | shade);
                diamond(c, x, y, size, Math.round(alpha * 255.0F) << 24 | rgb);
            }
        }
    }

    private void drawEffectList(Ui6Canvas c, List<MobEffectInstance> effects, float centerX, boolean flipped) {
        if (effects.isEmpty()) {
            return;
        }

        Ui6Font font = HudLook.text();
        float iconX = flipped ? centerX - LIST_OFFSET : centerX + LIST_OFFSET;
        int rows = Math.min(effects.size(), MAX_ROWS);
        for (int row = 0; row < rows; row++) {
            MobEffectInstance effect = effects.get(row);
            float rowY = LIST_TOP + row * ROW_HEIGHT;
            float iconY = rowY + 19.0F;

            int rgb = effect.getEffect().value().getColor() & 0xFFFFFF;
            c.circle(iconX, iconY, ICON_RADIUS, 0x99000000 | rgb);
            Ui6Texture icon = this.icon(effect);
            if (icon != null) {
                c.image(icon, iconX - ICON_SIZE / 2.0F, iconY - ICON_SIZE / 2.0F, ICON_SIZE, ICON_SIZE, 0.0F,
                        Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
            }

            String name = effectName(effect);
            String time = effect.isInfiniteDuration() ? "" : formatTicks(effect.getDuration());
            float textX = flipped ? iconX - ICON_RADIUS - 8.0F : iconX + ICON_RADIUS + 8.0F;
            this.shadowedString(c, font, 20, flipped ? textX - font.width(name, 20) : textX, rowY, name, 0xFFFFFFFF);
            if (!time.isEmpty()) {
                this.shadowedString(c, font, 18, flipped ? textX - font.width(time, 18) : textX, rowY + 20.0F, time, 0xBFFFFFFF);
            }
        }

        if (effects.size() > MAX_ROWS) {
            String more = "+" + (effects.size() - MAX_ROWS);
            float y = LIST_TOP + MAX_ROWS * ROW_HEIGHT + 2.0F;
            this.shadowedString(c, font, 18, iconX - font.width(more, 18) / 2.0F, y, more, 0xBFFFFFFF);
        }
    }

    /** Text with a soft drop shadow (two faint offset copies), so light text reads on sand, snow or sky. */
    private void shadowedString(Ui6Canvas c, Ui6Font font, float size, float x, float y, String text, int argb) {
        int alpha = argb >>> 24;
        c.text(font, text, x + 1.5F, y + 2.0F, size, Math.round(alpha * 0.18F) << 24);
        c.text(font, text, x + 1.0F, y + 1.0F, size, Math.round(alpha * 0.42F) << 24);
        c.text(font, text, x, y, size, argb);
    }

    /** The effect's vanilla icon ({@code textures/mob_effect/...}) as a texture, or null if it has none. */
    private Ui6Texture icon(MobEffectInstance effect) {
        Identifier sprite = Hud.getMobEffectSprite(effect.getEffect());
        Ui6Texture texture = this.icons.get(sprite);
        if (texture != null || this.missingIcons.contains(sprite)) {
            return texture;
        }

        Identifier file = sprite.withPath(path -> "textures/" + path + ".png");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        try {
            if (resource.isPresent()) {
                try (InputStream in = resource.get().open()) {
                    BufferedImage image = ImageIO.read(in);
                    if (image != null) {
                        texture = Ui6Texture.of("effect_" + sprite.getPath(), image);
                    }
                }
            }
        } catch (Exception e) {
            Client.logger.warn("Info HUD: no icon for {}", sprite, e);
        }

        if (texture != null) {
            this.icons.put(sprite, texture);
        } else {
            this.missingIcons.add(sprite);
        }
        return texture;
    }

    private static String effectName(MobEffectInstance effect) {
        String name = effect.getEffect().value().getDisplayName().getString();
        int level = effect.getAmplifier() + 1;
        if (level <= 1) {
            return name;
        }
        return name + " " + Language.getInstance().getOrDefault("enchantment.level." + level, String.valueOf(level));
    }

    /** m:ss, or h:mm:ss from an hour. */
    private static String formatTicks(int ticks) {
        int seconds = Math.max(0, ticks / 20);
        int hours = seconds / 3600;
        int minutes = seconds / 60 % 60;
        int secs = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, secs) : String.format("%d:%02d", minutes, secs);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Sneaking chip

    private void drawSneakingChip(Ui6Canvas c, float centerX) {
        Ui6Font font = HudLook.text();
        String text = "Sneaking";
        float width = font.width(text, 18) + 26.0F;
        float height = 26.0F;
        float x = centerX - width / 2.0F;
        float y = FLOOR_Y + 24.0F;
        if (HudLook.six()) {
            HudLook.card(c, x, y, width, height);
        } else {
            c.roundRect(x, y, width, height, height / 2.0F, 0x8C0E1116, 1.0F, 0x40FFFFFF);
        }
        c.text(font, text, centerX - font.width(text, 18) / 2.0F, y + (height - font.lineHeight(18)) / 2.0F, 18, 0xF2FFFFFF);
    }

    /** A four-point particle. */
    private static void diamond(Ui6Canvas c, float x, float y, float r, int argb) {
        c.triangle(x, y - r, x - r, y, x + r, y, 0.0F, argb);
        c.triangle(x - r, y, x, y + r, x + r, y, 0.0F, argb);
    }

    /** A fixed pseudo-random value in [0, 1) per seed and channel. */
    private static float hash(int seed, int channel) {
        int h = seed * 0x9E3779B1 + channel * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h >>> 8) / (float) (1 << 24);
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }
}

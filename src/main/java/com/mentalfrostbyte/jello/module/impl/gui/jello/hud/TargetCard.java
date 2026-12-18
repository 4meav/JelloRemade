package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Target card (new, {@code docs/HUD_ELEMENTS.md}, mockup 3): a white card for the player or mob you look at, within
 * your reach plus 3 blocks and not behind a block: its head, name, distance, health bar, health, armour and held item.
 * It fades out 2 s after you look away. Information only: it reads what the client already shows and sends nothing
 * (Legit-safe).
 */
public class TargetCard extends Module {
    /** How much further than your reach the card picks up a target. */
    private static final double EXTRA_REACH = 3.0;

    private final BooleanSetting players;
    private final BooleanSetting mobs;

    private @Nullable LivingEntity target;

    public TargetCard() {
        super(ModuleCategory.GUI, "TargetCard", "A card for the player or mob you look at");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.players = new BooleanSetting("Players", "Show players", true));
        this.registerSetting(this.mobs = new BooleanSetting("Mobs", "Show mobs and animals", true));
        HudRegistry.register(new Element(this));
    }

    @Override
    public void onDisable() {
        this.target = null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        this.target = this.isEnabled() && mc.player != null && mc.level != null ? this.pick() : null;
    }

    /** The living entity under the crosshair within reach + 3, not behind a block. */
    private @Nullable LivingEntity pick() {
        Player self = mc.player;
        double reach = self.entityInteractionRange() + EXTRA_REACH;
        Vec3 eye = self.getEyePosition(1.0F);
        Vec3 look = self.getViewVector(1.0F);
        BlockHitResult block = mc.level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, self));
        double max = block.getType() == HitResult.Type.MISS ? reach : block.getLocation().distanceTo(eye);
        Vec3 end = eye.add(look.scale(max));
        AABB box = self.getBoundingBox().expandTowards(look.scale(max)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(self, eye, end, box, this::shows, max * max);
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    private boolean shows(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator() || living.isInvisibleTo(mc.player)) {
            return false;
        }
        return entity instanceof Player ? this.players.getCurrentValue() : entity instanceof Mob && this.mobs.getCurrentValue();
    }

    private static final class Element extends JelloHudElement {
        private static final float W = 336.0F;
        private static final float H = 74.0F;
        private static final float TILE = 50.0F;
        private static final float PAD = 12.0F;
        private static final int TEXT = 0xFF2E3238;
        private static final int SOFT = 0xFF8E949C;
        private static final int TILE_BG = 0xFFE9ECF1;
        private static final int TRACK = 0xFFE7E9ED;
        private static final int GREEN = 0xFF3DCB7E;
        /** A three-quarter view of the head. */
        private static final float TURN_DEGREES = 24.0F;

        private final TargetCard card;
        private final Spring health = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final Spring maxHealth = new Spring(20.0F, Spring.SOFT_OMEGA);
        private final Spring distance = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final Spring armour = new Spring(0.0F, Spring.SOFT_OMEGA);
        /** The last target, kept for the fade-out. */
        private @Nullable LivingEntity shown;
        /** When a target was last under the crosshair. */
        private long lastSeen = Long.MIN_VALUE / 2;

        Element(TargetCard card) {
            super(card, "jello.target-card", "Target Card", 2000L);
            this.card = card;
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.CENTER;
        }

        @Override
        public int defaultOffsetY() {
            return 100;
        }

        @Override
        protected float designWidth() {
            return W;
        }

        @Override
        protected float designHeight() {
            return H;
        }

        @Override
        protected boolean relevant(float partialTicks) {
            LivingEntity target = this.card.target;
            if (target != null) {
                Player self = Minecraft.getInstance().player;
                long now = SigmaClock.millis();
                // a card that has faded out (2 s linger and the fade) opens on the new numbers
                boolean fresh = now - this.lastSeen > 2600L;
                this.lastSeen = now;
                this.shown = target;
                this.health.target(target.getHealth());
                this.maxHealth.target(target.getMaxHealth());
                this.distance.target(target.distanceTo(self));
                this.armour.target(target.getArmorValue());
                if (fresh) {
                    this.health.snap(target.getHealth());
                    this.maxHealth.snap(target.getMaxHealth());
                    this.distance.snap(target.distanceTo(self));
                    this.armour.snap(target.getArmorValue());
                }
            }
            return target != null;
        }

        @Override
        protected void draw(float alpha, boolean preview, float partialTicks) {
            LivingEntity entity = preview ? Minecraft.getInstance().player : this.shown;
            if (entity == null) {
                return;
            }
            String name = preview ? "Steve" : entity.getDisplayName().getString();
            float health = preview ? 14.0F : this.health.get();
            float max = preview ? 20.0F : Math.max(1.0F, this.maxHealth.get());
            float meters = preview ? 6.2F : this.distance.get();
            int armour = preview ? 15 : Math.round(this.armour.get());
            String item = preview ? JelloText.t("modtext.targetcard.sampleItem", "Diamond Sword") : itemName(entity.getMainHandItem());

            HudUx.panel(0.0F, 0.0F, W, H, 12.0F, alpha);
            HudUx.round(PAD, PAD, TILE, TILE, 9.0F, HudUx.alpha(TILE_BG, alpha));
            if (alpha > 0.85F) {
                // the head is a picture-in-picture model, which cannot fade: it joins once the card is nearly opaque
                drawHead(entity, PAD, PAD, TILE);
            }

            float x = PAD + TILE + 12.0F;
            float right = W - 14.0F;
            String far = String.format(java.util.Locale.ROOT, "%.1f m", meters);
            float farWidth = HudUx.width(HudUx.LIGHT14, far);
            HudUx.text(HudUx.LIGHT14, right - farWidth, 16.0F, far, HudUx.alpha(SOFT, alpha));
            HudUx.textFit(HudUx.LIGHT20, x, 12.0F, name, Math.round(right - farWidth - 10.0F - x), HudUx.alpha(TEXT, 0.92F * alpha));

            float fraction = Math.max(0.0F, Math.min(1.0F, health / max));
            float barY = 39.0F;
            float barW = right - x;
            HudUx.round(x, barY, barW, 4.0F, 2.0F, HudUx.alpha(TRACK, alpha));
            if (fraction > 0.0F) {
                HudUx.round(x, barY, Math.max(4.0F, barW * fraction), 4.0F, 2.0F, HudUx.alpha(healthColor(fraction), alpha));
            }

            float rowY = 50.0F;
            int soft = HudUx.alpha(SOFT, alpha);
            String hp = Math.round(Math.ceil(health)) + " / " + Math.round(max);
            HudUx.text(HudUx.LIGHT14, x, rowY, hp, soft);
            float cursor = x + HudUx.width(HudUx.LIGHT14, hp) + 3.0F;
            heart(cursor + 5.0F, rowY + 7.5F, 9.0F, soft);
            cursor += 10.0F + 12.0F;
            if (armour > 0) {
                String armourText = JelloText.t("modtext.targetcard.armour", "Armour {0}", armour);
                HudUx.text(HudUx.LIGHT14, cursor, rowY, armourText, soft);
                cursor += HudUx.width(HudUx.LIGHT14, armourText) + 12.0F;
            }
            if (!item.isEmpty() && cursor < right - 20.0F) {
                HudUx.textFit(HudUx.LIGHT14, cursor, rowY, item, Math.round(right - cursor), soft);
            }
        }

        private static String itemName(ItemStack stack) {
            return stack.isEmpty() ? "" : stack.getHoverName().getString();
        }

        /** Green down to 60 %, orange by 30 %, red under 15 %. */
        private static int healthColor(float fraction) {
            if (fraction >= 0.6F) {
                return GREEN;
            }
            return fraction >= 0.3F
                    ? HudUx.mix(JelloHud.ORANGE, GREEN, (fraction - 0.3F) / 0.3F)
                    : HudUx.mix(JelloHud.RED, JelloHud.ORANGE, Math.max(0.0F, (fraction - 0.15F) / 0.15F));
        }

        /**
         * The entity's head and shoulders in the tile: its model, turned to a three-quarter view, drawn through the shared
         * bridge and clipped to the tile.
         */
        private static void drawHead(LivingEntity entity, float x, float y, float size) {
            try {
                Minecraft mc = Minecraft.getInstance();
                EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0F);
                state.nameTag = null;
                state.scoreText = null;
                if (state instanceof LivingEntityRenderState living) {
                    // turned a little: a three-quarter view
                    living.bodyRot = 180.0F + TURN_DEGREES;
                    living.yRot = 0.0F;
                    living.xRot = 0.0F;
                    living.deathTime = 0.0F;
                    living.hasRedOverlay = false;
                }
                float head = Math.max(0.4F, Math.min(1.2F, entity.getBbWidth() * 0.85F));
                float scale = size * 0.6F / head;
                float feetY = y + size * 0.58F + entity.getEyeHeight() * scale;
                // the canvas fits a box of 1.1 entity heights and centres the model on its middle
                float height = Math.max(entity.getBbHeight(), 0.1F);
                float boxHeight = scale * height * 1.1F;
                float centreY = feetY - scale * (height * 0.5F + 0.0625F);
                float boxWidth = Math.max(boxHeight, size * 2.0F);
                HudUx.clip(x, y, size, size);
                HudUx.canvas().model(state, height, x + size / 2.0F - boxWidth / 2.0F, centreY - boxHeight / 2.0F, boxWidth, boxHeight);
                HudUx.unclip();
            } catch (RuntimeException exception) {
                // a modded or odd entity without a GUI-safe renderer: the tile stays empty
            }
        }

        /** The ♥ the fonts cannot draw: two discs and a point. */
        private static void heart(float cx, float cy, float size, int color) {
            float s = size / 24.0F;
            float x = cx - 12.0F * s;
            float y = cy - 12.0F * s;
            HudUx.circle(x + 8.0F * s, y + 9.0F * s, 4.6F * s, color);
            HudUx.circle(x + 16.0F * s, y + 9.0F * s, 4.6F * s, color);
            HudUx.convex(new float[]{x + 3.6F * s, y + 10.8F * s, x + 20.4F * s, y + 10.8F * s, x + 12.0F * s, y + 21.0F * s}, color);
        }
    }
}

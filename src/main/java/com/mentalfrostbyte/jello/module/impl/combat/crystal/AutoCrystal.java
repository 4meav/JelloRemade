package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.combat.util.ExplosionDamage;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * Places end crystals by your target and breaks them, picking each spot by the estimated damage to the target and to
 * you ({@link ExplosionDamage}). Breaks a crystal that is worth it first, else places the best new one. Clicks and hits
 * through vanilla's own calls; aims with the movement packet. Draws the placement preview, the target highlight and
 * the damage tag, and owns the crystal HUD ({@link CrystalHud}). Settings as the crystal settings board.
 */
public class AutoCrystal extends Module {
    private @Nullable LivingEntity target;
    private @Nullable BlockPos placeBase;
    private float placeDamage;
    private float placeSelf;
    private @Nullable EndCrystal breakCrystal;
    private boolean placeNow;
    private int cooldown;
    private String status = "off";
    private final CombatRender.Labels labels = new CombatRender.Labels();

    public AutoCrystal() {
        super(ModuleCategory.COMBAT, "AutoCrystal", "Places and breaks crystals by your target");
        this.registerSetting(new ModeSetting("Target", "Which enemy to attack", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Place range", "How far away crystals are placed", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Break range", "How far away crystals are broken", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Min damage", "Least damage to the target worth a crystal", 6.0F, 0.0F, 20.0F, 0.5F));
        this.registerSetting(new NumberSetting<Float>("Max self damage", "Most damage to you a crystal may do", 4.0F, 0.0F, 20.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Anti suicide", "Never uses a crystal that could kill you", true));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between actions", 1.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at each crystal before placing or breaking it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows where the next crystal goes and your target", true));
        this.registerSetting(new BooleanSetting("Damage tags", "Shows the damage to the target and to you", true));
        this.registerSetting(new BooleanSetting("Crystal HUD", "Shows crystals, obsidian, totems, your target and the crystal modules", true));
        HudRegistry.register(new CrystalHud(this));
    }

    @Override
    public void onDisable() {
        this.target = null;
        this.placeBase = null;
        this.breakCrystal = null;
        this.placeNow = false;
        this.labels.clear();
        this.status = JelloText.t("modtext.autocrystal.off", "off");
        super.onDisable();
    }

    public @Nullable LivingEntity target() {
        return this.target;
    }

    /** "placing", "breaking", "waiting", "no target" or "no crystals", for the crystal HUD. */
    public String status() {
        return this.status;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return;
        }
        if (!event.isPre()) {
            this.act(player);
            return;
        }
        this.breakCrystal = null;
        this.placeNow = false;
        double placeRange = this.getNumberValueBySettingName("Place range");
        double breakRange = this.getNumberValueBySettingName("Break range");
        this.target = AutoTrap.pick(Math.max(placeRange, breakRange) + 6.0, this.getStringSettingValueByName("Target"));
        if (this.target == null) {
            this.placeBase = null;
            this.status = JelloText.t("modtext.autocrystal.noTarget", "no target");
            return;
        }
        this.findBreak(player, level, breakRange);
        this.findPlace(player, level, placeRange);
        if (this.cooldown > 0) {
            this.cooldown--;
            this.status = JelloText.t("modtext.autocrystal.waiting", "waiting");
            return;
        }
        boolean rotate = this.getBooleanValueFromSettingName("Rotate");
        if (this.breakCrystal != null) {
            if (rotate) {
                CombatHelper.rotate(event, CombatHelper.aim(this.breakCrystal.getBoundingBox().getCenter()));
            }
            this.status = JelloText.t("modtext.autocrystal.breaking", "breaking");
            return;
        }
        if (this.placeBase == null) {
            this.status = JelloText.t("modtext.autocrystal.waiting", "waiting");
            return;
        }
        if (crystalHand(player) == null) {
            this.status = JelloText.t("modtext.autocrystal.noCrystals", "no crystals");
            return;
        }
        if (rotate) {
            CombatHelper.rotate(event, CombatHelper.aim(Vec3.atCenterOf(this.placeBase).add(0.0, 0.5, 0.0)));
        }
        this.placeNow = true;
        this.status = JelloText.t("modtext.autocrystal.placing", "placing");
    }

    private void act(LocalPlayer player) {
        int delay = (int) this.getNumberValueBySettingName("Delay");
        if (this.breakCrystal != null && this.breakCrystal.isAlive()) {
            mc.gameMode.attack(player, this.breakCrystal);
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
            player.connection.send(ServerboundPunchPacket.INSTANCE);
            this.breakCrystal = null;
            this.cooldown = delay;
            return;
        }
        if (this.placeNow && this.placeBase != null) {
            BlockPos base = this.placeBase;
            InteractionHand hand = crystalHand(player);
            if (hand == InteractionHand.OFF_HAND) {
                CombatHelper.clickBlock(player, hand, base, Direction.UP);
            } else if (hand == InteractionHand.MAIN_HAND) {
                CombatHelper.withSlot(CombatHelper.findHotbar(Items.END_CRYSTAL), true,
                        () -> CombatHelper.clickBlock(player, InteractionHand.MAIN_HAND, base, Direction.UP));
            }
            this.placeNow = false;
            this.cooldown = delay;
        }
    }

    /** The hand to place crystals from: the offhand if it holds them, else the main hand (from the hotbar), or null. */
    private static @Nullable InteractionHand crystalHand(LocalPlayer player) {
        if (player.getOffhandItem().is(Items.END_CRYSTAL)) {
            return InteractionHand.OFF_HAND;
        }
        return CombatHelper.findHotbar(Items.END_CRYSTAL) == CombatHelper.NONE ? null : InteractionHand.MAIN_HAND;
    }

    /** A crystal in range whose explosion is worth it, the best one. */
    private void findBreak(LocalPlayer player, ClientLevel level, double range) {
        Vec3 eye = player.getEyePosition();
        float best = 0.0F;
        for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(range + 2.0))) {
            if (!crystal.isAlive() || CombatHelper.distanceToBox(eye, crystal.getBoundingBox()) > range) {
                continue;
            }
            float damage = this.worth(player, crystal.position());
            if (damage > best) {
                best = damage;
                this.breakCrystal = crystal;
            }
        }
    }

    /** The obsidian or bedrock in range where a new crystal does the most damage, if any is worth it. */
    private void findPlace(LocalPlayer player, ClientLevel level, double range) {
        this.placeBase = null;
        Vec3 eye = player.getEyePosition();
        int r = Mth.ceil(range);
        BlockPos origin = BlockPos.containing(eye);
        float best = 0.0F;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r - 1, -r), origin.offset(r, r, r))) {
            BlockState base = level.getBlockState(pos);
            if (!base.is(Blocks.OBSIDIAN) && !base.is(Blocks.BEDROCK)) {
                continue;
            }
            BlockPos above = pos.above();
            if (!level.getBlockState(above).isAir() || eye.distanceToSqr(Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0)) > range * range) {
                continue;
            }
            AABB space = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1, above.getY() + 2, above.getZ() + 1);
            if (!level.getEntities(null, space).isEmpty()) {
                continue;
            }
            Vec3 centre = new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
            float damage = this.worth(player, centre);
            if (damage > best) {
                best = damage;
                this.placeBase = pos.immutable();
                this.placeDamage = damage;
                this.placeSelf = ExplosionDamage.estimate(player, centre, ExplosionDamage.CRYSTAL);
            }
        }
    }

    /** Damage to the target from a crystal at {@code centre}, or 0 when it is not worth it or too dangerous to you. */
    private float worth(LocalPlayer player, Vec3 centre) {
        LivingEntity t = this.target;
        return t == null ? 0.0F : ExplosionDamage.worth(player, t, centre, ExplosionDamage.CRYSTAL, null,
                this.getNumberValueBySettingName("Min damage"), this.getNumberValueBySettingName("Max self damage"),
                this.getBooleanValueFromSettingName("Anti suicide"));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.labels.clear();
        LivingEntity t = this.target;
        BlockPos base = this.placeBase;
        if (t == null || mc.level == null) {
            return;
        }
        if (this.getBooleanValueFromSettingName("Placement preview")) {
            try (Ui6World world = Ui6World.begin()) {
                world.depth(false).lineWidth(1.6F);
                CombatRender.solid(world, CombatRender.entity(t), CombatRender.BLUE, 1.0F);
                if (base != null) {
                    CombatRender.topFace(world, base, CombatRender.PINK, false);
                    CombatRender.crystal(world, base, CombatRender.PINK);
                }
            }
        }
        if (base != null && this.getBooleanValueFromSettingName("Damage tags")) {
            this.labels.add(new Vec3(base.getX() + 0.5, base.getY() + 2.9, base.getZ() + 0.5),
                    new CombatRender.Part(String.format(Locale.ROOT, "-%.1f ", this.placeDamage), CombatRender.BLUE),
                    new CombatRender.Part(t.getName().getString(), CombatRender.WHITE),
                    new CombatRender.Part("  |  ", 0xFF8E949C),
                    new CombatRender.Part(String.format(Locale.ROOT, "-%.1f ", this.placeSelf), CombatRender.ORANGE),
                    new CombatRender.Part(JelloText.t("modtext.autocrystal.you", "you"), CombatRender.WHITE));
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        this.labels.draw();
    }
}

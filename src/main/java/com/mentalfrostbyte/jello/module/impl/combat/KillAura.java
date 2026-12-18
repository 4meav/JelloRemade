package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventKeepSprint;
import com.mentalfrostbyte.jello.event.impl.player.EventRunLoop;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventPlace;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.event.impl.player.action.EventUseItem;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.AttackRunnable;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.AuraESP;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.ExpirationTimer;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.InteractAutoBlock;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.TimedEntity;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.mixin.combat.MinecraftInvoker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HighestPriority;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Attacks entities around the player.
 * <p>
 * Port of upstream {@code KillAura} (f07acc6b) with NewAura's useful parts folded in. Settings keep their old names,
 * defaults and ranges; "Keep sprint" is new (from NewAura) and appended at the end.
 * <h2>Changes from upstream</h2>
 * <ul>
 *     <li><b>Rotations</b> go through {@link RotationService} (was RotationCore + RotationUtils). Lane A's pick hook
 *     reads them while {@link RotationService#isPickOverride()} is set, so "Raytrace" checks the crosshair hit of the
 *     server rotation, as before.</li>
 *     <li><b>Attacks</b> use the 26.x attack path ({@link AttackRunnable#attackEntity}): attack packet first, then the
 *     swing and punch packet; items with a minimum attack charge are respected.</li>
 *     <li><b>Timing.</b> The CPS gate keeps its tick accumulator but carries the remainder and re-rolls the interval
 *     after every attack, so the CPS really varies between Min and Max (upstream rolled it only on a setting change).
 *     "Cooldown" (unused upstream) now waits for a full attack-strength charge (NewAura's "1.9" click mode).</li>
 *     <li><b>Autoblock</b> blocks with a {@code blocks_attacks} item (shield) in either hand; swords no longer block.
 *     Mode names are kept. Vanilla mode with Unblock Rate 0 no longer divides by zero.</li>
 *     <li>"ESP" now switches the ring off (it was ignored).</li>
 *     <li>"JelloAI" behaves like "Smooth": the neural-net rotation (~1.4k lines) is not ported (P2).</li>
 *     <li>Non-silent view interpolation runs per frame on {@link EventRunLoop} (was the HUD pass, which stops when
 *     the HUD is hidden).</li>
 *     <li>Dead upstream state removed: {@code targetYaw/yawDifference/smoothYaw/currentSlot/animationProgress} and the
 *     attack-key {@code isPressed()} check, which consumed the player's clicks.</li>
 * </ul>
 */
public class KillAura extends Module {
    /* Cross-module API, kept from upstream: read by AutoPotion, NoSlow, TargetStrafe, OldHitting and others. */
    public static boolean isActive = false;
    public static Entity targetEntity;
    public static TimedEntity targetData;
    public static int attackCooldown;
    public static InteractAutoBlock autoBlock;

    private final ModeSetting rotationMode;
    private final NumberSetting<Float> rotationSpeed;
    private final BooleanSetting useRotationSpeed;
    private final BooleanSetting hitEvent;
    public final HashMap<Entity, Animation> entityAnimation = new HashMap<>();
    private final AuraESP auraESP = new AuraESP(this);
    private final AttackRunnable attackRunnable = new AttackRunnable(this);

    /** Ticks since the last attack; compared with the current CPS timing. */
    private float attackTimer;
    /** Player tick of the last attack volley: at most one per tick. */
    private int lastAttackTick = -1;
    /** Index into the targets for Switch and Multi2. */
    private int attackDelay;
    /** Hotbar slot at the last post-motion (upstream name). */
    private int blockDelay;
    private float eventUpdateYaw;
    private float eventUpdatePitch;

    private List<TimedEntity> targets = new ArrayList<>();
    private Rotation currentRotation = new Rotation(0.0F, 0.0F);
    private Rotation lastRotation = new Rotation(0.0F, 0.0F);

    public KillAura() {
        super(ModuleCategory.COMBAT, "KillAura", "Automatically attacks entities");
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Single", "Switch", "Multi", "Multi2"));
        this.registerSetting(new ModeSetting("Autoblock Mode", "Autoblock Mode", 0, "None", "NCP", "Basic1", "Basic2", "Basic3", "Vanilla"));
        this.registerSetting(new NumberSetting<Float>("Unblock Rate", "Unlock Ticks for Vanilla AutoBlock mode.", 0.0F, 0.0F, 2.0F, 1.0F)
                .setHidden(() -> !"Vanilla".equals(this.getStringSettingValueByName("Autoblock Mode"))));
        this.registerSetting(new ModeSetting("Sort Mode", "Sort Mode", 0, "Range", "Health", "Angle", "Armor", "Prev Range"));
        this.registerSetting(this.rotationMode = new ModeSetting("Rotation Mode", "The way you will look at entities", 0,
                "NCP", "AAC", "Smooth", "LockView", "Test", "Test2", "JelloAI", "None"));
        this.registerSetting(this.useRotationSpeed = new BooleanSetting("Use Rotation Speed", "Max rotation change per tick.", true));
        this.registerSetting(this.rotationSpeed = new NumberSetting<>("Rotation Speed", "Max rotation change per tick.", 6.0F, 6.0F, 360.0F, 6.0F));
        this.registerSetting(new NumberSetting<Float>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F));
        this.registerSetting(new NumberSetting<Float>("Min CPS", "Min CPS value", 8.0F, 1.0F, 20.0F, 1.0F)
                .addObserver(setting -> autoBlock.initializeCpsTimings()));
        this.registerSetting(new NumberSetting<Float>("Max CPS", "Max CPS value", 8.0F, 1.0F, 20.0F, 1.0F)
                .addObserver(setting -> autoBlock.initializeCpsTimings()));
        this.registerSetting(new BooleanSetting("Interact autoblock", "Send interact packet when blocking", true));
        this.registerSetting(this.hitEvent = new BooleanSetting("HitEvent", "Change the hit event (vanilla autoblock?legit)", true));
        this.registerSetting(new BooleanSetting("Players", "Hit players", true));
        this.registerSetting(new BooleanSetting("Animals", "Hit animals", false));
        this.registerSetting(new BooleanSetting("Monsters", "Hit monsters", false));
        this.registerSetting(new BooleanSetting("Invisible", "Hit invisible entites", true));
        this.registerSetting(new BooleanSetting("Raytrace", "Helps the aura become more legit", true));
        this.registerSetting(new BooleanSetting("Cooldown", "Use attack cooldown (1.9+)", false));
        this.registerSetting(new BooleanSetting("No swing", "Hit without swinging", false));
        this.registerSetting(new BooleanSetting("Disable on death", "Disable on death", true));
        this.registerSetting(new BooleanSetting("Through walls", "Target entities through walls", true));
        this.registerSetting(new BooleanSetting("Silent", "Silent rotations", true));
        this.registerSetting(new BooleanSetting("ESP", "ESP on targets", true));
        this.registerSetting(new ColorSetting("ESP Color", "The render color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        // New (folded in from NewAura).
        this.registerSetting(new BooleanSetting("Keep sprint", "Keep sprinting and speed when hitting", false));

        autoBlock = new InteractAutoBlock(this);
    }

    public static Rotation getCurrentRotation(KillAura killAura) {
        return killAura.currentRotation;
    }

    public static List<TimedEntity> getTargets(KillAura killAura) {
        return killAura.targets;
    }

    public static int getAttackDelay(KillAura killAura) {
        return killAura.attackDelay;
    }

    public static void setAttackDelya(KillAura killAura, int attackDelay) {
        killAura.attackDelay = attackDelay;
    }

    @Override
    public void onEnable() {
        this.targets = new ArrayList<>();
        targetEntity = null;
        targetData = null;
        isActive = false;
        attackCooldown = 0;
        this.attackDelay = 0;
        this.entityAnimation.clear();
        autoBlock.initializeCpsTimings();
        this.attackTimer = autoBlock.getCpsTiming(0);

        LocalPlayer player = mc.player;
        if (player != null) {
            this.lastRotation = new Rotation(RotationService.getSentYaw(), RotationService.getSentPitch());
            this.currentRotation = new Rotation(player.getYRot(), player.getXRot());
            autoBlock.setBlockingState(autoBlock.hasBlockingItem() && mc.options.keyUse.isDown());
            this.blockDelay = player.getInventory().getSelectedSlot();
        }
    }

    @Override
    public void onDisable() {
        if (autoBlock.isBlocking() && !mc.options.keyUse.isDown()) {
            autoBlock.stopAutoBlock();
        }
        autoBlock.setBlockingState(false);
        targetEntity = null;
        targetData = null;
        this.targets.clear();
        this.entityAnimation.clear();
        isActive = false;
        RotationService.setPickOverride(false);
    }

    /** Upstream returned early from every handler while BlockFly was on. */
    private static boolean pausedByBlockFly() {
        return Client.getInstance().isModuleEnabled(BlockFly.class);
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        if (this.isEnabled() && this.getBooleanValueFromSettingName("Disable on death")) {
            Client.getInstance().notificationManager.send("Aura", JelloText.t("modtext.killaura.disabledRespawn", "Aura disabled due to respawn"));
            this.toggle();
        }
    }

    @EventTarget
    @HighestPriority
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || pausedByBlockFly()) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Disable on death") && !player.isAlive()) {
            this.toggle();
            Client.getInstance().notificationManager.send("Aura", JelloText.t("modtext.killaura.disabledDeath", "Aura disabled due to death"));
            return;
        }

        String autoblockMode = this.getStringSettingValueByName("Autoblock Mode");
        if (targetEntity != null && autoBlock.isBlocking() && MovementUtil.isMoving() && "NCP".equals(autoblockMode)) {
            autoBlock.stopAutoBlock();
        }

        if (autoBlock.isBlocking() && (!autoBlock.hasBlockingItem() || targetEntity == null)) {
            // Vanilla releases the item once the use key is up and onStopUseItem stops cancelling.
            autoBlock.setBlockingState(false);
        }

        this.updateTargetSelection();

        if (this.targets.isEmpty() || targetData == null) {
            RotationService.setPickOverride(false);
            return;
        }

        this.attackTimer++;
        this.updateRotation();

        if ("Test".equals(this.rotationMode.getCurrentValue())
                && this.eventUpdateYaw - player.getYRot() != 0.0F
                && player.tickCount % 50 == 0) {
            this.currentRotation.yaw = this.eventUpdateYaw;
            this.currentRotation.pitch = this.eventUpdatePitch;
        }

        float speed = this.rotationSpeed.getCurrentValue();
        Rotation last = new Rotation(this.lastRotation.yaw, this.lastRotation.pitch);
        Rotation wanted = new Rotation(this.currentRotation.yaw, this.currentRotation.pitch);
        Rotation limited = this.useRotationSpeed.getCurrentValue() ? RotationService.limitAngleChange(last, wanted, speed, speed) : wanted;
        float[] fixed = RotationService.gcdFix(
                new float[]{limited.yaw, limited.pitch},
                new float[]{RotationService.getSentYaw(), RotationService.getSentPitch()});
        this.currentRotation.yaw = fixed[0];
        this.currentRotation.pitch = fixed[1];

        RotationService.setRotation(this.currentRotation.yaw, this.currentRotation.pitch);
        boolean pick = this.getBooleanValueFromSettingName("Raytrace") && mc.gui.screen() == null;
        RotationService.setPickOverride(pick);
        if (pick) {
            // Upstream: mc.gameRenderer.getMouseOver(1.0F), "might fix issue with slow raytrace update".
            ((MinecraftInvoker) mc).sigmaCombat$pick(1.0F);
        }

        if (!this.hitEvent.getCurrentValue()) {
            this.attack();
        }

        if (attackCooldown > 0) {
            attackCooldown--;
        }
    }

    /** The HitEvent attack: tick-aligned, in the key-handling window before the player tick (Minecraft.handleKeybinds). */
    @EventTarget
    @HighestPriority
    public void onPlace(EventPlace event) {
        if (pausedByBlockFly()) {
            return;
        }
        if (!this.targets.isEmpty() && this.hitEvent.getCurrentValue()) {
            this.attack();
        }
    }

    @EventTarget
    @HighestPriority
    public void onMotion(EventMotion event) {
        if (pausedByBlockFly() || this.targets.isEmpty() || mc.player == null) {
            return;
        }

        if (event.isPre()) {
            this.eventUpdateYaw = event.getYaw();
            this.eventUpdatePitch = event.getPitch();
            if (targetEntity != null) {
                event.setYaw(RotationService.getYaw());
                event.setPitch(RotationService.getPitch());
            }
        } else {
            this.blockDelay = mc.player.getInventory().getSelectedSlot();
            if (targetEntity != null && autoBlock.canAutoBlock()) {
                autoBlock.performAutoBlock(targetEntity, this.currentRotation.yaw, this.currentRotation.pitch);
            }
        }
    }

    @EventTarget
    public void onStopUseItem(EventStopUseItem event) {
        if (pausedByBlockFly() || mc.player == null) {
            return;
        }

        String mode = this.getStringSettingValueByName("Autoblock Mode");
        if (!"None".equals(mode) && !"Vanilla".equals(mode)
                && (autoBlock.hasBlockingItem() || this.blockDelay != mc.player.getInventory().getSelectedSlot())
                && targetEntity != null) {
            event.cancelled = true;
        }
    }

    /**
     * Fires every tick before {@link EventPlace}, which is skipped while an item is in use. With a shield up, the
     * HitEvent attack runs here (upstream blocked with swords, which the client never treated as "in use").
     * Then the Vanilla autoblock: holds the use key every (Unblock Rate + 1) ticks while the crosshair is on an entity.
     */
    @EventTarget
    @HighestPriority
    public void onUseItem(EventUseItem event) {
        LocalPlayer player = mc.player;
        if (player != null && this.hitEvent.getCurrentValue() && !this.targets.isEmpty() && !pausedByBlockFly()
                && player.isUsingItem() && player.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) {
            this.attack();
        }

        if (targetEntity == null || mc.player == null || !"Vanilla".equals(this.getStringSettingValueByName("Autoblock Mode"))) {
            return;
        }
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.ENTITY || !autoBlock.hasBlockingItem()) {
            return;
        }

        int unblockRate = Math.max(0, (int) this.getNumberValueBySettingName("Unblock Rate"));
        if (mc.player.tickCount % (unblockRate + 1) == 0) {
            event.useItem = true;
        }
    }

    /** Non-silent rotations move the camera, interpolated per frame. */
    @EventTarget
    public void onFrame(EventRunLoop event) {
        if (pausedByBlockFly() || mc.player == null) {
            return;
        }
        if (targetData != null && !this.getBooleanValueFromSettingName("Silent") && !"None".equals(this.rotationMode.getCurrentValue())) {
            float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            mc.player.setYRot(Mth.wrapDegrees(this.lastRotation.yaw + (this.currentRotation.yaw - this.lastRotation.yaw) * partialTicks));
            mc.player.setXRot(Mth.wrapDegrees(this.lastRotation.pitch + (this.currentRotation.pitch - this.lastRotation.pitch) * partialTicks));
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (pausedByBlockFly()) {
            return;
        }

        Iterator<Map.Entry<Entity, Animation>> iterator = this.entityAnimation.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Entity, Animation> entry = iterator.next();
            entry.getValue().changeDirection(Animation.Direction.BACKWARDS);
            if (entry.getValue().calcPercent() == 0.0F) {
                iterator.remove();
            }
        }

        for (TimedEntity target : this.targets) {
            if (target == null) {
                continue;
            }
            Animation animation = this.entityAnimation.get(target.getEntity());
            if (animation == null) {
                this.entityAnimation.put(target.getEntity(), new Animation(250, 250));
            } else {
                animation.changeDirection(Animation.Direction.FORWARDS);
            }
        }

        if (this.getBooleanValueFromSettingName("ESP")) {
            for (Entity entity : this.entityAnimation.keySet()) {
                this.auraESP.renderEsp(entity);
            }
        }
    }

    @EventTarget
    public void onKeepSprint(EventKeepSprint event) {
        if (targetEntity != null && this.getBooleanValueFromSettingName("Keep sprint")) {
            event.greater = false;
        }
    }

    /** Upstream used this for JelloAI hit rewards; the rotation net is not ported, so it does nothing. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
    }

    public boolean isAutoblockActive() {
        String mode = this.getStringSettingValueByName("Autoblock Mode");
        return targetEntity != null && autoBlock.hasBlockingItem() && !"None".equals(mode) && !"Vanilla".equals(mode);
    }

    @Override
    public boolean isEnabled2() {
        return this.isEnabled() && this.isAutoblockActive();
    }

    private void resetTargets() {
        LocalPlayer player = mc.player;
        targetData = null;
        targetEntity = null;
        this.targets.clear();
        this.attackTimer = autoBlock.getCpsTiming(0);
        isActive = false;
        if (player != null) {
            this.currentRotation.yaw = player.getYRot();
            this.currentRotation.pitch = player.getXRot();
        }
    }

    private void updateTargetSelection() {
        float range = this.getNumberValueBySettingName("Range");
        String mode = this.getStringSettingValueByName("Mode");
        List<TimedEntity> sorted = TargetLock.filter(autoBlock.sortTargets(autoBlock.getPotentialTargets(range)), TimedEntity::getEntity);
        if (sorted.isEmpty()) {
            this.resetTargets();
            return;
        }

        // The closest target by the sort mode; everything is already within Range.
        targetEntity = sorted.get(0).getEntity();

        // Switch and Multi2 walk the targets in world order, as upstream did.
        List<TimedEntity> list = mode.equals("Single") || mode.equals("Multi") ? sorted
                : TargetLock.filter(autoBlock.getPotentialTargets(range), TimedEntity::getEntity);
        if (list.isEmpty()) {
            this.resetTargets();
            return;
        }

        this.targets = list;
        if (!mode.equals("Switch")) {
            targetData = this.targets.get(0);
        }

        if (mode.equals("Multi2")) {
            if (this.attackDelay >= this.targets.size()) {
                this.attackDelay = 0;
            }
            targetData = this.targets.get(this.attackDelay);
        } else if (mode.equals("Switch")) {
            boolean needsNext = targetData == null
                    || targetData.getTimer() == null
                    || targetData.isExpired()
                    || !this.targets.contains(targetData)
                    || mc.player.distanceTo(targetData.getEntity()) > range;
            if (needsNext) {
                if (this.attackDelay + 1 < this.targets.size()) {
                    if (targetData != null) {
                        this.attackDelay++;
                    }
                } else {
                    this.attackDelay = 0;
                }

                long keepMs = !"NCP".equals(this.rotationMode.getCurrentValue()) ? 500L : 270L;
                targetData = new TimedEntity(this.targets.get(this.attackDelay).getEntity(), new ExpirationTimer(keepMs));
            }
        }

        if (this.attackDelay >= this.targets.size()) {
            this.attackDelay = 0;
        }

        if (!mode.equals("Multi")) {
            this.targets = new ArrayList<>();
            this.targets.add(targetData);
        }
    }

    private void updateRotation() {
        LocalPlayer player = mc.player;
        Entity entity = targetData.getEntity();
        Rotation aim = RotationService.getAdvancedRotation(entity, !this.getBooleanValueFromSettingName("Through walls"));
        if (aim == null) {
            // Not visible this tick (only possible with Through walls off): hold the current rotation.
            aim = new Rotation(this.currentRotation.yaw, this.currentRotation.pitch);
        }

        float yawDifference = RotationService.getShortestAngleDifference(this.currentRotation.yaw, aim.yaw);
        float pitchDifference = aim.pitch - this.currentRotation.pitch;

        this.lastRotation.yaw = this.currentRotation.yaw;
        this.lastRotation.pitch = this.currentRotation.pitch;

        switch (this.rotationMode.getCurrentValue()) {
            case "NCP", "LockView" -> {
                this.currentRotation.yaw = aim.yaw;
                this.currentRotation.pitch = aim.pitch;
            }
            case "None" -> {
                this.currentRotation.yaw = player.getYRot();
                this.currentRotation.pitch = player.getXRot();
            }
            // AAC, Smooth, Test, Test2 (identical upstream) and JelloAI: at most 10 degrees per tick.
            default -> {
                float maxStep = 10.0F;
                if (Math.abs(yawDifference) > maxStep) {
                    yawDifference = maxStep * Math.signum(yawDifference);
                }
                if (Math.abs(pitchDifference) > maxStep) {
                    pitchDifference = maxStep * Math.signum(pitchDifference);
                }
                this.currentRotation.yaw += yawDifference;
                this.currentRotation.pitch += pitchDifference;
            }
        }

        this.currentRotation.pitch = MthCompat.clamp(this.currentRotation.pitch, -90.0F, 90.0F);
    }

    private void attack() {
        LocalPlayer player = mc.player;
        if (player == null || targetData == null || targetData.getEntity() == null) {
            return;
        }
        if (this.attackTimer < autoBlock.getCpsTiming(0) || player.tickCount == this.lastAttackTick) {
            return;
        }
        // 1.9+ cooldown: wait for a full attack-strength charge.
        if (this.getBooleanValueFromSettingName("Cooldown") && player.getAttackStrengthScale(0.0F) < 1.0F) {
            return;
        }

        this.attackRunnable.run();
        if (!this.attackRunnable.hasAttacked()) {
            return;
        }

        // Keep at most one tick of remainder, so a long raytrace miss does not turn into a burst of hits.
        this.attackTimer = Math.max(0.0F, Math.min(this.attackTimer - autoBlock.getCpsTiming(0), 1.0F));
        autoBlock.rollNextTiming();
        this.lastAttackTick = player.tickCount;
        isActive = true;
        if (this.getStringSettingValueByName("Mode").equals("Multi2")) {
            this.attackDelay++;
        }
    }
}

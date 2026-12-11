package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventRunLoop;
import com.mentalfrostbyte.jello.event.impl.player.action.EventPlace;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.event.impl.player.action.EventUseItem;
import com.mentalfrostbyte.jello.hooks.BreakHold;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.sdhq.eventBus.EventBus;

/**
 * Game-loop and click events. Old sites: {@code Minecraft#run}, {@code #loadWorld}, {@code #processKeyBinds},
 * {@code #clickMouse}, {@code #rightClickMouse}, {@code #middleClickMouse}.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    // ---- E31 EventRunLoop: every frame, before the frame's work. ----

    @Inject(method = "runTick", at = @At("HEAD"))
    private void sigma$runLoop(boolean advanceGameTime, CallbackInfo ci) {
        EventBus.call(new EventRunLoop());
    }

    // ---- GameTimer: the tick length DeltaTracker.Timer divides by. Vanilla's value already follows the server's
    // TickRateManager (a slowed tick rate makes it longer; a frozen one stops game time elsewhere), and the timer speed
    // applies on top, as the old timerSpeed multiplied the elapsed partial ticks. ----

    @ModifyReturnValue(method = "getTickTargetMillis", at = @At("RETURN"))
    private float sigma$gameTimer(float tickMillis) {
        float speed = GameTimer.getSpeed();
        return speed == GameTimer.DEFAULT_SPEED ? tickMillis : tickMillis / speed;
    }

    // ---- RotationService: back to the player's own rotation after the tick's crosshair pick, which also clears
    // KillAura's pick override (upstream reset RotationCore at the same point of the tick). ----

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pick(F)V", shift = At.Shift.AFTER))
    private void sigma$resetRotation(CallbackInfo ci) {
        LocalPlayer player = ((Minecraft) (Object) this).player;
        if (player != null) {
            RotationService.resetToPlayer(player.getYRot(), player.getXRot());
        }
    }

    // ---- E07 EventLoadWorld: after joining a world or changing dimension (not on disconnect). ----

    @Inject(method = "setLevel", at = @At("TAIL"))
    private void sigma$loadWorld(ClientLevel level, CallbackInfo ci) {
        EventBus.call(new EventLoadWorld());
    }

    // ---- E23 EventUseItem and E24 EventPlace, in handleKeybinds just before the "using an item?" branch. E23's
    // useItem replaces "use key held" for the release decision (E17) and for the auto-repeat use. E24 fires when no item
    // is in use, before the attack/use/pick clicks are processed. ----

    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
    private void sigma$useItem(CallbackInfo ci, @Share("useItem") LocalRef<EventUseItem> useItem) {
        Minecraft minecraft = (Minecraft) (Object) this;
        EventUseItem event = new EventUseItem(minecraft.options.keyUse.isDown());
        EventBus.call(event);
        useItem.set(event);

        if (minecraft.player != null && !minecraft.player.isUsingItem()) {
            EventBus.call(new EventPlace());
        }
    }

    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean sigma$useKeyDown(KeyMapping mapping, Operation<Boolean> original, @Share("useItem") LocalRef<EventUseItem> useItem) {
        EventUseItem event = useItem.get();
        if (event != null && mapping == ((Minecraft) (Object) this).options.keyUse) {
            return event.useItem;
        }
        return original.call(mapping);
    }

    // ---- E17 EventStopUseItem: cancel keeps using the item after the use key is released. ----

    @WrapWithCondition(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;releaseUsingItem(Lnet/minecraft/world/entity/player/Player;)V"))
    private boolean sigma$stopUseItem(MultiPlayerGameMode gameMode, Player player) {
        EventStopUseItem event = new EventStopUseItem();
        EventBus.call(event);
        return !event.isCancelled();
    }

    // ---- E18 EventClick: cancel aborts the click. ----

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void sigma$clickLeft(CallbackInfoReturnable<Boolean> cir) {
        EventClick event = new EventClick(EventClick.Button.LEFT);
        EventBus.call(event);
        if (event.isCancelled()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void sigma$clickRight(CallbackInfo ci) {
        EventClick event = new EventClick(EventClick.Button.RIGHT);
        EventBus.call(event);
        if (event.isCancelled()) {
            ci.cancel();
        }
    }

    /**
     * At the call in {@code handleKeybinds}, not at HEAD of {@code pickBlockOrEntity}: ViaFabricPlus (1.21.2 and older)
     * has a cancellable HEAD there that would return before a Sigma HEAD hook (VIA A6).
     */
    @WrapWithCondition(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pickBlockOrEntity()V"))
    private boolean sigma$clickMiddle(Minecraft minecraft) {
        EventClick event = new EventClick(EventClick.Button.MID);
        EventBus.call(event);
        return !event.isCancelled();
    }

    // ---- E26 EventRayTraceResult around the entity attack in startAttack: pre (hovering) before the attack, where
    // cancel returns without attacking, swinging or sending the punch; post (unhovered, same object) after it. ----

    @Inject(method = "startAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;attack(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V"), cancellable = true)
    private void sigma$attackPre(CallbackInfoReturnable<Boolean> cir, @Share("rayTrace") LocalRef<EventRayTraceResult> rayTrace) {
        if (!(((Minecraft) (Object) this).hitResult instanceof EntityHitResult hit)) {
            return;
        }

        EventRayTraceResult event = new EventRayTraceResult(hit.getEntity(), true);
        EventBus.call(event);
        if (event.isCancelled()) {
            cir.setReturnValue(false);
            return;
        }
        rayTrace.set(event);
    }

    @Inject(method = "startAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;attack(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V", shift = At.Shift.AFTER))
    private void sigma$attackPost(CallbackInfoReturnable<Boolean> cir, @Share("rayTrace") LocalRef<EventRayTraceResult> rayTrace) {
        EventRayTraceResult event = rayTrace.get();
        if (event != null) {
            rayTrace.set(null);
            event.unhover();
            EventBus.call(event);
        }
    }

    // ---- BreakHold: a module mining through the game mode keeps its break when the attack key is up. ----

    @WrapWithCondition(method = "continueAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;stopDestroyBlock()V"))
    private boolean sigma$breakHold(MultiPlayerGameMode gameMode) {
        return !BreakHold.isHeld();
    }
}

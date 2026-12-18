package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * {@link ElytraFlight} for Jello AI's "Fly there": Elytra Autopilot behind the facade. The module is looked up on each
 * call, so a mode switch (Jello Legit has no autopilot) is seen at once.
 */
final class AutopilotFlight implements ElytraFlight {
    static final AutopilotFlight INSTANCE = new AutopilotFlight();

    private AutopilotFlight() {
    }

    private static @Nullable ElytraAutopilot module() {
        ModuleManager manager = Client.getInstance().moduleManager;
        return manager == null ? null : manager.getModuleByClass(ElytraAutopilot.class);
    }

    @Override
    public boolean ready() {
        return this.unavailableReason() == null;
    }

    @Override
    public @Nullable String unavailableReason() {
        ElytraAutopilot autopilot = module();
        if (autopilot == null) {
            return JelloText.t("ai.elytra.notInstalled", "Elytra Autopilot is a Jello module");
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return JelloText.t("elytra.command.noWorld", "Join a world first");
        }
        if (!ItemModuleUtil.isUsableElytra(player.getItemBySlot(EquipmentSlot.CHEST))) {
            return JelloText.t("elytra.refuse.noElytra", "Wear an elytra first");
        }
        return null;
    }

    @Override
    public StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
        String why = this.unavailableReason();
        if (why != null) {
            return StartResult.refused(why);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && !player.level().dimension().equals(dim)) {
            return StartResult.refused(JelloText.t("elytra.refuse.otherDim", "{0} is in another dimension", label));
        }
        why = module().start(new ElytraAutopilot.Destination(pos.getX() + 0.5, pos.getZ() + 0.5, label));
        return why == null ? new StartResult(StartResult.Outcome.STARTED, 0, null, null) : StartResult.refused(why);
    }

    @Override
    public boolean flying() {
        ElytraAutopilot autopilot = module();
        return autopilot != null && autopilot.flying();
    }

    @Override
    public FlightView view() {
        ElytraAutopilot autopilot = module();
        return autopilot == null ? FlightView.NONE : autopilot.view();
    }

    @Override
    public void stop() {
        ElytraAutopilot autopilot = module();
        if (autopilot != null && autopilot.isEnabled()) {
            autopilot.setEnabled(false);
        }
    }
}

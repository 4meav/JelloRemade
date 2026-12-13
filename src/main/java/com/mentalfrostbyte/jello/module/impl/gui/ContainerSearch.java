package com.mentalfrostbyte.jello.module.impl.gui;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.containersearch.ContainerFinder;
import com.mentalfrostbyte.jello.containersearch.SearchBar;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (no upstream code): a search bar over chests, barrels, shulker boxes, ender chests and the player inventory
 * (drawn by {@code mixin.visuals.ContainerSearchScreenMixin}); typing dims the slots that do not match and outlines
 * the matches, by name, enchantments, potion effects, lore and what is inside shulker boxes. Ctrl+F focuses it, Esc
 * clears it. "Find nearby" (the bar's menu, {@code .find <item>}) lists the containers the user has opened that hold
 * the item ({@link ContainerCache}, saved per server or world under {@code sigma5/containers/}); in Jello it outlines
 * them in the world for 10 s and offers "Go here". Never opens a container itself.
 * <p>Off by default: the bar shows above the container as soon as the module is on, which the 1.16 screens did not have.
 */
public class ContainerSearch extends Module {
    private static boolean hooksInstalled;

    public ContainerSearch() {
        super(ModuleCategory.GUI, "ContainerSearch", "Search bar in containers, and find items in chests you opened");
        this.registerSetting(new BooleanSetting("Remember containers", "Remember what is in the containers you open, for Find nearby", true));
    }

    public static @Nullable ContainerSearch active() {
        ContainerSearch module = com.mentalfrostbyte.Client.getInstance().getModule(ContainerSearch.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** Whether opened containers are recorded. */
    public static boolean remembering() {
        ContainerSearch module = active();
        return module != null && module.getBooleanValueFromSettingName("Remember containers");
    }

    @Override
    public void initialize() {
        installHooks();
    }

    @Override
    public void onEnable() {
        installHooks();
    }

    @Override
    public void onDisable() {
        ContainerCache.reset();
        ContainerFinder.clearHighlight();
    }

    private static void installHooks() {
        if (hooksInstalled) {
            return;
        }
        hooksInstalled = true;
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() && remembering()) {
                ContainerCache.onUseBlock(level, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> ContainerCache.reset());
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (this.getBooleanValueFromSettingName("Remember containers")) {
            ContainerCache.tick(mc);
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        float alpha = ContainerFinder.alpha();
        if (mc.level == null || alpha <= 0.0F) {
            return;
        }
        for (ContainerFinder.Result result : ContainerFinder.highlighted()) {
            if (!result.here()) {
                continue;
            }
            AABB box = result.box();
            PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(result.entry().pos());
            AABB relative = box.move(rel.x - result.entry().pos().getX(), rel.y - result.entry().pos().getY(), rel.z - result.entry().pos().getZ());
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glAlphaFunc(GL11.GL_ALWAYS, 0.0F);
            RenderUtil.render3DColoredBox(relative, RenderUtil2.applyAlpha(0xFF000000 | SearchBar.ACCENT, 0.12F * alpha));
            RenderUtil.renderWireframeBox(relative, 2.0F, RenderUtil2.applyAlpha(0xFF000000 | SearchBar.ACCENT, 0.9F * alpha));
            GL11.glDisable(GL11.GL_BLEND);
        }
    }
}

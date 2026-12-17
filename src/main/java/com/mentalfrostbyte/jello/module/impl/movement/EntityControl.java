package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Steer mounts without a saddle, and pigs and striders without the stick: the mount's controlling-passenger check
 * treats the local player as saddled and holding the stick ({@code EntityControlSaddleMixin},
 * {@code EntityControlStickMixin}). The client then drives the mount. Whether the server follows depends on the
 * server; a vanilla server keeps moving an unsaddled mount itself. Speed is EntitySpeed's job, kept apart.
 */
public class EntityControl extends Module {
    public EntityControl() {
        super(ModuleCategory.MOVEMENT, "EntityControl", "Steer mounts without a saddle");
    }

    /** Read by the mixins: true when this mount's rider is the local player and the module is on. */
    public boolean controls(Entity mount) {
        return this.isEnabled() && mount.getFirstPassenger() != null && mount.getFirstPassenger() == Minecraft.getInstance().player;
    }
}

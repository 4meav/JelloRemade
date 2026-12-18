package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** {@link Probe} over the live client world: what the player could see now. Client thread only. */
public final class McProbe implements Probe {
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private @Nullable Level level;

    public McProbe level(@Nullable Level level) {
        this.level = level;
        return this;
    }

    @Override
    public int entry(int x, int y, int z) {
        Level l = this.level;
        if (l == null || y < l.getMinY() || y > l.getMaxY() || !l.hasChunk(x >> 4, z >> 4)) {
            return Nav.UNKNOWN;
        }
        return NavBlocks.TABLE.entry(NavBlocks.id(l.getBlockState(this.cursor.set(x, y, z))));
    }
}

package com.mentalfrostbyte.jello.pathing;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.UUID;

/**
 * C5: what a goto heads for. The Goto screen's tabs map one-to-one (07 §D.1 screen 2).
 */
public sealed interface GotoTarget {

    /** Short text for notifications and the Hub, e.g. "Home", "100 64 -200", "nearest Crafting Table". */
    String describe();

    /**
     * A position. {@code yKnown=false} (map click, chat link without Y, imported old waypoints) means "this X/Z column,
     * any height": Baritone gets a GoalXZ.
     */
    record ToPos(BlockPos pos, boolean yKnown, ResourceKey<Level> dimension) implements GotoTarget {
        @Override
        public String describe() {
            return this.yKnown
                    ? this.pos.getX() + " " + this.pos.getY() + " " + this.pos.getZ()
                    : this.pos.getX() + " " + this.pos.getZ();
        }
    }

    /** A stored waypoint; uses its position, Y knowledge and dimension, and removes DEATH waypoints on arrival. */
    record ToWaypoint(Waypoint waypoint) implements GotoTarget {
        @Override
        public String describe() {
            return this.waypoint.name();
        }
    }

    /** A player, by UUID: goes to their current position, or the last position seen if they left render distance. */
    record ToPlayer(UUID playerId, String playerName) implements GotoTarget {
        @Override
        public String describe() {
            return this.playerName;
        }
    }

    /** The nearest block of a type (crafting table, portal, bed...). Needs PATHFIND; hidden in guide mode. */
    record ToBlock(Block block) implements GotoTarget {
        @Override
        public String describe() {
            return "nearest " + this.block.getName().getString();
        }
    }

    /** {@code distance} blocks along {@code yaw} from where the goto starts. */
    record InDirection(float yaw, int distance) implements GotoTarget {
        @Override
        public String describe() {
            return this.distance + " blocks ahead";
        }
    }
}

package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Phase 0 placeholder service: nothing works, every goto fails at once. Lane W1 replaces it via {@link Pathing#install}.
 */
public final class NoPathing implements PathingService {
    public static final NoPathing INSTANCE = new NoPathing();

    private NoPathing() {
    }

    @Override
    public String name() {
        return "None";
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public @Nullable String unavailableReason() {
        return "Pathing is not initialised yet";
    }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.noneOf(Capability.class);
    }

    @Override
    public GotoHandle goTo(GotoTarget target, GotoOptions options) {
        return new FailedHandle(target, options);
    }

    @Override
    public Optional<GotoHandle> activeGoto() {
        return Optional.empty();
    }

    @Override
    public boolean walkInDirection(float yaw) {
        return false;
    }

    @Override
    public boolean mine(int quantity, Block... blocks) {
        return false;
    }

    @Override
    public boolean follow(Predicate<Entity> filter) {
        return false;
    }

    @Override
    public boolean pickup(Predicate<ItemStack> filter) {
        return false;
    }

    @Override
    public boolean explore(int centerX, int centerZ) {
        return false;
    }

    @Override
    public boolean farm(int range, @Nullable BlockPos center) {
        return false;
    }

    @Override
    public boolean clearArea(BlockPos corner1, BlockPos corner2) {
        return false;
    }

    @Override
    public void pause(Object owner) {
    }

    @Override
    public void resume(Object owner) {
    }

    @Override
    public boolean isPaused() {
        return false;
    }

    @Override
    public void stop() {
    }

    @Override
    public void forceStop() {
    }

    @Override
    public PathStatus status() {
        return PathStatus.IDLE;
    }

    @Override
    public PathSnapshot path() {
        return PathSnapshot.EMPTY;
    }

    @Override
    public void addListener(PathListener listener) {
    }

    @Override
    public void removeListener(PathListener listener) {
    }

    @Override
    public boolean executeCommand(String command) {
        return false;
    }

    @Override
    public Stream<String> tabComplete(String partialCommand) {
        return Stream.empty();
    }

    @Override
    public Optional<PathingSettings> settings() {
        return Optional.empty();
    }

    @Override
    public void setOverride(Object owner, String settingName, String value) {
    }

    @Override
    public void clearOverrides(Object owner) {
    }

    private record FailedHandle(GotoTarget target, GotoOptions options) implements GotoHandle {
        @Override
        public GotoState state() {
            return GotoState.FAILED;
        }

        @Override
        public String failureReason() {
            return INSTANCE.unavailableReason();
        }

        @Override
        public int leg() {
            return 1;
        }

        @Override
        public int legCount() {
            return 1;
        }

        @Override
        public long startedAtMillis() {
            return 0L;
        }

        @Override
        public void cancel() {
        }

        @Override
        public CompletableFuture<GotoState> completion() {
            return CompletableFuture.completedFuture(GotoState.FAILED);
        }
    }
}

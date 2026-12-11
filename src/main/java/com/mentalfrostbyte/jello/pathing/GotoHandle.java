package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/** One goto request (C5). A later request or {@link PathingService#stop()} cancels it. */
public interface GotoHandle {
	BlockPos goal();

	PathStatus.State state();

	/** Why it failed, null unless {@link #state()} is FAILED. */
	@Nullable String failureReason();

	/** Cancels this goto if it is still running; does nothing otherwise. */
	void cancel();

	/** Completes with ARRIVED, FAILED or CANCELLED. */
	CompletableFuture<PathStatus.State> completion();

	/** A handle that has already failed, for services that cannot path. */
	static GotoHandle failed(BlockPos goal, String reason) {
		CompletableFuture<PathStatus.State> done = CompletableFuture.completedFuture(PathStatus.State.FAILED);
		return new GotoHandle() {
			@Override
			public BlockPos goal() {
				return goal;
			}

			@Override
			public PathStatus.State state() {
				return PathStatus.State.FAILED;
			}

			@Override
			public String failureReason() {
				return reason;
			}

			@Override
			public void cancel() {
			}

			@Override
			public CompletableFuture<PathStatus.State> completion() {
				return done;
			}
		};
	}
}

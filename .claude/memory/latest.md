# Latest state (2026-12-11)

## Project
Port the Sigma Jello 5.1 hacked client (SigmaRebase, a full-source MCP 1.16.4 fork) to a client-only **Fabric mod on Minecraft 26.3**.
- Product goal: a utility client with Meteor Client's feature set in Sigma's UI, which must look **exactly** like the old client.
- Baritone and waypoints with one-click Goto.

## Decisions made with the user
- **Utility client.** Harmful or abusive modules are excluded: ServerCrasher, spam, crash exploits.
- **Feature goal = Meteor Client parity** (169 modules), built in Sigma's style. No Meteor (GPL) code is copied.
- **Baritone integration** with polished screens. Clicking a waypoint and pressing Goto must just work, so Baritone is bundled.
- **Pixel-faithful visuals.** Old GUI code is ported verbatim on a GL-compat drawing layer, with the same AWT fonts and assets, gated by screenshot diffs against the old client.
- **Maximize parallelism.** Up to 15 lanes.

## Decisions made in planning (see MIGRATION_PLAN.md §1)
- **Target 26.3, not 26.4.** Official Baritone 1.20.0 and ViaFabricPlus stop at 26.3. 26.4 is a fast-follow.
- **Port base:** SigmaRebase upstream `origin/main` `f07acc6b`. The local checkout is 724 commits behind.
- **Toolchain:**
  - Java 25, Gradle 9.8.2
  - Loom `net.fabricmc.fabric-loom` 1.19-SNAPSHOT, no mappings
  - Loader 0.20.1, Fabric API 0.169.0+26.3

## State
- **Research done:** `docs/research/01–07`.
- **Plan written:** `MIGRATION_PLAN.md`.
- **Not done yet:**
  - SigmaRemade is not a git repo yet.
  - JDK 25 is not installed (only 11, 17 and 21).
  - The upstream snapshot is not exported to `D:\Projects\SigmaRebase-upstream` (a temporary copy exists in the session scratchpad only).

## Next
Plan §13:
1. Install JDK 25.
2. Export the snapshot.
3. `git init`.
4. Launch wave-1 lanes F1–F4 + V.
5. At T+1:00, launch wave 2 (C2, W1, W2, M1–M7).

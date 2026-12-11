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
- **Toolchain (verified by build + runClient):**
  - Java 25: Temurin 25.0.5.1+2 unpacked to `%USERPROFILE%\.jdks\jdk-25.0.5.1+2`; `gradle.properties` sets `org.gradle.java.home` to it.
  - Gradle 9.8.2; Loom 1.19.7 (`net.fabricmc.fabric-loom` 1.19-SNAPSHOT), no mappings, `implementation`.
  - Loader 0.20.1, Fabric API 0.169.0+26.3.

## State
- **Git repo:** SigmaRemade is a git repo on `main`:
  - `4460d3f`: docs and plan
  - `3c497fd`: skeleton (15 per-lane mixin configs, sectioned `sigma.classtweaker`, `SigmaMod` entrypoint)
  - Verified: `gradlew build`, `genSources` and `runClient` all pass ("Sigma skeleton loaded", no mixin errors).
- **Old source, read-only:** `D:\Projects\SigmaRebase-upstream` (git archive of `f07acc6b`). The user's `D:\Projects\SigmaRebase` is untouched.
- **Phase 0 wave 1 running.** Each lane is in its own worktree off `main`; this session is the integrator.

| Lane | Session | Watch for |
|---|---|---|
| V | `local_362a41b2-0cf1-454b-a773-55387d288459` (lane-v) | Capture copy at `D:\Projects\SigmaRebase-capture` |
| F1 | `local_391b904b-c395-45de-aa6f-4e91794c7f9c` (lane-f1) | Milestone "core-api" (F3 waits on it), then "F1 done" |
| F2 | `local_c9f94200-da85-4bbd-b5fc-ee927870a0c7` (lane-f2) | Milestone "compat-signatures" (F4 waits on it), then "F2 done" |
| F3 | `local_a49c7146-0f3e-45db-8d5a-7df8feb1be3d` (lane-f3) | "facades ready", "stubs ready", "F3 done" |
| F4 | `local_3bb82ee3-a56e-4cae-b557-a6016121f5a4` (lane-f4) | "F4 done" |

## Integrator duties
- Merge a milestone into `main` when it is reported.
- Then tell the dependent lane to `git merge main`:
  - core-api → F3
  - compat-signatures → F4
  - F3 facades and F4 GuiManager → F1
- When `Client` and `ModuleRegistry` land, F1 replaces its `ModuleRegistry` stub with F3's.

## Next
1. Merge the Phase 0 milestones as they arrive.
2. At T+1:00, launch wave 2 (C2, W1, W2, M1–M7) in prep mode.
3. Tag `contracts-v1` at about T+2:30.

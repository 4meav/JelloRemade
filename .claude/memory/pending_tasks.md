# Pending tasks

## Phase 0 (wave 1, running since 2026-12-11; F1/F2/F3/F4 first cuts merged)
- [ ] V Old-client reference capture

## Phase 1 (running since contracts-v1 @ b7abff9)
- [ ] Checkpoints 05:00 / 06:30 / 08:00 / 09:30 PST: each lane reports; integrator merges and checks build + runClient
- [ ] A, B, C1, C2, D, W1, W2, V, M1–M7 (see the plan §6 lane cards)
- [ ] Integrator adds Baritone API jar, MinecraftAuth, discord-ipc to build.gradle when lanes request them

## Phase 2
- [ ] Phase 2 freeze: remove dev-only harnesses (W2 `mixin/w2dev/**` and its fabric.mod.json line; F2 CompatTestScreen if not gated) — all marked TODO(release-remove)

- [ ] Merge freeze, compatibility matrix, visual report, config migration test, release jar

## Backlog (day 2+)
- [ ] P1 leftovers
- [ ] P2 modules
- [ ] Anti-aliasing LUT calibration
- [ ] RearView, music player, minigames
- [ ] Bump to 26.4 when official Baritone ships

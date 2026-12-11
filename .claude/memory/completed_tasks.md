# Completed tasks

- 2026-12-11: research of the old client and the target platform, written to `docs/research/01–07`. Covers:
  - hooks and events
  - module inventories with tiers
  - the GUI/render subsystem and the visual-parity method
  - infrastructure and libraries
  - the MC 26.x/Fabric toolchain
  - Meteor parity and Baritone
- 2026-12-11: `MIGRATION_PLAN.md` written: 3 phases, 15 lanes, contracts, ownership rules, Baritone one-click Goto design, visual gate, risks, Definition of Done.
- 2026-12-11: Phase 0 prerequisites:
  - JDK 25 (Temurin 25.0.5.1+2, SHA-256 verified) in `~/.jdks`
  - upstream `f07acc6b` exported to `D:\Projects\SigmaRebase-upstream`
  - git repo initialized
  - Fabric 26.3 skeleton built, sources generated and `runClient`-verified on `main` (`3c497fd`)
- 2026-12-11: Phase 0 wave 1 launched: lanes V, F1, F2, F3 and F4 as separate sessions in their own worktrees.
- 2026-12-11 ~01:55: wave 2 launched (C2, W1, W2, M1–M7) in prep mode; progress-screenshot folder set up.
- 2026-12-11 01:50–02:15: merged F1 core-api, F2 compat-signatures, F3 facades, F1 Client additions, F4 GUI framework; main builds, 22/22 tests, runClient boots.
- 2026-12-11 02:10: progress board image sent to the user (`SigmaRemade-progress/0210-progress-board.png`).
- 2026-12-11 02:15–02:30: merged F1 done + CR-1 legacy names, F4 done, F2 done (startup preload), Baritone 1.20.0 bundled (CR-W1-1). F1, F2 and F4 foundation cards complete; screenshots sent to the user.

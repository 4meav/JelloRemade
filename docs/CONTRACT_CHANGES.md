# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## M7 requests (2026-12-11)
- **CR-1, C2 module API (F1 → A): legacy display names.** Add `protected void addLegacyName(String)` and
  `public List<String> getLegacyNames()` on `Module`; `ModuleManager.load` and `getModuleByName` fall back to legacy
  names, and so does `KeyManager.load`'s module lookup. Why: the plan renames modules (FastBreak→SpeedMine,
  Packet dumper→PacketLogger, FakeForge→ServerSpoof, ChatCleaner→BetterChat; other lanes: AutoSprint→Sprint,
  InvMove→GUIMove, ChestESP→StorageESP, AutoTools→AutoTool, ...). With exact-name matching (D14), a rename silently
  drops the user's module config and keybind. Workaround meanwhile: M7 keeps the old display names.
- **CR-2, C5 `PathingService` (W1):** add `boolean clearArea(BlockPos corner1, BlockPos corner2)` (Baritone
  `BuilderProcess.clearArea`); `Unavailable` returns false. Why: Excavator (P1) digs out a selected box, which
  `mine(blocks, qty)` cannot express.

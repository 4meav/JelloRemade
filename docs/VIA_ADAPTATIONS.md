# Version-aware behaviour with ViaFabricPlus (lane VIA)

What each lane should adapt when the player joins an older server through ViaFabricPlus (VFP). This is guidance
only: every item lives in its owning lane's code. Owner of this doc: lane VIA.

Sources:
- VFP 5.1.4 `ver/26.3` mixins (read on 2026-12-11).
- Upstream's ViaMCP branches: `managers/ViaManager` and the `JelloPortal.getVersion()` call sites in `SigmaRebase-upstream`.
- The VIA mixin audit (findings A1–A8 below).

"Not verified" means the claim comes from reading source and has not been tested against a running VFP.

**Minecraft 26.4.1 (Jello 6.0 beta 5):** the native version is now 26.4.1 (protocol 779; `TargetVersion.NATIVE`,
also `V26_4_1`), with `V26_3` (777) and `V26_4` (778) below it. ViaFabricPlus has no 26.4.1 release yet (5.2.0 is for
26.4 only; 5.2.1 is awaited), so on 26.4.1 `ViaCompat.targetVersion()` is always `NATIVE` and `-PwithVia` stops the
build with a message. Everything below was written against VFP 5.1.4 on 26.3: re-check it when 5.2.1 ships, and
read "26.3" as "the native version".

## The API

```java
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;

TargetVersion v = ViaCompat.targetVersion();     // NATIVE (26.4.1) without VFP or in singleplayer
if (v.olderThanOrEqualTo(TargetVersion.V1_8)) { ... }
if (v.newerThanOrEqualTo(TargetVersion.V1_9)) { ... }
ViaCompat.addListener((previous, current) -> ...); // runs on the game thread
```

- **`targetVersion()`** is cheap (cached) and safe on any thread, including netty threads during `EventReceivePacket`.
  - While connected, it is the server's effective version: VFP sets it on connect from the server's pin, auto-detect, or the global choice.
  - On the server list it is the global choice. That choice may be `isAutoDetect()`, which compares like native.
- **Never call `setTargetVersion` from a module.** It is for menus, the Jello Portal included.
- **Don't double-apply VFP's own emulation.** VFP already does a lot for old versions (see "What VFP already does" at the end). A module that re-implements one of those behaviours applies it twice.
- **Cache derived flags carefully.** Modules may cache them, for example in `onEnable`. Re-check them in `EventLoadWorld` or through a listener, because the version changes on every server switch.

## M1: Combat

- **KillAura and AutoClicker: CPS versus cooldown.**
  - On ≤1.8, VFP's `v1_8/MixinPlayer` makes `getAttackStrengthScale` return 1, so the "Cooldown" and "1.9+ Cooldown" gates already pass every tick. CPS is what limits hits there. Nothing needs to change.
  - On ≥1.9 with Cooldown off, hits above about 1.6 per second do reduced damage. Suggestion: show a hint, or default "Cooldown" on when `newerThanOrEqualTo(V1_9)`. NewAura's old "1.9" click mode did exactly this.
- **Swing and attack order (A3).** It applies to `killaura/AttackRunnable.attackEntity`, D's `EntityUtil.swing` and M7's `Nuker.swing`.
  - 26.3 (native): `gameMode.attack`, then `player.swing(...)` (animation only), then `ServerboundPunchPacket`. That is what the code does now.
  - 1.9 to 26.2: VFP's `v26_2/MixinLivingEntity` sends a SWING packet from every `LocalPlayer.swing`. Via also turns a punch packet into a swing. So send one or the other: `swing()` when animating, or the punch packet for "No swing". Sending both swings twice per hit.
  - ≤1.8: the swing must come before the attack, the way 1.8 sent its swing before the use-entity packet. Order it as swing (or punch), then `gameMode.attack`. VFP fixes the order only inside vanilla `startAttack`. Upstream's 1.8 branch of `EntityUtil.swing` did this.
  - Alternative: attack through vanilla `startAttack` (`MinecraftInvoker`) so that VFP handles all of it.
- **Hit range and hitbox.** On ≤1.8, VFP grows `Entity.getPickRadius()` to 0.1. Sigma's own rays (`EntityUtil.rayTraceFromPlayer`, the aura's target checks) should inflate target boxes by `entity.getPickRadius()` instead of a constant. They then match the server on every version.
- **Autoblock (not verified).** On ≤1.8, blocking is right-click with a sword. KillAura blocks with items that have `blocks_attacks`. Check with VFP running whether its 1.8 item translation gives swords a usable block action. If it doesn't, autoblock does nothing on 1.8.
- **Criticals.** On ≥1.9 a critical also needs attack strength above 0.9 and no sprint. On ≤1.8 sprinting crits are fine. With Packet or NoGround on ≤1.8, see A5 (idle packet).
- **WTap and Keep sprint.** On ≤1.21.4 VFP drives sprinting in `aiStep` itself (A1). Check that WTap's sprint reset still lands there.

## M2: Movement

- **Sprint (omni), NoSlow sprint and `EventSprint` (A1).** These have no effect on servers ≤1.21.7, and omni-sprint has none on ≤1.21.4. Lane A has to fix the hook; until then these settings do nothing on older servers.
- **Step (A2).** `EventStep` never fires on ≤1.20.5, because VFP replaces `Entity.collide`. Step modes that rely on the event fall back to vanilla stepping there. 1.8 also steps only 0.5 blocks, which VFP emulates; a 1-block NCP step needs the usual 0.42/0.75 packets.
- **Restore upstream's 1.8 branches**, which the module lanes dropped while porting. Use `ViaCompat` instead of `JelloPortal`:
  - `phase/VanillaPhase`: the offset is 0.0625 on 1.8 and 1.0E-6 otherwise.
  - `fly/VanillaFly` and `fly/VClipFly`: the non-1.8 branches.
  - `fly/CubecraftFly` and `Cubecraft2Fly`: their 1.8 checks.
  - `speed/HypixelSpeed`: the 1.8 ground-hop tweak (`var2 == 3 && |y| < 0.1`).
  - `FastLadder`: newer-than-or-equal 1.9 or singleplayer. On ≤1.8 the ladder box is thinner, and VFP emulates that.
- **BlockFly and Scaffold.**
  - On ≤1.8 there is no offhand: VFP cancels offhand `useItemOn`. Place from the main hand.
  - Count swings as above: on ≤26.2 do not add a punch packet after `swing()`.
  - On ≤1.8 VFP emulates the 1.8 sneak height and eye height (1.8 and 1.54), so edge maths based on the player's bounding box stays correct. Don't hard-code 1.5.
  - "FakeInv" on ≤1.11.1: see M3.
- **Speed and Strafe.** Base speeds are the same on 1.8 and 26.3. VFP emulates 1.8 friction details itself (the velocity cutoff is 0.005, not 0.003, on ≤1.8). Don't add a water-movement emulation: upstream's ViaManager did that for <1.13, and VFP 5.1.4 handles liquid movement up to 1.15.2.
- **NoFall and ground spoofing (A5).** On ≤1.8, spoofing `onGround` in `EventMotion` while standing still can drop that tick's flying packet. Lane A has the fix.
- **Sneak and Blink (A4).**
  - VFP sends its own sneak packets on ≤1.21.5, outside `Connection.send`, and they also go out when the real key changes.
  - Blink cannot hold the packets VFP sends that way:
    - swings on ≤26.2
    - sneak packets on ≤1.21.5
    - open-inventory on ≤1.11.1
    - the teleport confirm on 1.21.2
    - move packets on ≤r1.5.2
  - What to do: say so in Blink's description, or skip swinging while Blink is active.
- **Diagonal input (A7).** On ≤1.21.4, VFP keeps diagonals unnormalised. Movement that writes `EventMoveInput` gets about 29% slower on diagonals there until lane A changes the hook.
- **Version-gate these modules:**
  - ElytraFly and ChestSwap's elytra mode need ≥1.9.
  - BoatFly: VFP changes 1.8 boat handling.
  - Jesus: liquid physics differ up to 1.15.2. Re-check the bounce values there.

## M3: Player and inventory

- **"FakeInv" and inventory without a screen, on ≤1.11.1.**
  - Servers from before 1.12 expect a client "open inventory" command before inventory clicks. NCP flagged clicks without it. 26.3 has no such packet; VFP sends it only when the vanilla inventory key opens the screen.
  - Affected: AutoArmor, InvManager, AutoTools, AutoSoup, NoFall's bucket mode and BlockFly. Upstream checked `olderThanOrEqualTo(v1_11_1)` in AutoMLG, AutoSoup, AutoTools and BlockFly.
  - Options: open `InventoryScreen` for the clicks on ≤1.11.1, or warn that FakeInv can flag there.
  - A `ViaCompat.sendOpenInventory()` (through VFP's Via connection) is possible if a lane needs it; ask lane VIA.
- **Click pacing (A4).** On ≤1.21.4, VFP sends container clicks itself, so `PlayerStateTracker` never sees them. ChestStealer, AutoArmor, AutoTools and AutoReplenish then click with no delay. Lane D or the module should reset the tracker in `InvManagerUtil.clickSlot`.
- **Offhand.**
  - Offhand, AutoTotem's offhand slot and offhand gapples do nothing on ≤1.8: the slot doesn't exist and VFP blocks offhand use. Hide or disable them there.
  - Totems exist from 1.11, so AutoTotem needs ≥1.11.
- **Clicked-item validation.** Upstream's `InvManagerUtil` sent the clicked stack differently for >1.12. VFP's `v1_21_4/MixinMultiPlayerGameMode` now rebuilds old click packets itself, so don't port that branch.
- **MiddleClickExtra (A6).** On ≤1.21.2 the middle-click event may not fire, because VFP's own pick-block handling runs first.

## M4: World render

Nothing required. Blocks and entities arrive already translated to 26.3 ids. Missing blocks (1.8 has no shulkers, barrels, copper or deepslate) simply never match.
- NewChunks: liquid-flow and chunk heuristics were tuned on 1.12+ servers. Check them on ≤1.12.2 before trusting them.
- Trajectories: 1.8 projectile physics are the ones 26.3 simulates. Nothing to do.

## M5: Camera and visuals

- **OldHitting.**
  - Upstream forced the 1.8 block-hit animation when the target was 1.8 (`|| version.equalTo(v1_8)`). Keep that, with `targetVersion().olderThanOrEqualTo(V1_8)`.
  - Upstream's ViaManager also hid other players' offhand shields on 1.8, the way Via emulates sword blocking, and drew them sword-blocking. Check whether VFP's visual settings already do this before porting it (not verified).
- Everything else (Freecam, Zoom, NoRender, Fullbright) is client-side only.

## M6: HUD

- Optional: show the target version (for example "1.8.x") in Info HUD or the watermark while it is not native. Listen through `ViaCompat.addListener`.
- `b1_7/MixinHud`: VFP hides HUD parts on beta-era servers. ActiveMods and TabGUI positions are not affected.

## M7: World and misc

- **Nuker:** follow the swing rule from M1.
- **ServerSpoof (FakeForge), not verified.** The Forge handshake marker depends on the version: `\0FML\0` for ≤1.12.2, then FML2 and FML3, and a different scheme for newer NeoForge. The brand channel was `MC|Brand` before 1.13, but Via renames it. Pick the marker from `targetVersion()`, and check it against the Forge sources.
- **PacketLogger:** it logs the 26.3 packets before Via translates them. Say that in its output when the target version isn't native. Packets VFP sends itself (A4) never show up.
- **Disabler (P2):** most modes target 1.8-era anticheats. Gate each mode on the version it was written for.
- **SpeedMine:** packet modes were tuned on 1.8/1.12 servers; check them per version. VFP keeps digging through pause on ≤26.2.
- **AutoReconnect:** nothing to do. Reconnect reuses the same `ServerData`, so VFP's pin for that server still applies.

## Lane D: shared utils

- `EntityUtil.swing`: follow the swing rule from M1. Upstream had a 1.8 branch for it.
- `InvManagerUtil.clickSlot`: reset `PlayerStateTracker` (A4).
- `RotationService`: clamp pitch to ±90 before it goes into `EventMotion`. On ≤1.21, VFP removes vanilla's pitch clamp, and anticheats flag pitch outside that range.

## W1: Pathing

Baritone simulates 26.3 movement. VFP makes the client move like the old version, so most paths stay valid.
- On ≤1.8, ladders and vines have thinner hitboxes and the step is 0.5. Expect more replans around them.
- There is no swimming or crawling on <1.13.
- Pause Baritone's sprinting assumptions on ≤1.21.4 if paths overshoot (A1).
- Not verified in game.

## C1/C2: Menus

- The Jello main menu showed the supported range ("Jello for Sigma 5.1 - 1.8 to 1.16.4"). With VFP present, show `availableVersions()` from the oldest to native; without it, show 26.3 only.
- The Jello Portal (version slider) is lane VIA's, added by `mixin.via.JoinMultiplayerScreenMixin`. It is shown in Jello mode only.
- Jello Multiplayer has its own Jello Portal (`multiplayer/VersionPicker`), in Jello and Jello Legit, only while VFP is present:
  - "Jello Portal" and a box in the sort dropdown's style in the header, left of "Add +". The label goes when there's no room.
  - Its list is Auto-detect, then the releases from 26.3 down to 1.7.2, newest first (`PortalLayout.sliderVersions` reversed). It opens on the current version; the wheel scrolls it; Escape or a click outside closes it.
  - Picking calls `ViaCompat.setTargetVersion`, as VFP's own version screen does. A version pinned to a server in VFP's server settings still wins on connect.
  - The side panel's ON JOIN says "Version: …": the server's pin ("set for this server in ViaFabricPlus"), the global choice, or "found when you join" for auto-detect.
- **Jello Legit, servers that ban VFP.** `server-rules.json` (revision 3) gives a server `versionMods`: what its rules say about multi-version mods. PvP Legacy bans them by name. With VFP loaded, in Jello Legit (`network.ViaJoinWarning`):
  - Jello Multiplayer marks such a server: a red "Bans ViaFabricPlus" pill on its card and a red line in ON JOIN.
  - Every join to it waits for a Legit card: "<name> bans ViaFabricPlus", "Join anyway" or "Cancel". It is checked at the head of `ConnectScreen.startConnecting` (`mixin.via.ConnectScreenViaMixin`), so the server list, direct connect, Orbit invites, quick play and AutoReconnect all go through it. Transfers are not stopped.
  - "Join anyway" holds for that host until the game restarts. Cancel, or letting the card time out, does nothing.
  - The selected version doesn't matter: the rules ban having the mod. Jello mode is not warned, like every other server-rules notice.

## Lane A: hook fixes from the VIA mixin audit

From reading VFP 5.1.4's sources. Neither mod crashes the other; these findings are behavioural.

| # | Sigma hook | VFP mixin | Affects | Suggested fix |
|---|---|---|---|---|
| A1 | `LocalPlayerMixin` `@ModifyReturnValue` `canStartSprinting` / `shouldStopRunSprinting`; `ClientInputMixin` `hasForwardImpulse` | `v1_21_9/movement/MixinLocalPlayer` cancellable HEAD `setReturnValue` (≤1.21.7); `v1_21_4` redirects sprint in `aiStep` and wraps `hasForwardImpulse` (≤1.21.4) | `EventSprint` cancel, NoSlow sprint, omni-sprint | Enforce the sprint block after VFP: inject before `AbstractClientPlayer.aiStep()` in `LocalPlayer.aiStep` and `setSprinting(false)` when `EventSprint` is cancelled; omni: wrap VFP's result (`@WrapOperation` on the `hasForwardImpulse` call sites) |
| A2 | `EntityMixin` `@ModifyExpressionValue` `Vec3.subtract` in `collide` (`EventStep`) | `v1_20_5/movement/MixinEntity` cancellable HEAD replaces `collide` (≤1.20.5) | Step | Detect the step in a `@WrapMethod` on `collide` (local player only), which wraps VFP's replacement too |
| A3 | (module code) attack helpers send punch after `swing()` | `v26_2/MixinLivingEntity` HEAD `swing` sends SWING (≤26.2); `v1_8/MixinMinecraft` swing-before-attack only in `startAttack` | KillAura, EntityUtil, Nuker | Version-gated order and one swing (see M1) |
| A4 | `ConnectionMixin` `send` HEAD (`EventSendPacket`) | VFP sends some packets through Via directly (`PacketWrapper.scheduleSendToServer`, the `v1_21_5` `send` redirect in `sendChanges`, `v1_21_4` container clicks) | Blink, Sneak, PacketLogger, `PlayerStateTracker` | Document; reset trackers from `handleContainerInput` TAIL instead of the packet |
| A5 | `LocalPlayerMixin` `sigma$motionOnGround` (onGround in `sendPosition`) | `v1_8/movement/MixinLocalPlayer` `@Redirect` `lastOnGround` read, ordinal 0 (≤1.8) | NoFall and ground spoofing on 1.8 | `@ModifyExpressionValue` on that read returning `!event.isOnGround()` on ≤1.8 (chains with VFP's redirect) |
| A6 | `MinecraftMixin` `sigma$clickMiddle` cancellable HEAD `pickBlockOrEntity` | `v1_21_2/MixinMinecraft` cancellable HEAD on the same method (≤1.21.2) | `EventClick(MID)` | Fire from a `@WrapWithCondition` on the `pickBlockOrEntity()` call in `handleKeybinds` |
| A7 | `EventMoveInput` write-back normalises diagonals; `EventJump` y | `v1_21_4/MixinKeyboardInput` keeps diagonals at √2; `v1_21/MixinLivingEntity` redirects the jump `Math.max` | Movement modules on ≤1.21.4 / ≤1.21 | Skip normalising when `targetVersion() ≤ 1.21.4`; apply `EventJump` y after VFP's value |
| A8 | — | `v1_20_5/MixinMultiPlayerGameMode` sends a PosRot with the camera rotation before every `useItem` (1.17–1.20.5) | Silent rotations (KillAura autoblock, BlockFly) | Rewrite it in `EventSendPacket` with `RotationService`'s rotation |

Lane A status (2026-12-11). The version checks are in `jello.hooks.ViaGates`, unit-tested with fake versions (`ViaGatesTest`). Native, auto-detect and singleplayer never match, so the native path is unchanged; in-world checks of sprint, step and jump pass natively, with and without ViaFabricPlus loaded, and the mixin audit is clean with it.
- **A1 done, not behaviour-tested on an old server.** On ≤1.21.9 a cancelled `EventSprint` sets sprinting off before `super.aiStep()` in `LocalPlayer.aiStep` (not while swimming, like vanilla's run-sprint check). The omni-sprint part is M2's (`mixin.movement.ClientInputMixin`, `hasForwardImpulse` return): on ≤1.21.4 VFP's `easierUnderwaterSprinting` (`@WrapOperation` on the `hasForwardImpulse()` calls in `aiStep`) returns its own `isWalking1_21_4()` without calling the original, so omni-sprint is bypassed there and needs M2's own wrap of those calls.
- **A2 done, not behaviour-tested on an old server.** On ≤1.20.5 a `@WrapMethod` on `collide` (around VFP's replacement) compares the result with the plain collision and fires `EventStep` with the same height and non-step vector as the native site; it stays quiet when the native site already fired.
- **A5 done, not behaviour-tested on an old server.** On ≤1.8 the redirected `lastOnGround` read compares against `EventMotion`'s onGround. VFP skips 1.3.1–1.4.1 in its range; this check includes them (`TargetVersion` has no constants for those).
- **A6 done, tested natively** (one middle click, one `EventClick(MID)`): fired from the `pickBlockOrEntity()` call in `handleKeybinds`.
- **A7 done, not behaviour-tested on an old server.** On ≤1.21.4 the `EventMoveInput` write-back keeps the diagonal at √2. On ≤1.21 a `@ModifyExpressionValue` on the jump's `Math.max` (chained onto VFP's redirect) lets a y a listener changed take part again (`max(VFP's value, y)`); an unchanged y keeps VFP's value.
- **A3, A4, A8:** module, tracker and `RotationService` changes, not lane A hooks.
- **Jello Legit:** the fixes that carry a module's movement change through VFP's emulation stand down (`ViaGates.legit()`, passed into each check): A1's sprint stop, A2's `EventStep` under VFP, A5's ground state for the idle packet, A7's jump y, and M2's Sprint "Omni" start (`LocalPlayerOmniSprintMixin`). An older server then gets VFP's own emulation of its version, untouched. A7's √2 diagonal stays: it matches the old version's input, not anything a module asked for. `ViaGatesTest` covers each with Legit on. The `MovementVersions` checks used inside modules (BlockFly, BoatFly, ElytraFly, FastLadder, VanillaFly, VanillaPhase) are version facts and need no Legit check: none of those modules is in Jello Legit, and Legit's server rules already lock what a server bans.

Checked and fine:
- **Packet events:** `EventReceivePacket` and `EventSendPacket` see native 26.3 packets. Via's codecs sit below Minecraft's in the pipeline, and VFP has no mixin on `channelRead0` or `send`.
- **No crashes:** no `@Redirect` or `@Overwrite` from VFP collides with a Sigma injection, so `defaultRequire 1` is safe.
- **Shared methods that chain:** `maybeBackOffFromEdge` and `modifyInput` (both are wrapper chains), and the `JoinMultiplayerScreen` additions (the Jello Portal steps around VFP's button).

## What VFP already does (don't re-implement)

- **≤1.8:**
  - no attack or swap cooldown;
  - pick radius 0.1;
  - sneak height 1.8 and eye height 1.54;
  - swing before attack in `startAttack`;
  - 1.8 miss-time;
  - no entity pushing;
  - offhand use blocked;
  - the idle flying packet;
  - 1.8 boats.
- **≤1.11.1:** open-inventory command when the inventory key opens the screen.
- **≤1.12.2:** old look-vector maths, and liquid light dampening.
- **≤1.13.2 and ≤1.15.2:** old pose rules (≤1.13.2) and liquid movement (≤1.15.2).
- **≤1.21:** pitch is not clamped.
- **≤1.21.4:** old sprint, sneak and diagonal input rules.
- **≤26.2:** swing packets from `swing()`, and 26.2 interpolation.
- **Per-server version:** pins set in VFP's add/edit-server screen, applied on connect.
- **Auto-detect.**
- **Singleplayer:** always native.

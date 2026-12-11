# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

## Lane C2 requests (2026-12-11)
- **Build (integrator): add MinecraftAuth for the alt manager (P1).** `net.raphimc:MinecraftAuth:5.0.2` (LGPL-3.0, used as an unmodified library), bundled with `include`, plus its runtime dependencies `net.lenni0451.commons:httpclient:1.9.2` and `net.lenni0451.commons:gson:1.9.2` (gson itself comes with Minecraft). Repositories: Maven Central and `https://maven.lenni0451.net/everything`. Why: Microsoft no longer accepts the password login upstream used (OpenAuth), so alts use the device-code flow ("Device code" / "Web login"). Only `managers/util/account/microsoft/MicrosoftLogin.java` imports it; the stub there fails with a message until the dependency lands (the real adapter is drafted in commit 512f3b6).
- **C11 (lane A): `SessionAccess.swap(net.minecraft.client.User)`.** C2 calls it on the render thread (`Minecraft.executeBlocking`) from `AccountManager.login`, after building the `User` off-thread. Any FQCN works; C2 swaps the `swapSession` stub in `AccountManager` when it is on main.
- **Ownership (F4 notes left these to C2):** `jello/gui/base/elements/impl/FloatingBubble.java` (needs `MainMenuScreen`), `jello/gui/base/elements/impl/altmanager/**` (Account, AccountUI, Ban, Head, Info; `UIClientPlayerEntity` is dropped), and `jello/managers/util/account/**` (Account, Ban, BanListener, MicrosoftLogin, sorting) with `AccountManager`.
- **Dependency, not a change:** the Classic ClickGUI screens (`ClassicClickGui`, `CategoryHolder`, `ModuleSettingGroup`, `panel/*`, `buttons/Class4345`) wait in `prep/c2/` until C1's `gui/impl/classic/clickgui/buttons/Textbox.java` is on main.
- **Agreed with M7:** the DisconnectedScreen "Reconnect" button calls `AutoReconnect.showReconnectButton()`, `canReconnect()`, `getReconnectButtonLabel()` and `reconnect(DisconnectedScreen)` once M7's module is on main. C2 then deletes its temporary `mixin.menus.ConnectScreenMixin` in the same commit, so only M7's `mixin.misc.ConnectScreenMixin` records the server.

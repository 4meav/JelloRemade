# Event dispatch sites (lane A)

The hooks live in `com.mentalfrostbyte.mixin.core`, registered in `sigma.core.mixins.json`. Every injection is required
(`defaultRequire 1`). Start the client with `-Dsigma.mixin.audit=true` (for example through `JAVA_TOOL_OPTIONS`) to load
every target once the client has started, so a stale injection fails at startup.

Unless the row says otherwise, events fire on the **render (main) thread**.

| Event | Site (26.3) | Cancel | Notes |
|---|---|---|---|
| `EventUpdate` | `LocalPlayer.tick` HEAD | skips the tick and that tick's `sendChanges` | |
| `EventMotion` | `LocalPlayer.sendPosition`: pre at HEAD, post at RETURN (same object, `postUpdate()`) | pre: no sprint/move packet, no post | x/y/z/yaw/pitch/onGround/horizontalCollision replace every read in the method, so they go into the packet and into `xLast`.. `lastHorizontalCollision`. `getRunnableList()` runs before post. |
| `EventMove` | `LocalPlayer.move(MoverType, Vec3)` wrap | skips the move | A changed vector replaces the argument. If the argument was the player's own delta movement, `setDeltaMovement` is set to it too. |
| `EventJump` | `LivingEntity.jumpFromGround`, local player only | ignored | x/z replace the motion the jump starts from, y takes part in `max(jumpPower, y)`, and yaw sets the sprint-boost direction. |
| `EventStep` | `Entity.collide`, local player only, when vanilla is about to take a step-up result | returns the non-step collided move (with any `setX/Y/Z` applied) | `getHeight()` is the actual rise. It fires only for steps that happen; the old hook also fired for steps it computed but did not take. |
| `EventSafeWalk` | `Player.maybeBackOffFromEdge`, local player only: pre (`onEdge=true`) on entry, post (`onEdge=false`) on every exit | n/a | Post runs before `collide`, so a step height set there applies to this move. `SAFE` forces the back-off, bypassing the flying, upward-motion, mover-type, sneak and on-ground checks. |
| `EventBlockCollision` | `BlockCollisions.computeNext`, each block shape looked up for the local player | n/a | **Main thread** (the player's own collision queries; other entities and the server never fire it). Covers every axis and edge or pose checks. `getBlockPos()` is vanilla's mutable cursor: copy it to keep it. |
| `EventMoveButton`, `EventMoveInput` | `LocalPlayer.aiStep`, after `input.tick()`, before `EventSlowDown` | n/a | Impulses use the old units (-1..1 per axis). Changes are written back into `input.keyPresses` (jump, sneak, directions) and `moveVector` (normalized only when longer than 1) (CR-M2-3). A changed `sneakFactor` replaces the sneaking-speed attribute in `modifyInput`. |
| `EventMoveFlying` | `Entity.moveRelative`, local player only | skips the acceleration | strafe/forward are the input's x/z, friction the speed, yaw the direction the input turns with. |
| `EventMoveRideable` | `Entity.move` of the entity the local player rides, client copy only | skips the move | x/y/z replace the movement. The integrated server's copy of the vehicle never fires (the old id check did). |
| `EventKeepSprint` | the `causeExtraKnockback` call in `Player.attack`, local player, after a hit lands | skips the knockback block | `greater` starts as "this hit knocks back"; `greater = false` also skips it (target knockback, own x0.6 slowdown, sprint stop). Only hits the client registers fire it: other players, vehicles, item frames, crystals (mobs never did, in 1.16 either). Spear and other piercing attacks don't fire it. |
| `EventPushBlock` | `LocalPlayer.moveTowardsClosestSpace` HEAD | skips the push | |
| `EventUpdatePlayerActionState` | `LocalPlayer.applyInput` HEAD | n/a | |
| `EventSlowDown` | `LocalPlayer.aiStep`, after `input.tick()`, only while using an item and not riding | input multiplier 1.0 and no item-use sprint block (CR-M2-4) | `slowDown` replaces `itemUseSpeedMultiplier()` in `modifyInput`. |
| `EventSprint` | `LocalPlayer.aiStep`, after `input.tick()` | cannot start sprinting, and a running sprint stops | |
| `EventReceivePacket` | `Connection.channelRead0`, client side (the read path only) | drops the packet | **Netty thread**. `setPacket` replaces the packet. A bundle fires as a whole, then once per sub-packet; dropped or replaced sub-packets rebuild the bundle. Packets replayed later through `Packet#handle` (DelayAntiKB) do not fire again. |
| `EventSendPacket` | `Connection.send(Packet, listener, flush)` HEAD, client side | drops the packet | Whichever thread sends (main thread for gameplay packets). `PacketSender.sendNoEventPacket` bypasses it (CR-M2-2). |
| `EventRunLoop` | `Minecraft.runTick` HEAD | n/a | every frame |
| `EventLoadWorld` | `Minecraft.setLevel` TAIL | n/a | join and dimension change |
| `EventUseItem` / `EventPlace` | `Minecraft.handleKeybinds`, before the first `isUsingItem()` | n/a | `useItem` replaces "use key held" for the rest of `handleKeybinds`. `EventPlace` fires only while no item is in use. |
| `EventStopUseItem` | `MultiPlayerGameMode.releaseUsingItem` call in `handleKeybinds` | keeps using the item | |
| `EventClick` | HEAD of `startAttack` (LEFT), `startUseItem` (RIGHT); MID at the `pickBlockOrEntity()` call in `handleKeybinds` | aborts the click | MID moved off `pickBlockOrEntity` HEAD, where ViaFabricPlus returns first on 1.21.2 and older (VIA A6). |
| `EventRayTraceResult` | around `MultiPlayerGameMode.attack` in `startAttack` | pre: no attack, swing or packet | Post is the same object after `unhover()`. |
| `EventRender2D` | `GameRenderer.extract`, before `extractCamera` (world frames only) | n/a | Before camera/entity interpolation, as before. |
| `EventRender3D` | Fabric `LevelRenderEvents.END_MAIN` (end of the main level pass, before the hand) in `jello.hooks.CoreHooks` | n/a | Skipped when `Client.dontRenderHand` is set or there is no player. `CoreHooks.levelContext()` gives the pass's context during the call. Lane B adds the GL 1.x world-mode frame around it; until then the compat layer drops the draws. |
| `EventRender2DCustom` | Fabric HUD element before `VanillaHudElements.CROSSHAIR`, inside a Sigma HUD frame | n/a | Only when it has listeners. Draws above all camera overlays (vanilla merged vignette and pumpkin into one element). |
| `EventRenderNameTag` | `EntityRenderer.extractNameTags`, on the `shouldShowName` result, for any entity vanilla would label | hides the tag | Render thread, during render-state extraction. |
| `EventRenderBlocks` | `Block.shouldRenderFace` HEAD (reached by vanilla's `ModelBlockRenderer` and by Fabric API's Indigo, CR-M4-1); with Sodium, `AbstractBlockRenderContext.shouldDrawSide` HEAD (`sigma.compat.mixins.json`, applied only when Sodium is loaded) | hides the face | `setShouldRenderSide(true)` forces the face. **Chunk-build worker threads**: listeners must be thread-safe. Only faces with a cull face are asked, in both paths. |
| `EventRenderChat` | `ChatComponent` layout (drawing and click/hover detection) | n/a | `yOffset` in GUI pixels, negative is up. Fires once per layout pass, not per line; clicks follow the moved chat. |
| `EventRenderFire` | `ScreenEffectRenderer.submit` HEAD (per frame), and `submitFire` with `fireHeight` 0.9 | first: hides the in-wall, water and fire overlays (the totem animation stays) | Second: `fireHeight` becomes the fire quads' alpha. |
| `EventRenderShulker` | `Gui.extractRenderState`, right after a vanilla `AbstractContainerScreen` draws (tooltip included) | n/a | Inside `SigmaFrame.begin(graphics, false)` / `end()`. |
| `EventRenderCapeLayer` | `AvatarRenderer.extractCapeState` HEAD (render-state extraction) | n/a | `factor1` replaces the swing multiplier 100 (both leans), `factor2` the sideways clamp ±20. |
| `EventGetLocationSkin` | `AbstractClientPlayer.getSkin` return | default skin and model for that UUID | Tab-list heads read `PlayerInfo` directly and keep the real skin, as before. |
| `EventReplaceText` | `StringDecomposer.iterateFormatted(String, int, Style, Style, sink)` HEAD, every drawn or measured string | n/a | Any thread. Each distinct string is replaced once per frame (`TextReplacer` cache). Not for `StringSplitter`'s line-break/width-limit finders or offset calls: a longer replacement there could index past the original (a 1.16 crash), so wrapping uses the original text. 26.3 bakes chat lines when a message arrives, so chat shows the replacement in force at that moment. |
| `EventRenderEntity` | `LivingEntityRenderer`: PRE when the rotations are extracted, MID/POST in `submit` | PRE: the entity (and its name tag) is not drawn | PRE: yawOffset = body yaw, headYaw, yaw = head yaw relative to the body, pitch; yawOffset/yaw/pitch are written back. It fires per extraction (the camera player is extracted twice a frame). `setRenderLayers(false)` drops armor, held items, cape... MID once the body pose is set; POST after model and layers. Render thread. |
| `EventGetFovModifier` | `AbstractClientPlayer.getFieldOfViewModifier` return | n/a | `fovModifier` replaces the value (speed, flying, bow, spyglass). |
| `EventRenderGUI` | around `Hud.displayScoreboardSidebar`, only with an objective shown (CR-M6-2) | pre: skips the sidebar | `getGraphics()` is the HUD extractor. |
| `EventKeyPress` | `KeyboardHandler.keyPress` HEAD (no screen; TAB in chat) and `MouseHandler.onButton` HEAD (no screen) | swallows the input | Old GLFW key and button codes (`KeyManager.toGlfwKey`). Keybinds toggle on press only. |
| `EventMouseHover` | key or mouse release, no screen | mouse: swallows the release | Old key-release event, misnamed. |
| `EventMouse` | `MouseHandler.onScroll` HEAD, unless a Sigma screen is open | swallows the scroll | |

Texture cleanup: `Client.releaseTextures()` runs at `GameRenderer.render` TAIL.

Crosshair pick: while `RotationService.isPickOverride()` is set, `LocalPlayer.pick` aims the block and entity pick along `RotationService.getYaw()/getPitch()` (KillAura "Raytrace"). After the pick in `Minecraft.tick`, `RotationService.resetToPlayer` clears the override. `RotationService.onRotationSent` runs after each `EventMotion` send.

Key binds: `KeyManager.press` toggles modules and opens screen binds through `GuiManager.openScreenByName`. A press that opens a screen is consumed, so the new screen never sees it (keyboard and mouse). A fresh config binds Right Shift to "Click GUI" and B to "Baritone Hub" (W2-3). A config from before the Hub (no Hub entry) gets B too, unless B is taken; an unbound Hub is saved as an explicit unbound entry so it stays unbound.

`GameTimer`: `Minecraft.getTickTargetMillis` (the tick length `DeltaTracker.Timer` divides by) is divided by `GameTimer.getSpeed()`. The vanilla value already follows the server's `TickRateManager`.

Mining from a module (`jello.hooks.BreakHold`): `Minecraft.continueAttack` calls `gameMode.stopDestroyBlock()` whenever the attack key is up. On the first such tick of a break that sends ABORT_DESTROY_BLOCK, zeroes the progress and clears `isDestroying()`, so a module that restarts while `!isDestroying()` never finishes a block. `BreakHold.add(() -> isEnabled() && breaking)` skips that call while the supplier is true; the module can then drive `gameMode.startDestroyBlock`/`continueDestroyBlock` (block-prediction sequence numbers) instead of its own dig packets. M7's Nuker-only wrap of the same call still applies.

ViaFabricPlus (docs/VIA_ADAPTATIONS.md, lane A rows A1, A2, A5, A6, A7): done; the version checks live in `jello.hooks.ViaGates` (unit-tested with fake versions) and never match natively. A1 stops a blocked sprint before `super.aiStep()` when VFP overrides the sprint checks (≤1.21.9); A2 detects the step around VFP's `collide` replacement (≤1.20.5); A5 compares VFP's idle-packet read against `EventMotion` (≤1.8); A6 fires `EventClick(MID)` at the `pickBlockOrEntity()` call; A7 keeps the diagonal (≤1.21.4) and lets a changed `EventJump` y take part after VFP's jump redirect (≤1.21). A1, A2, A5 and A7 are not behaviour-tested on an old server.

Session swap (C11): `com.mentalfrostbyte.jello.hooks.SessionAccess.swap(User)` switches the game to another account. Call it on the render thread (`Minecraft.getInstance().executeBlocking(() -> SessionAccess.swap(user))`), while disconnected. It replaces `Minecraft.user` and rebuilds what the game built from the old session at startup: the profile and user-properties fetches, the user API service, chat-signing profile keys, telemetry, the chat-report context, the friends service and social manager, and the Realms client and data fetcher. A user with a blank access token gets the offline services.

Lifecycle (01 H01-H08): start and shutdown are `SigmaMod`'s `CLIENT_STARTED` and `CLIENT_STOPPING`. The per-frame input drain (H02), the screen replacement (H04) and the resize rebuild (H08) belong to the GUI lane's `SigmaScreenHost` and `mixin.gui.GuiMixin`; `GuiManager.endTick()` stays empty. Not fired, with no subscribers: `LivingDeathEvent`, `EventSaveChunk`. `EventHandAnimation` is left unfired: its only user, OldHitting, hooks the hand renderer itself (M5, `mixin/visuals`).

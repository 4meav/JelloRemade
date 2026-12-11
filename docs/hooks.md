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
| `EventPushBlock` | `LocalPlayer.moveTowardsClosestSpace` HEAD | skips the push | |
| `EventUpdatePlayerActionState` | `LocalPlayer.applyInput` HEAD | n/a | |
| `EventSlowDown` | `LocalPlayer.aiStep`, after `input.tick()`, only while using an item and not riding | input multiplier 1.0 and no item-use sprint block (CR-M2-4) | `slowDown` replaces `itemUseSpeedMultiplier()` in `modifyInput`. |
| `EventSprint` | `LocalPlayer.aiStep`, after `input.tick()` | cannot start sprinting, and a running sprint stops | |
| `EventReceivePacket` | `Connection.channelRead0`, client side; bundle sub-packets in `ClientPacketListener.handleBundlePacket` | drops the packet | **Netty thread** for top-level packets, **main thread** for bundle sub-packets. `setPacket` replaces the packet. |
| `EventSendPacket` | `Connection.send(Packet, listener, flush)` HEAD, client side | drops the packet | Whichever thread sends (main thread for gameplay packets). `PacketSender.sendNoEventPacket` bypasses it (CR-M2-2). |
| `EventRunLoop` | `Minecraft.runTick` HEAD | n/a | every frame |
| `EventLoadWorld` | `Minecraft.setLevel` TAIL | n/a | join and dimension change |
| `EventUseItem` / `EventPlace` | `Minecraft.handleKeybinds`, before the first `isUsingItem()` | n/a | `useItem` replaces "use key held" for the rest of `handleKeybinds`. `EventPlace` fires only while no item is in use. |
| `EventStopUseItem` | `MultiPlayerGameMode.releaseUsingItem` call in `handleKeybinds` | keeps using the item | |
| `EventClick` | HEAD of `startAttack` (LEFT), `startUseItem` (RIGHT), `pickBlockOrEntity` (MID) | aborts the click | |
| `EventRayTraceResult` | around `MultiPlayerGameMode.attack` in `startAttack` | pre: no attack, swing or packet | Post is the same object after `unhover()`. |
| `EventRender2D` | `GameRenderer.extract`, before `extractCamera` (world frames only) | n/a | Before camera/entity interpolation, as before. |
| `EventRenderGUI` | around `Hud.displayScoreboardSidebar`, only with an objective shown (CR-M6-2) | pre: skips the sidebar | `getGraphics()` is the HUD extractor. |
| `EventKeyPress` | `KeyboardHandler.keyPress` HEAD (no screen; TAB in chat) and `MouseHandler.onButton` HEAD (no screen) | swallows the input | Old GLFW key and button codes (`KeyManager.toGlfwKey`). Keybinds toggle on press only. |
| `EventMouseHover` | key or mouse release, no screen | mouse: swallows the release | Old key-release event, misnamed. |
| `EventMouse` | `MouseHandler.onScroll` HEAD, unless a Sigma screen is open | swallows the scroll | |

Texture cleanup: `Client.releaseTextures()` runs at `GameRenderer.render` TAIL.

Not yet hooked: Render3D/HUD events (wait on lanes B/M6), `EventStep`, `EventSafeWalk`, `EventBlockCollision`, `EventMoveInput`, GameTimer, the KillAura pick override, and lifecycle hooks.

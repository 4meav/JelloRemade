# Porting guide: 1.16.4 MCP → 26.3 Mojang

Cheat sheet for porting Sigma Jello 5.1 code (MCP names, `SigmaRebase-upstream`) to Minecraft 26.3 (Mojang names, Fabric,
Loom non-remapping). Every name in the tables below was checked with `javap` against the 26.3 game jar
(`~/.gradle/caches/fabric-loom/26.3/minecraft-merged.jar`) on 2026-12-11. Owner: lane F3, then lane D.

Related: `docs/COMPAT_PORTING.md` (GL, Tessellator, `SigmaFrame` for GUI/HUD/render code), `docs/renames/F1.md`
(events, modules, settings), `docs/renames/F3.md` (utils, managers, pathing, waypoints), `docs/MODULE_OWNERSHIP.md`.

**Since Jello 6.0 beta 5 the client builds on Minecraft 26.4.1.** The tables below were made for 26.3 and still hold
unless the last section, [Minecraft 26.4.1](#minecraft-2641), says otherwise. Code written against 26.3 is moved
with `tools/mc264/codemod.py`, and its mixins are checked with `tools/mc264/mixcheck.py`.

## Looking a name up yourself

26.x jars are not obfuscated, so the jar itself is the reference:

```powershell
& "$env:JAVA_HOME\bin\javap" -p -cp "$HOME\.gradle\caches\fabric-loom\26.3\minecraft-merged.jar" net.minecraft.client.multiplayer.MultiPlayerGameMode
```

Add `-c` to see what a method calls (that is how the swing/punch rows below were found). In an IDE, the Loom-attached
sources work too. Old MCP names are in `..\SigmaRebase-upstream`; `func_`/`field_` SRG names do not occur there.

## Rules that are not renames

- **Inventory clicks:** `ClickType` is now `net.minecraft.world.inventory.ContainerInput` (`PICKUP`, `QUICK_MOVE`,
  `SWAP`, `CLONE`, `THROW`, `QUICK_CRAFT`, `PICKUP_ALL`); click with
  `mc.gameMode.handleContainerInput(containerId, slot, button, input, player)`. Use `InvManagerUtil` rather than
  building `ServerboundContainerClickPacket` yourself: it is a record that carries hashed item stacks.
- **Data components replace NBT and item subclasses.** `SwordItem`, `ToolItem` and `ArmorItem` are gone; test
  `stack.get(DataComponents.WEAPON / TOOL / EQUIPPABLE / FOOD)` or `stack.is(ItemTags.SWORDS)`.
- **Registries are holders.** Effects (`MobEffects.SPEED` is a `Holder<MobEffect>`) and enchantments are looked up
  through holders and the level's registry access, not static singletons.
- **Dyed blocks** are `ColorCollection`s: `Blocks.CARPET.pick(DyeColor.BLACK)`, not `Blocks.BLACK_CARPET`.
- **Chat is signed.** Never build `ServerboundChatPacket`; send with `connection.sendChat` / `sendCommand`. Outgoing
  chat is intercepted with Fabric's `ClientSendMessageEvents.ALLOW_CHAT` (see `CommandManager`), not a packet hook.
  Client-only output: `mc.gui.hud.getChat().addClientSystemMessage(Component)` (`ChatUtil`).
- **`Minecraft.user` is final and `User` is immutable.** Switching accounts goes through lane C2's account code;
  read the name with `mc.getUser().getName()`.
- **The timer** is `DeltaTracker`; partial ticks come from `mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)`.
  Game speed (Timer module) uses F1's `GameTimer`, not a field on `Minecraft`.
- **Movement input** is `LocalPlayer.input` (`ClientInput`): `keyPresses` (an `Input` record) and `getMoveVector()`
  (a `Vec2`) replace `moveForward`/`moveStrafe`.
- **Private members** (`rightClickDelay`, `destroyProgress`, ...) need an accessor mixin in your lane's mixin config.
  Use MixinExtras; no `@Overwrite`.
- **Nullability:** Minecraft is annotated with jspecify (`org.jspecify.annotations.Nullable`); use the same.
- **Packets are records or have accessors.** Read fields through the accessor (`packet.entityId()`,
  `getContainerId()`); `EventReceivePacket.packet` can be replaced, `EventSendPacket.packet` cannot.

## `Minecraft` (`mc`)

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `mc.player` (ClientPlayerEntity) | `mc.player` (LocalPlayer) |
| `mc.world` (ClientWorld) | `mc.level` (ClientLevel) |
| `mc.playerController` (PlayerController) | `mc.gameMode` (MultiPlayerGameMode) |
| `mc.gameSettings` (GameSettings) | `mc.options` (Options) |
| `mc.currentScreen` | `mc.gui.screen()` |
| `mc.displayGuiScreen(s)` | `mc.gui.setScreen(s)` (mc.setScreenAndShow(s) also shows it) |
| `mc.fontRenderer` | `mc.font` |
| `mc.ingameGUI` | `mc.gui` |
| `mc.objectMouseOver` | `mc.hitResult` |
| `mc.worldRenderer` | `mc.levelRenderer` |
| `mc.gameRenderer` | `mc.gameRenderer` |
| `mc.getMainWindow()` | `mc.getWindow()` |
| `mc.getConnection()` (ClientPlayNetHandler) | `mc.getConnection()` (ClientPacketListener) |
| `mc.getCurrentServerData()` | `mc.getCurrentServer()` |
| `mc.isSingleplayer() / getIntegratedServer()` | `mc.hasSingleplayerServer() / getSingleplayerServer()` |
| `mc.session / getSession()` | `mc.getUser()` (User, immutable) |
| `mc.getSoundHandler()` | `mc.getSoundManager()` |
| `mc.getRenderManager()` | `mc.getEntityRenderDispatcher()` |
| `mc.getRenderViewEntity()` | `mc.getCameraEntity()` |
| `mc.getRenderPartialTicks() / timer.renderPartialTicks` | `mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)` |
| `mc.isGamePaused()` | `mc.isPaused()` |
| `mc.rightClickDelayTimer` | `mc.rightClickDelay` (private: accessor mixin) |
| `printChatMessage(ITextComponent)` | `mc.gui.hud.getChat().addClientSystemMessage(Component)` |

## Entities

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `getPosX()/getPosY()/getPosZ()` | `getX()/getY()/getZ()` |
| `getPositionVec()` (Vector3d) | `position()` (Vec3) |
| `getPosition()` (BlockPos) | `blockPosition()` |
| `prevPosX / lastTickPosX` | `xo / xOld` |
| `rotationYaw / rotationPitch` | `getYRot()/setYRot(f), getXRot()/setXRot(f)` |
| `prevRotationYaw / prevRotationPitch` | `yRotO / xRotO` |
| `onGround` (field) | `onGround() / setOnGround(b)` |
| `getMotion() / setMotion(..)` | `getDeltaMovement() / setDeltaMovement(..)` |
| `ticksExisted` | `tickCount` |
| `collidedHorizontally / collidedVertically` | `horizontalCollision / verticalCollision` |
| `isSneaking()` | `isShiftKeyDown()` |
| `getDistance(e) / getDistanceSq(e)` | `distanceTo(e) / distanceToSqr(e)` |
| `getUniqueID()` | `getUUID()` |
| `getEntityId()` | `getId()` |
| `isInvisible() / isInWater() / isInLava()` | same names |
| `getEyeHeight()` | `getEyeHeight()` |
| `getEyePosition(partialTicks)` | `getEyePosition(partialTicks)` |
| `getLookVec()` | `getLookAngle()` |
| `getRidingEntity()` | `getVehicle()` |
| `stepHeight` (field) | `maxUpStep()` (attribute Attributes.STEP_HEIGHT) |
| `LivingEntity.canEntityBeSeen(e)` | `hasLineOfSight(e)` |
| `isPotionActive(Effects.X) / getActivePotionEffect` | `hasEffect(MobEffects.X) / getEffect(..)` (Holder<MobEffect>) |
| `getHeldItemMainhand() / getHeldItem(Hand)` | `getMainHandItem() / getItemInHand(InteractionHand)` |
| `swingArm(Hand)` | `swing(InteractionHand, SwingAnimation, boolean)` (client animation only; copy the call in Minecraft.startAttack) |
| `jump()` | `jumpFromGround()` |
| `hurtTime / deathTime` | `hurtTime / deathTime` |
| `isElytraFlying()` | `isFallFlying()` |
| `getItemStackFromSlot(EquipmentSlotType)` | `getItemBySlot(EquipmentSlot)` |

## Player

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `player.inventory` | `player.getInventory()` |
| `inventory.currentItem` | `inventory.getSelectedSlot() / setSelectedSlot(i)` |
| `inventory.getStackInSlot(i) / mainInventory` | `inventory.getItem(i) / getNonEquipmentItems()` |
| `player.container` (PlayerContainer) | `player.inventoryMenu` (InventoryMenu) |
| `player.openContainer` | `player.containerMenu` |
| `player.abilities` | `player.getAbilities()` |
| `player.getCooledAttackStrength(f)` | `getAttackStrengthScale(f)` |
| `player.movementInput` (MovementInput) | `player.input` (ClientInput) |
| `player.sendChatMessage(s)` | `mc.getConnection().sendChat(s) / sendCommand(s)` |
| `connection.sendPacket(p)` | `connection.send(p)` |

## Game mode (was `PlayerController`)

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `playerController.attackEntity(p, e)` | `gameMode.attack(p, e)` |
| `playerController.windowClick(..)` | `gameMode.handleContainerInput(..)` |
| `playerController.processRightClickBlock(..)` | `gameMode.useItemOn(player, hand, hit)` |
| `playerController.processRightClick(..)` | `gameMode.useItem(player, hand)` |
| `playerController.onPlayerDamageBlock(pos, dir)` | `gameMode.continueDestroyBlock(pos, dir)` |
| `playerController.clickBlock(pos, dir)` | `gameMode.startDestroyBlock(pos, dir)` |
| `playerController.curBlockDamageMP` | `gameMode.destroyProgress` (private) |

## Options and keys

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `KeyBinding` | `KeyMapping` |
| `keyBindForward/Back/Left/Right` | `options.keyUp/keyDown/keyLeft/keyRight` |
| `keyBindJump / keyBindSneak / keyBindSprint` | `options.keyJump / keyShift / keySprint` |
| `keyBindAttack / keyBindUseItem` | `options.keyAttack / keyUse` |
| `keyBinding.isKeyDown() / setPressed(b)` | `isDown() / setDown(b)` |
| `gameSettings.gamma / fov` (double) | `options.gamma() / fov()` (OptionInstance) |
| `gameSettings.thirdPersonView` | `options.getCameraType() / setCameraType(..)` |
| `InputMappings` | `com.mojang.blaze3d.platform.InputConstants` |

## World

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `World / ClientWorld` | `Level / ClientLevel` |
| `world.getAllEntities()` | `level.entitiesForRendering()` |
| `world.getPlayers()` | `level.players()` |
| `world.getEntitiesWithinAABB(cls, bb, pred)` | `level.getEntitiesOfClass(cls, aabb, pred)` |
| `world.rayTraceBlocks(RayTraceContext)` | `level.clip(ClipContext)` |
| `world.getDimensionKey() / World.OVERWORLD` | `level.dimension() / Level.OVERWORLD` |
| `world.getChunk(x, z)` (Chunk) | `level.getChunk(x, z)` (LevelChunk) |
| `TileEntity / ChestTileEntity` | `BlockEntity / ChestBlockEntity` |
| `chunk.getTileEntityMap()` | `chunk.getBlockEntities()` |
| `AxisAlignedBB` | `net.minecraft.world.phys.AABB` |
| `Vector3d` | `net.minecraft.world.phys.Vec3` |
| `RayTraceResult / BlockRayTraceResult / EntityRayTraceResult` | `HitResult / BlockHitResult / EntityHitResult` |
| `MathHelper` | `net.minecraft.util.Mth` |
| `BlockPos` (util.math) | `net.minecraft.core.BlockPos` |
| `pos.up()/down()/offset(dir)` | `pos.above()/below()/relative(dir)` |
| `Blocks.BLACK_CARPET` (one field per colour) | `Blocks.CARPET.pick(DyeColor.BLACK)` (ColorCollection) |
| `blockState.getMaterial()` | removed: use `BlockTags`, `blockState.is(..)` or block-state properties |

## Items and effects

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `ItemStack.getDamage()` | `getDamageValue()` |
| `ItemStack.getItem() / getCount() / isEmpty()` | same names |
| `ItemStack.getTag()` (NBT) | `stack.get(DataComponents.X)` (data components) |
| `SwordItem / ToolItem / ArmorItem` | removed: test data components (`DataComponents.WEAPON`, `TOOL`, `EQUIPPABLE`) or item tags (`ItemTags.SWORDS`) |
| `Item.getFood() / isFood()` | `stack.get(DataComponents.FOOD)` (FoodProperties) |
| `Effects / EffectInstance` | `MobEffects (Holder<MobEffect>) / MobEffectInstance` |
| `Hand` | `InteractionHand` |

## Text, ids, util

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `ITextComponent / StringTextComponent` | `Component / Component.literal(s)` |
| `TextFormatting` | `ChatFormatting` |
| `ResourceLocation(ns, path)` | `Identifier.fromNamespaceAndPath(ns, path)` |
| `Util.milliTime()` | `Util.getMillis()` |

## Sound

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `SimpleSound.master(event, pitch)` | `SimpleSoundInstance.forUI(event, pitch)` |
| `new SoundEvent(ResourceLocation)` | `SoundEvent.createVariableRangeEvent(Identifier)` |

## Servers

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `ServerList.loadServerList() / countServers() / getServerData(i)` | `load() / size() / get(i)` |
| `ServerData.serverIP / serverName` | `ServerData.ip / name` |
| `IntegratedServer.getServerConfiguration().getWorldName()` | `getWorldData().getLevelName()` |

## Screens

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `MainMenuScreen / IngameMenuScreen` | `TitleScreen / PauseScreen` |
| `MultiplayerScreen / ConnectingScreen` | `JoinMultiplayerScreen / ConnectScreen` |
| `ContainerScreen / ChestScreen` | `AbstractContainerScreen / ContainerScreen` |

## Packets (`net.minecraft.network.protocol.game` unless noted)

| 1.16.4 (MCP) | 26.3 (Mojang) |
|---|---|
| `IPacket<?>` | `Packet<?>` |
| `CPlayerPacket` (+ PositionPacket, RotationPacket, ...) | `ServerboundMovePlayerPacket` (.Pos, .Rot, .PosRot, .StatusOnly) |
| `CUseEntityPacket` (ATTACK) | `ServerboundAttackPacket(entityId)` (record; sent by gameMode.attack) |
| `CUseEntityPacket` (INTERACT / INTERACT_AT) | `ServerboundInteractPacket(entityId, hand, location, boolean)` (record) |
| `CEntityActionPacket` | `ServerboundPlayerCommandPacket` |
| `CPlayerDiggingPacket` | `ServerboundPlayerActionPacket` |
| `CPlayerTryUseItemOnBlockPacket / CPlayerTryUseItemPacket` | `ServerboundUseItemOnPacket / ServerboundUseItemPacket` |
| `CHeldItemChangePacket` | `ServerboundSetCarriedItemPacket` |
| `CAnimateHandPacket` | none: the server derives the swing; an air swing sends `ServerboundPunchPacket.INSTANCE` |
| `CClickWindowPacket` | `ServerboundContainerClickPacket` (record) |
| `CCloseWindowPacket` | `ServerboundContainerClosePacket` |
| `CKeepAlivePacket / SKeepAlivePacket` | `common.ServerboundKeepAlivePacket / common.ClientboundKeepAlivePacket` |
| `CConfirmTransactionPacket / SConfirmTransactionPacket` | removed: closest are `common.ClientboundPingPacket` / `common.ServerboundPongPacket` |
| `CChatMessagePacket` | `ServerboundChatPacket` (signed: send through connection.sendChat) |
| `SEntityVelocityPacket` | `ClientboundSetEntityMotionPacket` |
| `SExplosionPacket` | `ClientboundExplodePacket` |
| `SPlayerPositionLookPacket` | `ClientboundPlayerPositionPacket` |
| `SChatPacket` | `ClientboundSystemChatPacket / ClientboundPlayerChatPacket` |
| `SUpdateHealthPacket` | `ClientboundSetHealthPacket` |
| `SSetSlotPacket` | `ClientboundContainerSetSlotPacket` (getContainerId(), getSlot()) |
| `SEntityStatusPacket` | `ClientboundEntityEventPacket` |
| `SSpawnPlayerPacket / SSpawnObjectPacket` | `ClientboundAddEntityPacket` |
| `SChangeGameStatePacket` | `ClientboundGameEventPacket` |
| `SRespawnPacket / SJoinGamePacket` | `ClientboundRespawnPacket / ClientboundLoginPacket` |
| `SDisconnectPacket` | `common.ClientboundDisconnectPacket` |
| `SPlaySoundEffectPacket` | `ClientboundSoundPacket` |
| `SEntityTeleportPacket` | `ClientboundTeleportEntityPacket` |
| `SPlayerListItemPacket` | `ClientboundPlayerInfoUpdatePacket / ClientboundPlayerInfoRemovePacket` |

## Minecraft 26.4.1

Jello 6.0 beta 5 moved from 26.3 (protocol 777) to 26.4.1 (protocol 779; 26.4 is 778). Loader 0.20.1, Loom
1.19-SNAPSHOT, Gradle 9.8.2 and Java 25 stay; Fabric API is 0.169.5+26.4.1. Names below were checked against the
26.4.1 jar (`~/.gradle/caches/fabric-loom/26.4.1/minecraft-merged.jar`) on 2026-12-17.

### Moving 26.3 code

```powershell
py -3 tools/mc264/codemod.py            # rewrites src/main, src/test and src/examplePlugin in place
py -3 tools/mc264/codemod.py --check    # what would change; exit 1 if anything would
py -3 tools/mc264/mixcheck.py           # every mixin target, selector, @At and handler against 26.4.1; exit 1 if missing
```

The codemod only touches 26.3-style code, so running it again changes nothing. Its docstring lists every rule; the
shims it calls are in `com.mentalfrostbyte.compat` (`MthCompat`, `SoundCompat`, `DyeCompat`, `MouseCompat`,
`HudCompat`, `ScreenCompat`, `GuiPipelines`, `DynamicTextures`). After it, fix what `compileJava` still reports by hand,
then run `mixcheck.py` until it reports 0 missing: mixin targets are only checked when the game starts.

### Renames and removals

| 26.3 | 26.4.1 |
|---|---|
| `Mth.clamp(...)` | removed: `MthCompat.clamp(...)` (26.3 semantics), or `Math.clamp` |
| `SimpleSoundInstance.forUI(SoundEvent, ...)` | takes a `Holder`: `SoundCompat.ui(...)` (26.3's default volume 0.25) |
| `mouseHandler.xpos()` / `ypos()` | private: `MouseCompat.xpos/ypos(mouseHandler)` |
| `new KeyEvent(key, scan, mods)` | 4 arguments: `new KeyEvent(key, scan, mods, false)` |
| `DyeColor.getTextureDiffuseColor()` | removed: `DyeCompat.textureDiffuse(dye)` |
| `widget.visible` | protected: `isVisible()` / `setVisible(..)` |
| `widget.isHoveredOrFocused()` | removed: `isHovered() \|\| isFocused()` |
| `FormattedText.visit((style, text) -> ..)` | `visitUnbounded(..)` |
| `DebugScreenEntries.getEntry(id)` | `BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(id)` |
| `ClientboundTakeItemEntityPacket.getItemId()` / `getPlayerId()` / `getAmount()` | record: `itemId()` / `playerId()` / `amount()` |
| `RandomState.create(noise, seed, settings)` | `RandomState.createForGenerator(noise, seed, generator, height)` |
| `Camera.getFluidInCamera()` | private: `camera.getFogType()` |
| `FogRenderer.setupFog(camera, rd, delta, darken, level)` | adds `boolean shouldCreateBossFog` |
| `net.minecraft.client.renderer.RenderPipelines` | `net.minecraft.client.renderer.pipeline.RenderPipelines` (the codemod's `moves` list has the rest) |
| Fabric `LevelRenderContext` (`COLLECT_SUBMITS`) | `LevelSubmitContext` |
| HUD `extract*(GuiGraphicsExtractor, DeltaTracker)` | `extract*(GuiGraphicsExtractor)`: read `mc.getDeltaTracker()` |
| `Screen.extractRenderStateWithTooltipAndSubtitles(g, mx, my, pt)` | `(g)`: `g.mouseX()`, `g.mouseY()` |

### Rules that are not renames

- **Render passes need a layout.** `createRenderPass(label, RenderPassLayouts.COLOR_ONLY or COLOR_DEPTH, color,
  clear[, depth, clearDepth])`. Compiled pipelines are per subpass: `RenderSystem.getCompiledPipeline(pipeline,
  pass.activeSubpass())`, or `RenderPassLayouts.COLOR_ONLY.subpass(0)` outside a pass.
- **Pipelines compile on first use.** `RenderPipelines.register` is gone; a mod pipeline is compiled by the pipeline
  cache the first time a pass uses it. Sigma's are still precompiled for the loading screen (`docs/COMPAT_PORTING.md`,
  "Startup reload").
- **The GUI sorts by `GuiPipeline`.** `blit`, `blitSprite` and `fill` take one, as do GUI element states
  (`GuiElementRenderState.pipeline()`). Use the constants (`GuiPipeline.TEXTURED`, ...) or `GuiPipelines.of(renderPipeline)`,
  which keeps one wrapper per pipeline: each `GuiPipeline.of` makes a new sort key.
- **Textures.** `AbstractTexture` and `DynamicTexture` are gone. `TextureManager.getTexture(id)` returns a
  `TextureHandle` (`textureView()`, `sampler()`). Register a picture with `DynamicTextures.register(id, label, image)`
  and free it with `DynamicTextures.release(id)`; the texture manager no longer frees what it is given. Write pixels
  with `image.writeToGpuTexture(encoder, texture[, mip, layer, x, y])`. The block atlas comes from
  `mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS)`. Some vanilla textures close after upload (the overlay
  texture keeps only its view): writing to them throws "Destination texture is closed".
- **Readback** has no callback: `copyTextureToBuffer(src, buffer, offset, mip)`, then
  `RenderSystem.queueFencedTask(..)`.
- **Shaders:** `core/screenquad` is `core/screentriangle` (the same full-screen triangle). `ENTITY_SNIPPET` and
  `DEBUG_FILLED_SNIPPET` are gone: build entity pipelines from `MATRICES_FOG_SNIPPET` and the `core/entity` shaders
  (`ChamsRenderTypes`); `RenderSetup.nonOitBuilder(pipeline)` for a render type without the OIT stages.
- **Container screens draw slot widgets.** `hoveredSlot` is now `getHoveredSlot()`, a `SlotWidget` (`.slot()`).
  `extractSlots(GuiGraphicsExtractor)` runs **outside** the panel's translation, so code that draws at `slot.x`,
  `slot.y` pushes `translate(leftPos, topPos)` itself. Tooltips come from `SlotWidget.defaultTooltip`;
  `extractTooltip` is gone.
- **The F3 screen draws groups.** Entries add lines and facts to `DebugGroup`s
  (`DebugScreenDisplayer.addToGroup` / `addFactToGroup`), which `DebugColumn.add` lays out in a left and a right
  column; `extractLines` is gone. Hook `DebugColumn.add` / `DebugGroupContents.extract` (F3 Customizer does).
- **Explosion knockback** is a separate `ClientboundAddEntityMotionPacket(id, impulse)` sent to the player, or to the
  vehicle being steered; `ClientboundExplodePacket` no longer carries it. AntiKB (Basic, Delay) and AntiCrash handle
  both.
- **`minecraft:mod_list`:** 26.4 adds this login payload. The client sends vanilla's empty list; neither Fabric nor
  Jello adds entries.
- **The backend.** Vulkan is tried first, then OpenGL. `--graphicsBackend opengl|vulkan` (or
  `preferredGraphicsBackend` in `options.txt`) picks one; `CAPTURE_BACKEND` does it for `tests/visual/new-client-run.sh`.
- **Add-ons on 26.4.1:** Sodium 0.9.4, Lithium 0.27.1, ImmediatelyFast 1.18.0, ETF 7.2.10, Nuit 1.0.0 and Nuit
  Interop 1.0.2 (`libs/*.sha256`). Not on 26.4.1: Continuity (no 26.4 build), ViaFabricPlus (5.2.1 not released),
  Baritone (compile-only until a 26.4.1 build is pinned).

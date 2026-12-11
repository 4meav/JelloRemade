# 03 — Render / World / Misc / GUI modules + command system

**Source: upstream origin/main f07acc6b (2025-07-31)**, read-only export (`SigmaRebase-upstream/src/main/java/com/mentalfrostbyte/jello`). The local `D:\Projects\SigmaRebase` checkout (724 commits behind) was **not** used for any finding below.
Paths are relative to `jello/`; `m/` = `module/impl/`. MCP 1.16.4 names unless marked `→` (modern Mojang name / replacement). `[priv]` = field/method is private (or otherwise not public) in modern vanilla, so it needs an accessor or mixin.

**Tier** (replaces the "Obsolete?" column): **P0** = core utility plus every HUD/GUI module that gives the Sigma look. **P1** = generic but more work. **P2** = port later (server-specific or anticheat-specific). **drop** = harmful/abusive (crash, lag or spam other people) or dead.
**Diff**: S = under a day, mostly logic plus simple primitives. M = needs a new render primitive or a vanilla hook/mixin. L = needs a render-architecture rework or a heavy subsystem.

---

## 0. Framework facts that matter for the port

- **Event delivery**: a module is `EventBus.register`ed only while it is enabled (`Module.setState`/`setEnabled`), so most `isEnabled()` checks are redundant. Modes of a `ModuleWithModuleSettings` are themselves Modules: the parent has a `Type` ModeSetting listing mode names and registers the active mode. Mode settings persist under `"sub-options"`, and modes read the parent's shared settings via `access()`.
- **ClientMode split** (`managers/ModuleManager.register`):
  - **JELLO only**: gui/jello ActiveMods, BrainFreeze, Compass, Coords, MusicParticles, RearView, MiniMap, KeyStrokes, InfoHUD, ShulkerInfo, TabGUI; render/jello ESP, NameTags, Waypoints.
  - **CLASSIC only**: gui/classic TabGUI, ActiveMods; render/classic ESP.
  - Everything else is registered in both modes.
  - `setAvailableOnClassic(false)` (Projectiles, NameTags, Waypoints, all jello HUD modules) hides a module from the classic click GUI and forces `isEnabled()==false` in CLASSIC mode.
- **Registration quirks**:
  - `GamePlay` is registered twice.
  - `misc/PortalGui` exists but is **not registered**.
  - `InteractRange` is registered in the WORLD block but lives in `m/combat`, so it is out of scope here.
  - Category is the constructor arg, not the package: AntiCactus is WORLD (`m/world`), classic ActiveMods is RENDER, and all Disabler modes are EXPLOIT.

### 0.1 Event semantics (fire site → port hook)

| Event | Fired at (fork) | Semantics | Port hook (Fabric / 26.x) |
|---|---|---|---|
| EventUpdate | `ClientPlayerEntity.tick()` HEAD, cancellable | player tick | LocalPlayer.tick mixin / ClientTickEvents |
| EventMotion (pre/post) | `ClientPlayerEntity.onUpdateWalkingPlayer`; x,y,z,yaw,pitch,onGround mutable, cancellable | movement-packet spoof | LocalPlayer.sendPosition mixin |
| EventMove | `ClientPlayerEntity.move` (motion vector mutable) | | LocalPlayer.move mixin |
| EventSend/ReceivePacket | `NetworkManager.sendPacket` / `channelRead0`; cancel or replace packet (`sendNoEventPacket` bypasses) | | Connection.send / channelRead0 mixin |
| EventRender2D | `GameRenderer.updateCameraAndRender` just **before** `renderWorld` (misnamed: per-frame pre-world, has partialTicks) | | GameRenderer.render mixin before level render |
| EventRender3D | `GameRenderer.renderWorld` after `worldRenderer.updateCameraAndRender`. Camera rotation is applied, translation is not. Depth test and depth mask are disabled; lighting off | modules subtract `ActiveRenderInfo.getPos()` themselves | world-render hook after translucent; submit to custom RenderPipelines (verify 26.x Fabric event names) |
| EventRender2DCustom | `IngameGui` HUD pass, scaled to pixel space (`1/guiScale × GuiManager.scaleFactor`) | | HudElementRegistry layer |
| EventRender2DOffset | `GuiManager.renderWatermark`, called from GameRenderer after HUD and screens, only when world != null. Window-pixel coords / scaleFactor. Carries `yOffset` (starts at 99): left-column HUD modules read it and `addOffset()` | HUD stacking | top HUD layer plus our own layout manager |
| EventRenderGUI(pre/post) | `IngameGui` around sidebar-scoreboard draw | | Gui.displayScoreboardSidebar mixin |
| EventRenderChat | `NewChatGui` per-line y offset | | ChatComponent.render mixin |
| EventRenderShulker | right after `currentScreen.render` | | ScreenEvents.afterRender |
| EventRenderEntity | `LivingRenderer.render` (cancel/state) | | LivingEntityRenderer mixin (render-state) |
| EventRenderNameTag | `LivingRenderer.renderName` (cancel) | | EntityRenderer name-tag submit mixin |
| EventRenderFire | `GameRenderer.renderHand` (cancel overlays) + `OverlayRenderer.renderFire` (height) | | ScreenEffectRenderer mixin |
| EventRenderBlocks | OptiFine `BlockUtils.shouldSideBeRendered` | | Block.shouldRenderFace mixin + Sodium hook |
| EventRenderCapeLayer | `CapeLayer.render` swing factors | | cape render-state mixin |
| EventGetLocationSkin | `AbstractClientPlayerEntity.getLocationSkin` (cancel → default skin) | | AbstractClientPlayer.getSkin mixin |
| EventReplaceText | `TextProcessing` (every string → glyph iteration) | | StringDecomposer mixin |
| EventBlockCollision | `VoxelShapes` collision iteration (shape replaceable) | | block getCollisionShape / BlockCollisions mixin |
| EventPushBlock | `ClientPlayerEntity` push-out-of-blocks | | LocalPlayer mixin |
| EventKeyPress / EventMouseHover / EventMouse | `KeyboardListener` / `MouseHelper` (press, release, scroll), only when no Jello screen is open | | KeyboardHandler / MouseHandler mixins |
| EventJump, LivingDeathEvent, EventLoadWorld, EventWritter | `LivingEntity.jump`, `.onDeath`, `Minecraft.loadWorld`, shutdown | | mixins / ClientPlayConnectionEvents.JOIN / ClientLifecycleEvents.CLIENT_STOPPING |

### 0.2 Render-helper glossary (used in the tables)

All helpers are GL 1.x immediate mode or `Tessellator` with `RenderSystem.color4f` fixed-function colour. **None of them survive 1.21.5+.**

- `rect`: `RenderUtil.drawRect` / `drawRect2` / 5-arg `drawRoundedRect(x1,y1,x2,y2,int)`. The last one is a plain quad despite its name. Tessellator QUADS POSITION.
- `rrect`: `drawRoundedRect(x,y,w,h,r,int)` / `drawRoundedButton`. Three rects plus four `GL_POINT_SMOOTH` points under scissor.
- `shadowFrame`: `drawRoundedRect(x,y,w,h,r,float α)`. An 8-piece textured drop shadow (shadowCorner1-4, shadowLeft/Right/Top/Bottom PNG).
- `edgeShadow`: `method11464`, four inner shadow-edge PNGs.
- `floatPanel`: `method11466/11467`, rect plus floatingCorner PNG corners.
- `img`: `drawImage*`. Binds a Slick2D `Texture`, draws a tinted textured quad with UV sub-rect and optional linear filter.
- `ttf`: `RenderUtil.drawString(TrueTypeFont…)`. Slick2D TTF glyph atlases (JelloLight 14/18/18_1/20/25, JelloMedium 20/40, SF-UI-Display-Bold 16/18) with `FontSizeAdjust` anchoring.
- `item`: `drawItem` / `renderItem`. `ItemRenderer.renderItemIntoGUI` under `glScale(size/16)`.
- `arc`: `drawFilledArc` (triangle fan). `tri`: `method11434` (GL_TRIANGLE_FAN). `bordered`: `method11430`.
- `scissor`: `startScissor` / `restoreScissor`, a glScissor stack with GUI→FB scaling. `drawBlurredBackground(int…)` is only `startScissor`.
- `blur`: `BlurEngine.drawBlur` / `endBlur`. Registers a screen region; during EventRender3D it runs an MC `ShaderGroup` "jelloblur" (2-pass gaussian, radius 35) on the main FB and composites it under scissor.
- `stencil`: `method11476` (write 1s, colour mask off) → `method11477(Class2329 EQUAL / NOTEQUAL)` → `method11478` (end).
- `box`: `render3DColoredBox` (GL_QUADS). `wire`: `renderWireframeBox` (2× LINE_STRIP + LINES, glLineWidth default 2.8, LINE_SMOOTH).
- `w2s`: `worldToScreen`, `gluProject` using `glGetFloatv(MODELVIEW/PROJECTION)` and viewport.
- `pix`: `getColorFromScreen`, a one-pixel `glReadPixels`.
- `bufimg`: `method11453`, uploads an RGB ByteBuffer as a GL texture and draws it every frame.
- `bb3d`: world billboard. `glTranslate(rel)` + `glRotate(-camYaw, Y)` + `glRotate(camPitch, X)` + `glScale(-0.009·s)`, then the 2D helpers.

---

## 1. RENDER (23 modules + 7 mode classes)

| Module (class) / display / modes | Settings (name:type:default) | Events | Vanilla APIs / packets | Rendering (old → new) | Diff | Tier |
|---|---|---|---|---|---|---|
| AntiBlind `m/render/AntiBlind` "AntiBlind" | — | EventRender2D | `removePotionEffect(BLINDNESS, NAUSEA)` client-side each frame | none. Modern: cancel blindness/darkness fog environment and nausea distortion instead; add DARKNESS | S | P0 |
| Breadcrumbs `m/render/Breadcrumbs` | Fade Out:bool:true; Color:color:LIGHT_GREYISH_BLUE | EventMove (append pos while moving), EventLoadWorld (clear), EventRender3D | lastTickPos lerp, `ActiveRenderInfo.getPos` | world 3D polyline: GL_LINE_STRIP, per-vertex glColor (α fade dist/14, cull >24 blocks), width 2, no depth → lines pipeline (per-vertex colour, no-depth variant) | S | P0 |
| CameraNoClip `m/render/CameraNoClip` | — | none (vanilla hook) | `ActiveRenderInfo.calcCameraDistance` skips the clamp → `Camera.getMaxZoom` mixin | none | S | P0 |
| Cape `m/render/Cape` | Cape:mode:Minecraft{Minecraft,Monkey,Spade}; Movement Factor:float:1[1–3] | EventUpdate, EventRenderCapeLayer (factor1=×100, factor2=20×) | OptiFine-added `AbstractClientPlayerEntity.setLocationOfCape(textures/entity/capes/<n>.png)` | none. Modern: getSkin→PlayerSkin with cape texture (local player) plus cape physics fields in player render state | M | P1 |
| ChestESP `m/render/ChestESP`, modes {Outline, Box} | Show Regular Chests:bool:true; Regular Color:color:LIGHT_GREYISH_BLUE; Show Trapped Chests:bool:true; Trapped Color:color:0xFFFFCCCC; Show Ender Chests:bool:true; Ender Color:color:0xFFE3CCFF | (modes) | `World.loadedTileEntityList` (gone in modern; iterate `LevelChunk.getBlockEntities()` or track BE load), Chest/TrappedChest/EnderChest TE, `BlockState.getShape` | — | S | P0 |
| ↳ Outline `m/render/chestesp/OutlineChestESP` | — | EventRender3D | as parent; lightmap disable, GL_COLOR_MATERIAL | stencil outer outline (fill box → stencil, wire 3px α.7 where ≠1) → outline shader / glow post-effect | M | P1 |
| ↳ Box `m/render/chestesp/BoxChestESP` | — | EventRender3D | as parent | box α.14 + wire 2px, no depth | S | P0 |
| DVDSimulator "DVD Simulator" | — | EventRender2DOffset | MainWindow size | HUD: `img` dvd.png, random HSB tint, window px | S | P2 (novelty) |
| FPSBooster | — | none (static flag) | hook `EntityRendererManager.shouldRender`: skips ArmorStand/Giant/ItemFrame. The "particles" in its description are not implemented | none | S | drop (trivial/obsolete) |
| Freecam `m/render/Freecam` | Speed:float:4[1–10] | EventRenderEntity, EventRender2D, EventRender3D, EventPushBlock, EventKeyPress/EventMouseHover (eat move keys), EventJump, EventMotion (spoof saved rotation, integrate camera), EventReceivePacket (SPlayerPositionLookPacket: mutate yaw/pitch, cancel), EventSendPacket (CAnimateHand→fake swing; cancel CUseEntity on missing entity), EventRenderFire, EventLoadWorld (disable) | spawns `RemoteClientPlayerEntity` via `ClientWorld.addEntity(randId)`. Every frame overwrites mc.player `positionVec`[priv], lastTickPos, prevPos, chasingPos, `boundingBox`[priv]. Also `lastReportedYaw/Pitch`[priv], `KeyBinding.pressed`[priv]/`keyCode`[priv], `entityCollisionReduction`, `cameraYaw`; packet field writes (records in modern) | none. It moves the real player client-side and draws a fake body → rewrite as a detached camera (Camera.setup mixin + KeyboardInput redirect) | L | P1 |
| Fullbright | Type:mode:Normal{Normal} | EventUpdate | `GameSettings.gamma=999`. The "smart" branch (IChunk light) is unreachable. → modern `Options.gamma` is an `OptionInstance` validated 0..1 [priv value]: use a LightTexture mixin or accessor | none | S | P0 |
| ItemPhysics | Disable Floating:bool:false; Enable Gravity:bool:false; Gravity Value:float:1[1–3,.05]; Loaf Always:bool:false | none (vanilla hook) | hook in ItemEntity renderer `render`: removes bob, rotates by `getAge·5·g`, lays flat (X 90°) when on ground | entity MatrixStack transforms → ItemEntityRenderer render-state/submit mixin (needs onGround in state) | M | P1 |
| LowFire | — | EventRenderFire (`setFireHeight(.14)`) | OverlayRenderer.renderFire | → ScreenEffectRenderer.renderFire pose translate | S | P0 |
| NameProtect | Username:text:"Me" | EventReplaceText, EventReceivePacket | Session username; rewrites SUpdateScorePacket, `SPlayerListItemPacket.AddPlayerData.displayName`[priv] / `players`[priv], `SUpdateBossInfoPacket.setName`, STitlePacket | none. Modern packets are immutable records, so do it only in the text-iteration hook (StringDecomposer / FormattedCharSequence) | M | P0 |
| NoHurtCam | — | EventRender2D | `hurtTime=0` each frame | → GameRenderer.bobHurt cancel | S | P0 |
| NoServerInfo | — | EventReceivePacket | cancels SUpdateBossInfoPacket and SScoreboardObjectivePacket, which corrupts state | none. Modern: cancel sidebar and BossHealthOverlay rendering instead | S | P1 |
| Projectiles (classic-hidden) | — | EventRender3D | `ProjectileItems` {BOW 3.0, SNOWBALL/ENDER_PEARL/EGG 1.875, SPLASH_POTION .5, EXPERIENCE_BOTTLE .6, TRIDENT 2.5}; `BowItem.getArrowVelocity`, `getItemInUseCount`; `World.rayTraceBlocks(COLLIDER)`, `getEntitiesInAABBexcluding`. Drag .99 and gravity .05 for every item (vanilla throwables .03, XP .07); no crossbow or wind charge | world 3D: 2× GL_LINE_STRIP (black w10 α.05 + white w2 α.75, alpha ramp, offset from hand). Entity hit → box+wire. Block hit → flat quad rotated to face (smoothed FloatVector4) | M | P1 |
| Search "Search" | Chunk Range:float:5[1–12]; Tick Delay:int:50[0–500/50]; Holes:bool:false; Color:color:MID_GREY(rainbow); Blocks:blocklist:[] | EventReceivePacket (SChangeBlock/SMultiBlockChange/SChunkData), EventLoadWorld, EventUpdate (every N ticks), EventRender3D | `Chunk.getHeightmap(WORLD_SURFACE)`; `getBlockState` read from a 4-thread pool (thread-unsafe); `Registry.BLOCK.getKey`; y from −64; hole check vs obsidian/bedrock | world 3D: `wire` per block α.14, no depth, immediate. Thousands of boxes: needs cached per-chunk vertex buffers and a section-palette prefilter | L | P1 |
| Streaming | Hide skins:bool:true; Hide server name:bool:false; Server name:text:"servernamehere"; Hide date:bool:false | EventReplaceText, EventGetLocationSkin | default skin via `DefaultPlayerSkin`; replaces text with "sigmaclient" and dates (MM/dd/yyyy, MM/dd/yy) with "HIDDEN" | none → getSkin mixin + shared text-replace hook | M | P1 |
| Tracers | Color:color:LIGHT_GREYISH_BLUE | EventRender3D | players only (`CombatUtil.getAllPlayersInWorld`), skip bots, ticksExisted>30 | world 3D: GL_LINES from a point 10u ahead of view (rotated by player pitch/yaw) to entity mid-height, α .45→0 gradient, width 2×scale | S | P0 |
| XRay | — | EventRenderBlocks | OptiFine `shouldSideBeRendered` hook; keeps `OreBlock` and NETHERITE_BLOCK (misses ancient debris; OreBlock class gone); onEnable `WorldRenderer.loadRenderers` + forces Fullbright | chunk-mesh filtering → `shouldRenderFace` mixin + `LevelRenderer.allChanged()`, separate Sodium hook, block-tag list setting | L | P1 |
| ESP (jello) `m/render/jello/ESP`, modes {Shadow, Sims, Box Outline, Vanilla} **JELLO** | Show Players:bool:true; Show Mobs:bool:false; Show Passives:bool:false; Show Invisibles:bool:true | (modes) | `PlayerUtil.getEntityCategory`, botManager | — | S | P0 |
| ↳ Shadow `m/render/jello/esp/ShadowESP` | Color:color:LIGHT_GREYISH_BLUE | EventRender3D, EventRenderEntity, EventRenderNameTag (cancel during passes) | players only; `EntityRendererManager.renderEntityStatic` into its own `IRenderTypeBuffer.Impl`; `entity.setFire/setFlag(0)`[priv]; `entitiesById`[priv]; `entityShadows` toggle | entity outline: stencil silhouette pass (depthFunc ALWAYS) + `glPolygonMode(LINE)` + POLYGON_OFFSET_LINE re-render, colour via `glLightModel` ambient. Plus a bb3d `shadow.png` halo sprite per player → vanilla entity-outline post chain with custom colour + billboard sprite | L | P0 |
| ↳ Sims | — | EventRender3D | players; ticksExisted for spin/bob | 16 GL_TRIANGLE_FAN tris (green plumbob) via glRotate | M | P1 |
| ↳ Box Outline `m/render/classic/esp/BoxOutlineESP` (jello + classic) | Color:color:LIGHT_GREYISH_BLUE | EventRender3D | entity bbox lerp, expand .1 | stencil outer outline (wire 3px, α.35 jello / .8 classic) + (jello) bb3d shadow.png halo | M | P0 |
| ↳ Vanilla `m/render/classic/esp/VanillaESP` (jello + classic) | — | EventUpdate; onDisable clears | `Entity.setGlowing` per category | vanilla glow. Modern client-side `setGlowingTag` is ignored (the client reads shared flag 6) → mixin `Minecraft.shouldEntityAppearGlowing` (+ `getTeamColor` for colour) | S | P0 |
| ESP (classic) `m/render/classic/ESP`, modes {2D Esp, Box Outline, Vanilla} **CLASSIC** | same 4 bools | (modes) | — | — | S | P0 |
| ↳ 2D Esp `m/render/classic/esp/TwoDESP` | Show Health:bool:true | EventRender3D (project), EventRender2DCustom (draw) | players except self; `canEntityBeSeen`, `getHealth` | `w2s` of head/feet → HUD `bordered` box (inner red, yellow if occluded) + health bar `rect` (red→yellow→green). The HP string is built but never drawn. → capture view/projection Matrix4f, CPU projection, GuiGraphics.fill | M | P0 |
| NameTags `m/render/jello/NameTags` (+`nametags/FurnaceTracker`, `RecipeReloadListener`) **JELLO** | Magnify:bool:true; Furnaces:bool:true; Mob Owners:bool:true | EventUpdate, EventSendPacket (CPlayerTryUseItemOnBlock on furnace, CClickWindow), EventReceivePacket (SOpenWindow FURNACE, SSetSlot, SWindowProperty), EventRender3D, EventRenderNameTag (cancel vanilla) | `CUSTOM_NAME_VISIBLE` set false [priv param]; Tameable/Horse owner UUID; FurnaceScreen slots. Client `RecipeManager.reload`: the modern client has no recipes (1.21.2+), so smelt prediction must go. Owner names via HTTP `api.ashcon.app/mojang/v2/user/<uuid>` (3rd-party). Hardcoded dev avatar PNGs (5 names); NameProtect integration | `bb3d` panels: `rect` bg (team colour), `shadowFrame`, `ttf` 25/14, `img`, `item` 45px, progress rects → w2s + GuiGraphics HUD draw (or see-through world text submit) | L | P0 |
| Waypoints `m/render/jello/Waypoints` **JELLO** | Unspawn Positions:bool:false | EventLoadWorld, EventReceivePacket (SDestroyEntities → "<name> Unspawn"; spawn packets remove), EventRender3D | `Client.waypointsManager` (Jello Maps UI), heightmap WORLD_SURFACE (y lerps to surface), ≤300 blocks | world 3D: ground disc (TRIANGLE_FAN), spinning ring (LINE_LOOP ×360), spinning diamond (`ClickTP.rotationThingy`), `bb3d` label (rect + shadowFrame + ttf) | L | P1 |

Helper-only classes: `m/render/projectiles/*` (ProjectileItems, TraceThing, ProjectileThingyPredicate, FloatVector4, ProjectileDirection). `Class9510`, `Class2285/2317/44/45` are pathfinding nodes used by `util/game/player/tracker`. `m/render/search/ChunkRegion`; `m/render/jello/esp/util/Class8781` (team colour), `Class2329` (stencil mode enum).

---

## 2. WORLD (13 modules + 14 Disabler modes)

| Module / display / modes | Settings | Events | Vanilla APIs / packets | Rendering | Diff | Tier |
|---|---|---|---|---|---|---|
| Weather `m/world/Weather` | Custom time:bool:true; Time:float:12000[0–24000]; Disable rain:bool:true | EventUpdate, EventReceivePacket | `ClientWorld.setDayTime`, `setRainStrength/setThunderStrength`; cancels SUpdateTimePacket and SChangeGameStatePacket state 7 → ClientboundSetTimePacket / ClientboundGameEventPacket | none | S | P1 |
| FakeLag | Lag duration:float:.3[.1–2]; Delay:float:.4[.1–2]; Combat:bool:true; Blocks:bool:true; Ping:bool:true | EventSendPacket, EventLoadWorld | holds CKeepAlive/CConfirmTransaction (→ServerboundPong), CUseEntity/CAnimateHand, CPlayerTryUseItem/CPlayerDigging/CPlayerTryUseItemOnBlock; flush via `NetworkManager.sendPacket` | none | M | P2 |
| AntiVanish | — | EventMotion(pre), EventReceivePacket | SPlayerListItemPacket UPDATE_LATENCY for a UUID with no `NetworkPlayerInfo` → Notification; list resets after 6400 ticks → `ClientboundPlayerInfoUpdatePacket.actions()` | notifications only | S | P1 |
| Timer | Timer:float:**0.1**[0.1–10] (default 0.1 = slow motion; probably a bug) | EventUpdate; onDisable → 1.0 | `Minecraft.timer`[priv].timerSpeed (fork field) → DeltaTracker.Timer mixin | none | S | P1 |
| Disabler `m/world/Disabler` (cat WORLD; modes cat EXPLOIT), modes {PingSpoof, Null, Hypixel, Hypixel Prediction, TP, Viper, VeltPvP, Ghostly, Miniblox, Miniblox Desync, Custom, VerusTimer, VerusTest, Verus Fly} | Type | — | Most modes rely on CConfirmTransactionPacket, which was replaced by Ping/Pong in 1.17 | none | S | P2 |
| ↳ PingSpoof | Lag:float:1000[50–2000ms]; Inv Bypass:bool:false | EventSend/ReceivePacket, tick | delays keepalive/transaction replies; holds most S-packets except position/abilities/slot/window | none | M | P2 |
| ↳ Null | Inv Bypass:bool:false | EventReceivePacket | cancels SKeepAlive and (negative-id) SConfirmTransaction | none | S | P2 |
| ↳ Hypixel | reads "Instant" but never registers it, so it is always false | onEnable, EventMotion, EventMove (freeze), EventSendPacket (cancel/hold CEntityAction/CPlayer/CUseEntity/CAnimateHand/CPlayerTryUseItem), EventReceivePacket (SPlayerPositionLook → reply PositionRotation) | 2 offset position packets, waits for setback, 10s timeout | none | M | P2 |
| ↳ Hypixel Prediction | Motion:bool:true; InvMove:bool:true | EventMotion, EventReceivePacket, EventMove, EventLoadWorld | `sendNoEventPacket` CCloseWindow, CClientStatus OPEN_INVENTORY; self-described "untested" | none | M | P2 |
| ↳ TP | Delay:float:20[5–40]; Mode:{Basic1,Basic2,MinInfinity,MaxInfinity,MinValue,MaxValue}; OnGround:bool:false; More Packets:bool:false; Ping spoof:bool:false (unused) | EventMotion | sends Y = ±Infinity / MAX_VALUE / y−20 / random (bug: passes X as Z). Vanilla disconnects on non-finite or huge coordinates | none | S | drop (illegal-position spam, dead) |
| ↳ Viper | — | EventMotion, EventReceivePacket | periodic `CPlayerPacket.PositionPacket`; cancels SKeepAlive/SConfirmTransaction | none | S | P2 (verify server alive) |
| ↳ VeltPvP | — | EventMotion | every 20 ticks setY(−0.1), onGround=false | none | S | P2 (verify) |
| ↳ Ghostly | — | EventUpdate | `CInputPacket(1,1,false,false)` every tick → ServerboundPlayerInputPacket(Input) | none | S | P2 |
| ↳ Miniblox | Floating Kick Bypass:bool:true; Floating Kick Bypass Delay:int:20[5–20] | EventSendPacket (CClientStatus PERFORM_RESPAWN), EventReceivePacket (SRespawn, SEntityHeadLook, SPlayerPositionLook → PositionRotation reply) | spoofs onGround after N air ticks | none | M | P2 |
| ↳ Miniblox Desync | — | EventSendPacket | sends a CInputPacket on every CPlayerPacket; its own description says it is no longer needed | none | S | drop (obsolete) |
| ↳ Custom | Log cancelled packets:bool:false; one bool per outgoing and incoming packet class (reflection, `PacketCollectorUtil`), per CEntityActionPacket.Action, per CPlayerDiggingPacket.Action | EventReceivePacket, EventSendPacket | generic packet-cancel matrix | none | M | P2 (generic; could be P1) |
| ↳ VerusTimer | — | EventSendPacket, EventUpdate | cancels CKeepAlive and most window-0 transactions; batches CPlayerPacket under 38ms and bursts via `sendNoEventPacket` | none | M | P2 |
| ↳ VerusTest | — | EventLoadWorld, EventSendPacket | re-sends mutated CInput/CKeepAlive/CConfirmTransaction (test code) | none | S | drop (test stub) |
| ↳ Verus Fly | — | onEnable (notification), EventUpdate | CPlayerTryUseItemPacket every tick (water bucket) | none | S | P2 |
| FastBreak | — | EventUpdate; onEnable refuses non-survival | `PlayerController.curBlockDamageMP` (made static in the fork). **Bug**: sets 1.0 if >.7, then always 0, so it slows or prevents breaking → `MultiPlayerGameMode.destroyProgress/destroyDelay`[priv] | none | S | P1 (rewrite) |
| FastPlace | Reduce Delay:bool:true | EventUpdate | `Minecraft.rightClickDelayTimer`[priv] set to 0 or decremented when holding a BlockItem and aiming at a block | none | S | P0 |
| Nuker | Range:float:6[2–10] (effective radius Range/2); Mode:{All,One hit,Bed,Egg}; NoSwing:bool:false; Blocks:blocklist (unused); Color:color:MID_GREY(rainbow) | EventMotion (pre, rotation via event), EventRender3D | `PlayerController.onPlayerDamageBlock`; CPlayerDiggingPacket START/STOP; CAnimateHandPacket; fires a synthetic `EventKeyPress(0,false,pos)`; creative mode sends START to every block; `Material.isReplaceable` (→ `BlockState.canBeReplaced`) | world 3D `box` on target (collision bbox α.4), no depth | M | P1 |
| CakeEater | No Swing:bool:true; Mineplex:bool:true | EventReceivePacket (cancel Mineplex cake chat), EventMotion @HigherPriority (pre: scan + rotate; post: use) | CakeBlock scan within reach (6 on Mineplex), `CPlayerTryUseItemOnBlockPacket(UP)`, CAnimateHand; checks MineplexFly mode | none | M | P2 |
| ServerCrasher | — | — | — | — | — | **drop (out of scope: DoS)**, not analyzed |
| NewChunks | — | EventReceivePacket, EventRender3D | treats `SChunkDataPacket.isFullChunk()==false` as "new". Non-full chunk packets were removed in 1.17, so the heuristic is dead: reimplement via fluid-flow updates in fresh chunks or palette heuristics. **Bug**: box drawn at chunkX/Z (not ×16), y 0–16 | world 3D `box`+`wire` 16³ α.1 | M | P1 |
| AntiCactus `m/world/AntiCactus` | Above:bool:true | EventBlockCollision | VoxelShapes hook: Cactus → 1×(0.9375 or 0.999)×1 box; FireBlock → near-full box → CactusBlock/FireBlock `getCollisionShape` mixin gated on the local player's EntityCollisionContext | none | S | P1 |
| Auto32k | — | onEnable, EventRender3D, EventMotion, EventReceivePacket, EventSendPacket | `PlayerController.func_217292_a` (right-click block), CEntityAction sneak, CClickWindow QUICK_MOVE, cancels SOpenWindow (hopper) and CCloseWindow, mutates `CPlayerPacket.onGround`[priv] | world 3D `box` + concentric LINE_LOOP rings | M | drop (patched 32k exploit) |

---

## 3. MISC (19 modules incl. unregistered PortalGui + 6 GamePlay modes)

| Module / display / modes | Settings | Events | Vanilla APIs / packets | Rendering | Diff | Tier |
|---|---|---|---|---|---|---|
| GamePlay `m/misc/GamePlay`, modes {Hypixel, Cubecraft, Mineplex, Miniblox, Funcraft, Jartex} | AutoL:bool:true; AutoL Mode:{Basic,Miniblox,Sigmeme,Penshen}; First character:text:""; AutoGG:bool:true; Auto Join:bool:true; Auto Join delay:float:4[1–10] | EventUpdate (timed auto-join message; cancelled if ChatScreen is open) | `sendChatMessage`, ChatScreen, NotificationManager | none | M | P2 |
| ↳ Hypixel `m/misc/gameplay/HypixelGamePlay` | FriendAccept:bool:false; Hide infos:bool:false | EventReceivePacket | SChatPacket kill parsing → AutoL; ClickEvent RUN_COMMAND "/f accept"; "play again" → auto join; STeamsPacket "team_" edit hides scoreboard info | none | M | P2 |
| ↳ Cubecraft | — | EventReceivePacket | chat parse; "playagain" ClickEvent | none | S | P2 |
| ↳ Mineplex | — | EventReceivePacket, EventLoadWorld, EventUpdate | chat parse | none | S | drop (server closed 2023) |
| ↳ Miniblox (+`gameplay/miniblox/AutoBuy`) | FriendAccept:bool:false; AutoVote:bool:true; Compatibility:bool:false; Use custom username:bool:false; Username (if custom username enabled):text:""; Mode:{Normal (1),Insane (2)}:Insane (2); AutoBuy:bool:false + 15 AutoBuy bools (armour, sword and upgrade tiers) | EventLoadWorld, EventMotion, LivingDeathEvent, EventReceivePacket | Miniblox is a browser game (miniblox.io). Java reaches it only through a third-party WebSocket↔Java "translation layer" proxy. AutoBuy sends shop chat commands | none | M | P2 |
| ↳ Funcraft | — | EventReceivePacket | French kill messages | none | S | P2 (verify server alive) |
| ↳ Jartex | — | EventReceivePacket | §-coloured kill messages, "Play Again?" | none | S | P2 |
| ChatCleaner | — | EventReceivePacket | cancels SChatPacket matching 2b2t-style spam lists → `ClientReceiveMessageEvents.ALLOW_GAME/ALLOW_CHAT` | none | S | P1 |
| ChatFilter | Miniblox mode:bool:false | EventSendPacket | rewrites `CChatMessagePacket.message`[priv]: inserts U+F8FF (or "\") after the first char of each word. Modern chat is signed, so rewrite before signing (`ClientSendMessageEvents.MODIFY_CHAT`) | none | M | P2 |
| FakeForge | Client Brand:text:"fml,forge" | none (vanilla hook) | `ClientBrandRetriever.getClientModName`. Modern brand goes in the configuration-phase BrandPayload, and Forge detection uses handshake markers | none | S | P2 |
| GameIdler | — | EventRender2DOffset | GLFW focus → `MainWindow.setFramerateLimit(5)` | none | S | drop (vanilla has an Inactivity FPS Limit option) |
| Jargon | Jargon:mode:{Excuse,Techincal,Audio} | onEnable | sends one random sentence via `sendChatMessage` | none | S | P2 |
| Murderer | GUI:bool:true; Chat Message:bool:true (no-op, commented out) | EventReceivePacket (SEntityEquipmentPacket with sword ⇒ murderer; SRespawn resets), EventRender2DOffset | fetches avatar over HTTP from crafatar.com and loads it with Slick `TextureLoader` on a worker thread (GL-context bug) → use PlayerFaceRenderer + PlayerInfo skin | HUD (window px) bottom-right: `rect`, `img`, `ttf` | M | P2 |
| NickNameDetector | — | EventUpdate | `hasCustomName` on players → chat line **every tick** (spam bug) | none | S | P2 |
| Spammer | Message:text:"Use Sigma Client, it's free ! %r"; Messages delay:float:3[0.1–10 s] | EventUpdate | `sendChatMessage` | none | S | drop (abusive chat spam) |
| StaffRepealer | — | EventUpdate (on Hypixel: `sendSettingsToServer` every tick), EventReceivePacket (SPlayerListItem → sleep 2s, log) | — | none | S | drop (no function; per-tick packet spam) |
| Unstuck | Flags:float:5[2–20] | EventMove, EventLoadWorld, EventMotion(pre), EventReceivePacket | counts airborne SPlayerPositionLook setbacks, then cancels further setbacks and movement packets for 60 ticks | none | M | P2 |
| AntiLevitation | — | EventUpdate | `removeActivePotionEffect(LEVITATION)` client-side | none | S | P1 |
| NoteblockPlayer | Song:mode:(files in `<clientDir>/nbs`, scanned in the constructor) | EventMotion (tune and play with rotation packets), EventRender3D, EventReceivePacket (SPlaySoundEffect/SPlaySound → learn pitch), onEnable (load NBS) | NoteBlock / NoteBlockInstrument; CPlayerTryUseItemOnBlock (tune), CPlayerDigging START (play), `CPlayerPacket.RotationPacket`; NBSFileReader; survival only | world 3D GL_LINES eye→noteblock | L | P1 |
| PacketEssentials (@InDevelopment) | — | EventReceivePacket | cancels particles, boss bar, objectives, **all** SEntityMetadata, armour-stand/giant spawns | none | S | drop (breaks the game) |
| PacketDumper "Packet dumper" | — | EventSend/ReceivePacket, EventWritter | FileWriter `<clientDir>/latest_packets.txt` | none | S | P1 (dev tool) |
| PortalGodMode | — | EventReceivePacket | meant to cancel CConfirmTeleportPacket (C→S) but listens on receive, so it never fires (→ ServerboundAcceptTeleportationPacket) | none | S | P2 |
| DebugSpeed | — | EventUpdate | prints the speed multiplier vs vanilla walk/jump; `timer.timerSpeed`[priv], `jumpTicks`[priv] | none | S | P2 (dev) |
| AutoReconnect | One time:bool:false; Reconnect button:bool:true | EventLoadWorld (store ServerData) | hooks `DisconnectedScreen` (button) and `ClientPlayNetHandler.onDisconnect` (auto reconnect, optional self-disable) → `ScreenEvents.AFTER_INIT` + `ConnectScreen.startConnecting` | none | M | P0 |
| PortalGui (**not registered**) | — | EventUpdate | `inPortal=false` → `Entity.portalProcess`[priv]; check whether modern vanilla still closes screens in portals | none | S | P1 |

---

## 4. GUI (11 JELLO + 2 CLASSIC)

| Module / display | Settings | Events | Vanilla APIs | Rendering (old → new) | Diff | Tier |
|---|---|---|---|---|---|---|
| ActiveMods (jello) `m/gui/jello/ActiveMods` | Size:mode:Normal{Normal,Small,Tiny}; Animations:bool:true; Sound:bool:true (toggle click, read by `Module.setEnabled`) | EventRenderGUI (pre/post around the sidebar: pushes the scoreboard down on overlap), EventRender2DOffset | Scoreboard objective and sorted scores; `IngameGui.overlayDebug.debugInfoRight`[priv]; hideGUI / showDebugInfo | HUD (window px), top right: `ttf` Light20/18/14 right-aligned, `img` shadow.png tinted per row, GL push/scale animation (150ms, easeInOutQuad), sorted by text width | M | P0 |
| BrainFreeze | — | none | read by ClickGuiScreen (snow effect) | via ClickGUI | S | P0 |
| Compass | — | EventRender2DOffset | yaw | HUD top-centre strip: `img` shadow.png, `ttf` Medium40 (N/E/S/W), Light25 (NE…), Light18 (degrees), `rect` ticks, edge alpha fade | S | P0 |
| Coords | — | EventUpdate (motion-triggered animation), EventRender2DOffset @LowestPriority (draws at `yOffset`) | position | HUD: two-pass `ttf` (Light18_1 black shadow + Light18), GL scale animation (easeOutBack) | S | P0 |
| InfoHUD "Info HUD" | Cords:mode:Normal{None,Normal,Precise}; Show Player:bool:true; Show Armor:bool:true; Move chat up:bool:true | EventRenderChat (−40px), EventRender2DOffset | `EntityRendererManager.renderEntityStatic(mc.player)` with fixed rotation (like the inventory screen); armorInventory, damage / maxDamage; shifts up 105px while MusicManager plays | HUD bottom-left: entity-in-GUI, `item` 32px, durability `rect`, `ttf` Medium20 → GuiGraphics entity PiP (`renderEntityInInventory`) | M | P0 |
| KeyStrokes | — | EventRender2DOffset (stacks, `addOffset(160)`), EventKeyPress (ripple on release) | `KeyBinding.keyCode`[priv], `isKeyDown`; GuiManager blur flag | HUD: `blur` region, `rect` fills (pressed / idle colours), `shadowFrame` r10, `ttf` Light18, expanding `arc` ripple clipped by `scissor` (300ms) | M | P0 |
| MiniMap | — | EventLoadWorld, EventUpdate (rebuild a 160×160 RGB buffer from 10×10 chunks), EventRender2DOffset @HigherPriority (`addOffset(160)`) | heightmap WORLD_SURFACE, `WaypointsManager.getWaypointHeight` (map colour + height shading), chunk loaded check | HUD 150×150: `rect` bg, `bufimg` (texture upload every frame), rotated by −yaw, `scissor`, `ttf` "^" arrow, `edgeShadow` + `shadowFrame` → DynamicTexture/NativeImage updated on change + rotated blit | L | P1 |
| MusicParticles | — | EventRender2DOffset | MusicManager `visualizerData` / `amplitudes` (FFT) | HUD: up to 40 `img` particle.png, hue cycling, scaled about screen centre | M | P1 |
| RearView | Show in GUI:bool:false; Smart Visibility:bool:false (detection commented out, so it hides the view); Size:int:400[120–1000] | EventUpdate (FBO resize), EventRender2D (second world render), EventRender2DOffset (blit) | own Framebuffer; `GameRenderer.renderWorld` with yaw+180, fov 114, `renderHand=false`, `entityOutlineFramebuffer=null`[priv] | offscreen **second world render** to texture + raw GL ortho/viewport blit, `shadowFrame`, bezier slide animation → needs a second-camera render target (very hard with the 1.21.9+ extract/submit frame graph) | L | P1 |
| ShulkerInfo | — | EventMouse (scroll), EventRender3D, EventRenderShulker | ItemEntity with ShulkerBoxBlock; `ContainerScreen.hoveredSlot`[protected]; BlockEntityTag NBT (→ `DataComponents.CONTAINER`); `KeyBinding.pressed`[priv] to consume use-key → `Peek.peekContainerItem`; FontRenderer tooltips | world: `bb3d` content grid above dropped shulkers + `box`/`wire` when aimed (≤5m). Screen: grid of `item` icons + counts + tooltip rects scaled by guiScale → Fabric `TooltipComponentCallback` + ClientTooltipComponent. **Bug**: early `return` on the first non-shulker ItemEntity | L | P1 |
| TabGUI (jello) `m/gui/jello/TabGUI` (+`tabgui/Class8224` animation state) | — | EventRender2D (register blur region), EventRender2DOffset (draw at `yOffset`), EventRender3D (sample colours), EventKeyPress (arrows/enter) | `Minecraft.getFps` (smoothing), GuiManager HQ blur flag | HUD: `blur`, rects and gradients tinted from `pix` (glReadPixels of the framebuffer), shadow edge `img`, `ttf` Light20/Medium20, `scissor` → drop pixel sampling or use async readback | L | P0 |
| TabGUI (classic) `m/gui/classic/TabGUI` **CLASSIC** | — | EventUpdate, EventRender2DOffset, EventKeyPress | — | HUD: `renderCategoryBox`, `drawRoundedRect2` (plain rect), `scissor`, `ttf` | M | P0 |
| ActiveMods (classic) `m/gui/classic/ActiveMods` (+`SortBySuffix`) **CLASSIC**, cat RENDER | Outline:mode:All{All,Left,Right,None}; Animation:mode:Smooth{Smooth,Slide,Both,None}; Sound:bool:true | EventRender2DOffset | — | HUD right: black α150 `rect`, rainbow HSB side bars, `ttf` SF-UI-Display-Bold 18/16, `scissor` slide | M | P0 |

---

## 5. Command system

**Current design** (`managers/CommandManager`, `command/Command`):
- Hooks **EventSendPacket**. A `CChatMessagePacket` starting with `"."` is cancelled and dispatched; `".."` rewrites to a literal message starting with ".". `CTabCompletePacket` starting with "." is cancelled, so there are no suggestions.
- Args are `ChatCommandArguments` (TEXT/NUMBER typing). Usage text is `registerSubCommands` labels. Errors are thrown as `CommandException` and printed with usage.
- Output goes through `MinecraftUtil.addChatMessage` with a `§f[§6Sigma§f]§7` prefix (indented on later lines).
- `CommandManager.runRunnable` queues actions for the next `EventUpdate`, for example opening a screen after chat closes.

| Command (`command/impl/*`) | Syntax (aliases) | What it does | MC APIs (MCP) | Diff | Tier |
|---|---|---|---|---|---|
| Help | `.help [page\|command]` (alias `vc`, which collides with VClip; VClip wins) | paginated list with descriptions and options | — | S | P0 |
| Toggle | `.toggle <module>` (`t`) | toggles a module (name match ignores spaces) | — | S | P0 |
| Bind | `.bind` → opens KeyboardHolder keybind GUI; `.bind <mod>` shows the bind; `.bind <mod> <key\|none>` sets or clears it | | `InputMappings.Input.REGISTRY` "key.keyboard.*" → `InputConstants` | S | P0 |
| Config | `.config load\|save\|remove\|list <name>` (`configs`,`profiles`,`profile`) | profile management | ProfileManager | M | P0 |
| Friend | `.friend add\|remove\|list\|clear <name>` (`friends`,`f`) | FriendManager | — | S | P0 |
| Enemy | `.enemy add\|remove\|list\|clear <name>` (`enemies`,`target`) | FriendManager enemy list | — | S | P0 |
| Panic | `.panic` | replaces or creates a "Panic" profile with empty JSON and loads it (disables everything) | — | S | P0 |
| ClearChat | `.clearchat` (`cc`,`chatclear`) | clears chat client-side | `NewChatGui.clearChatMessages(true)` → `ChatComponent.clearMessages` | S | P0 |
| Peek | `.peek` (`shulker`) | opens a client-side ShulkerBoxScreen from the held container item; also used by ShulkerInfo | `ShulkerBoxContainer(-1,…)`, BlockEntityTag NBT (→ `DataComponents.CONTAINER`) | M | P1 |
| VClip | `.vclip <offset>` (`vc`) | local teleport by feeding a fake `SPlayerPositionLookPacket` to `handlePlayerPosLook` | → `LocalPlayer.setPos` | S | P1 |
| HClip | `.hclip <offset>` (`hc`) | same along yaw | same | S | P1 |
| EntityDesync | `.entitydesync dismount\|remount` (`vanish`,`riderdesync`) | client-only `stopRiding` / `startRiding` | `Entity.addedToChunk`[priv] | S | P1 |
| Enchant | `.enchant <id> <level>` | creative: enchants a copy of the held item and sends a creative-slot packet | `Registry.ENCHANTMENT` (→ dynamic registry lookup), CCreativeInventoryActionPacket | M | P1 |
| Damage | `.damage <hearts>` (`dmg`) | self-damage through a fall-packet loop of PositionPacket ±0.06 | CPlayerPacket.PositionPacket | S | P2 |
| TP | `.tp <name>` (`teleport`) | `util/game/world/pathing/PlayerFinder`. On Hypixel: offset packets + spectate/abilities trick. Elsewhere: PathFinder + packet teleport incl. vehicles (CMoveVehicle, CSteerBoat, CInput) | many C-packets | L | P2 |
| Insult | `.insult` | posts a random insult in public chat | `sendChatMessage` | S | drop (abusive) |
| KillPotion | `.killpotion` | creative: splash potion with Instant Damage amplifier 125 via creative-slot packet | CCreativeInventoryActionPacket, CustomPotionEffects NBT | S | drop (griefing) |
| HighDPI | `.highdpi` (`hidpi`) | toggles the macOS Cocoa HiDPI flag (needs restart) | — | S | drop (obsolete) |

**Recommendation: keep the custom "." prefix, implement it with Brigadier internally.**
1. Intercept at the chat-input layer with Fabric `ClientSendMessageEvents.ALLOW_CHAT`, which cancels and dispatches. Use `MODIFY_CHAT` for the `..` escape. Modern `ServerboundChatPacket` is a signed record, so packet-level rewriting is wrong.
2. Parse with a **private** `CommandDispatcher<SigmaSource>` so we get typed arguments (module, key, profile and player-name argument types), generated usage and suggestions.
3. Add "." suggestions by mixin into `CommandSuggestions` (ChatScreen) when the input starts with ".".
4. Do **not** register top-level `ClientCommandManager` (Fabric `ClientCommandRegistrationCallback`) literals. `/tp`, `/enchant` and `/damage` collide with vanilla server commands, and top-level client commands are merged into the server tree's suggestions. If wanted, mirror the same tree under a single `/sigma …` client command for discoverability.
5. Keep a next-tick runnable queue for opening screens.

---

## 6. Counts

| Category | Rows (modules + modes) | S | M | L | n/a | P0 | P1 | P2 | drop |
|---|---|---|---|---|---|---|---|---|---|
| Render | 30 (23 + 7 modes) | 15 | 9 | 6 | 0 | 17 | 11 | 1 | 1 |
| World | 27 (13 + 14 modes) | 15 | 11 | 0 | 1 (ServerCrasher) | 1 | 7 | 14 | 5 |
| Misc | 25 (19 + 6 modes) | 17 | 7 | 1 | 0 | 1 | 5 | 14 | 5 |
| GUI | 13 | 3 | 6 | 4 | 0 | 9 | 4 | 0 | 0 |
| **Modules + modes total** | **95** | 50 | 33 | 11 | 1 | 28 | 27 | 29 | 11 |
| Commands | 18 | 14 | 3 | 1 | 0 | 8 | 5 | 2 | 3 |

**Drop list (11 modules/modes + 3 commands):**
- ServerCrasher (DoS)
- Disabler: TP, Miniblox Desync, VerusTest
- Auto32k
- FPSBooster, GameIdler
- GamePlay/Mineplex
- Spammer, StaffRepealer
- PacketEssentials
- Commands: Insult, KillPotion, HighDPI

---

## 7. Render primitives required (defines the render API)

### 2D (HUD / GUI)
On 1.21.6+ these go through `GuiGraphics` → `GuiRenderState`. Custom elements need custom `RenderPipeline`s submitted as GUI elements.

1. **Solid rect** (alpha). Everywhere.
2. **Rect outline / bordered rect**. TwoDESP, classic ActiveMods.
3. **Gradient quad** (per-corner colours). TabGUI, health bars.
4. **Rounded rect, true radius**. Currently fake (rects + `GL_POINT_SMOOTH` dots, and points no longer exist), so this needs an SDF fragment shader. Used by NameTags, KeyStrokes, Murderer, ClickGUI.
5. **Circle / filled arc / ripple**, and a **triangle**. KeyStrokes ripple, TabGUI, Compass ticks. SDF or tessellated fan.
6. **Tinted textured quad with UV sub-rect + nearest/linear filter**. Replaces the Slick2D `Texture`, so assets must be loaded as MC textures. Assets: shadow*.png, particle.png, dvd.png, icons, avatars.
7. **8/9-slice drop-shadow frame** (`shadowFrame`, `edgeShadow`, `floatPanel`). The signature Jello look.
8. **Custom-font text**: JelloLight 14/18/20/25, JelloMedium 20/40, SF-UI-Display-Bold 16/18, with anchoring, alpha and shadow pass. Use the vanilla `ttf` font provider (resource-pack fonts plus Style font id) or our own glyph-atlas pipeline. Also vanilla Font for tooltips.
9. **Item icon at arbitrary size** (16→32/45px) + durability bar. InfoHUD, ShulkerInfo, NameTags.
10. **Entity model in HUD**. InfoHUD (`renderEntityInInventory`-style PiP).
11. **Scissor stack** with GUI→framebuffer scaling.
12. **Regional framebuffer blur** (gaussian radius ~35, scissor-composited). KeyStrokes, jello TabGUI. Vanilla `blurBeforeThisStratum` is full-screen only, so this needs a custom pipeline that samples a blurred copy.
13. **Dynamic CPU-written texture** (RGB, updated per change). MiniMap → DynamicTexture/NativeImage.
14. **2D transform stack** (translate/scale/rotate about a pivot) for animations and MiniMap rotation. 1.21.6+ GUI pose is `Matrix3x2f`.
15. **World→screen projection** from captured camera view and projection matrices (CPU). TwoDESP; recommended for NameTags, Waypoint labels and ShulkerInfo previews.
16. *(optional)* **Screen colour sampling**, async readback. Jello TabGUI only; candidate to drop.
17. *(P1, hard)* **Offscreen second-camera world render to texture**. RearView.

### 3D (world)
Submit from a world-render hook with camera-relative coordinates, through custom RenderPipelines (no glBegin, glLineWidth or fixed-function state).

18. **Filled box** (alpha, depth-test on/off variants). ESP, Search, NewChunks, Nuker, ChestESP, Projectiles, Auto32k.
19. **Outlined/wire box** with width (lines pipeline; width is a pipeline/vertex parameter).
20. **Polyline / line strip with per-vertex colour and alpha**. Breadcrumbs, Projectiles (two passes, widths 10 and 2).
21. **Tracer line from a view-anchored point to a world point**, gradient alpha. Tracers, NoteblockPlayer.
22. **World circles and fans**: disc, ring LINE_LOOP, arbitrary triangle meshes (plumbob, waypoint diamond).
23. **Billboarded 2D panel in world** (rect, shadowFrame, custom text, item icons, images; see-through). NameTags, Waypoints, ShulkerInfo. Alternatively use #15 and draw in the HUD.
24. **Billboarded textured sprite** (shadow.png halo behind entities). Shadow / BoxOutline ESP.
25. **Entity outline / glow with custom colour**. Vanilla outline post chain, driven by `shouldEntityAppearGlowing` + team colour (VanillaESP, ShadowESP replacement).
26. **Outer-outline of boxes** (old stencil trick). BoxOutline ESP, Outline ChestESP. Use the outline post-effect on our own geometry, or a screen-space edge shader; stencil is not part of the standard pipeline set.
27. **Batched / persistent geometry for thousands of boxes** (cached per-chunk buffers). Search, XRay-style overlays.
28. *(L)* **Entity re-render with colour override / wireframe ("chams")**. Old ShadowESP polygon-mode pass; replace with #25.

Shared utilities: partial-tick entity interpolation, camera position, and an ARGB colour helper (`applyAlpha`, HSB rainbow, colour lerp).

---

## 8. Modules that need special hooks (module → events / vanilla injection points)

Plain tick/packet/HUD/world-render listeners are omitted.

**Render**
- **CameraNoClip** → `Camera.getMaxZoom`
- **FPSBooster** → `EntityRenderDispatcher.shouldRender`
- **ItemPhysics** → ItemEntityRenderer render/state
- **LowFire** → EventRenderFire (ScreenEffectRenderer.renderFire)
- **NoHurtCam** → `GameRenderer.bobHurt`
- **AntiBlind** → fog / nausea (effect removal now)
- **Fullbright** → LightTexture / gamma clamp
- **XRay** → EventRenderBlocks (`shouldRenderFace` + Sodium) + chunk rebuild
- **Cape** → EventRenderCapeLayer + cape texture on `getSkin`
- **Streaming** → EventGetLocationSkin + EventReplaceText
- **NameProtect** → EventReplaceText (StringDecomposer)
- **NameTags** → EventRenderNameTag (suppress vanilla tag) + furnace packet tracking
- **ShadowESP** → EventRenderEntity, EventRenderNameTag
- **VanillaESP** → `Minecraft.shouldEntityAppearGlowing` / `Entity.getTeamColor`
- **Freecam** → EventRenderEntity, EventPushBlock, EventKeyPress/EventMouseHover, EventJump, EventMotion, EventRenderFire, EventRender2D (per-frame camera); better as a Camera.setup + input mixin
- **Search, NewChunks, Waypoints** → chunk/entity packet streams
- **TwoDESP** → EventRender3D matrix capture + EventRender2DCustom

**World**
- **AntiCactus** → EventBlockCollision (`getCollisionShape`)
- **Timer, DebugSpeed** → DeltaTracker.Timer
- **FastPlace** → `Minecraft.rightClickDelay`
- **FastBreak** → `MultiPlayerGameMode.destroyProgress/destroyDelay`
- **Nuker, CakeEater, Auto32k, NoteblockPlayer, Disabler modes** → EventMotion (rotation/position spoof in `sendPosition`)
- **FakeLag, Disabler, Unstuck** → EventSendPacket cancel/queue + no-event resend path

**Misc**
- **AutoReconnect** → DisconnectedScreen init + `ClientPacketListener.onDisconnect`
- **FakeForge** → `ClientBrandRetriever.getClientModName`
- **ChatFilter** → pre-sign chat modify
- **ChatCleaner** → incoming chat filter
- **PacketDumper** → EventWritter (shutdown)
- **PortalGui** → portal screen-close logic

**GUI**
- **ActiveMods (jello)** → EventRenderGUI (sidebar offset) + toggle-sound in `Module.setEnabled`
- **InfoHUD** → EventRenderChat (chat y offset)
- **ShulkerInfo** → EventRenderShulker (after screen render; becomes a tooltip component), EventMouse (scroll), use-key consumption
- **KeyStrokes, jello TabGUI, classic TabGUI** → EventKeyPress (raw key press/release)
- **RearView** → EventRender2D (pre-world second render) + framebuffer and outline-FB swap
- **jello TabGUI** → EventRender3D colour sampling, EventRender2D blur region
- **BrainFreeze** → ClickGuiScreen flag
- **Coords, KeyStrokes, MiniMap, TabGUI** → EventRender2DOffset `yOffset` stacking (needs a HUD layout manager)
- **MusicParticles, InfoHUD** → MusicManager state

**Commands** → chat-input interception (`ClientSendMessageEvents`) + chat-suggestion mixin.

---

## 9. Bugs and quirks found (fix while porting, do not copy)

- **NewChunks**: draws boxes at chunk coordinates instead of ×16, and the detection heuristic is dead since 1.17.
- **FastBreak**: zeroes break progress every tick.
- **Timer**: defaults to 0.1.
- **Nuker**: the effective radius is Range/2, and its Blocks list is unused.
- **PortalGodMode**: listens to the wrong packet direction.
- **Search**: changed chunks are never rescanned; world reads happen off-thread.
- **ShulkerInfo**: early `return` in the entity loop.
- **NickNameDetector**: posts to chat every tick.
- **TwoDESP**: builds an HP string that is never drawn.
- **Hypixel disabler**: reads an unregistered "Instant" setting.
- **TP disabler**: passes X as Z.
- **Projectiles**: one gravity value for every projectile type.
- **Murderer**: creates a GL texture off the render thread.
- **Help / VClip**: both use alias `vc`.
- **GamePlay**: registered twice.
- **PortalGui**: never registered.
- **RearView**: "Smart Visibility" is dead code that hides the view.
- **Fullbright**: the second mode branch is unreachable.
- **External HTTP calls** to reconsider:
  - `api.ashcon.app` from NameTags mob-owner lookup.
  - `crafatar.com` from Murderer avatars.

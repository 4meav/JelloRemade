# 05 – Infrastructure, managers, shared utils and libraries

**Source: upstream origin/main f07acc6b (+ local-only extras noted)**. Line and file counts below come from the upstream snapshot (`SigmaRebase-upstream`, 2025-07-31). The local checkout `D:\Projects\SigmaRebase` is 724 commits behind upstream, and §7 covers what exists only there.
Target: Fabric mod, Minecraft 26.x, Mojang names, Java 21+/25. In the tables, "→" means "becomes, in the port".

Upstream code size: `com/mentalfrostbyte` 682 files / 70.9k lines. Vendored trees: `net/optifine` 448/65.7k, `net/sourceforge` (JAAD) 238/43.6k, `org/newdawn` 33/6.5k, `com/mojang` 12/4.5k, `de/florianmichael` 23/1.6k, `net/minecraftforge` 20/0.25k, `team/sdhq` (event bus) 7/0.2k. The patched vanilla tree `net/minecraft` is 3,406 files / 484k lines.

---

## 1. Bootstrap, lifecycle and persistence

### 1.1 Lifecycle (upstream `Client.java`, 180 lines; singleton `Client.getInstance()`, `implements MinecraftUtil`)

| # | Hook site in the 1.16 fork | What happens | Fabric 26.x mapping |
|---|---|---|---|
| 1 | `Minecraft.<init>` L500. Runs after the window, TextureManager, WorldRenderer and ParticleManager are created, and before `IngameGui` and the first screen. | `Client.start()`:<br>1. `mkdirs sigma5/`, then `config = FileUtil.readFile(sigma5/config.json)`. A missing file sets `FileUtil.freshConfig=true`.<br>2. `JelloAI.init()` loads `jelloai_weights.dat`, deletes `jelloai_training.dat`, and starts a daemon training thread.<br>3. `GuiManager` creates GLFW cursors and computes `scaleFactor`.<br>4. Managers start in this order: `BotManager` → `ViaManager` → `CommandManager` (18 commands) → `FriendManager` (reads `friends`/`enemies`) → `MusicManager` (reads `music`; if yt-dlp is missing it starts a **download thread from GitHub**) → `SoundManager` → `NotificationManager` → `AccountManager` (reads `alts.json`) → `PlayerStateTracker` → `WaypointsManager` → `BlurEngine` → `MinerTracker`.<br>5. Sets the GLFW title to "Sigma 5.1.0". | `ClientModInitializer` runs inside `Minecraft.<init>` **before the window exists**, so split the work. In `onInitializeClient`, do the pure-data parts: file I/O, manager construction, event registration. Do the GLFW/GL parts (cursors, textures, title, blur) at the tail of the `Minecraft.<init>` mixin or in `ClientLifecycleEvents.CLIENT_STARTED`. |
| 2 | `Minecraft.<init>` L514 | `ViaMCP.create()` creates the ViaLoadingBase run dir `./ViaMCP/` | Drop. ViaFabricPlus initialises itself. |
| 3 | L543 | The window title depends on `clientMode` | Mixin `Minecraft#createTitle` |
| 4 | `displayGuiScreen` L876 → `GuiManager.handleCurrentScreen()` | While `clientMode==INDETERMINATE`, any screen is replaced by `SwitchScreen` (the Jello / Classic / NoAddons picker). **The mode is not persisted**, so the picker appears on every launch. | `Minecraft#setScreen` mixin or `ScreenEvents`. Consider persisting the mode. |
| 5 | `SwitchScreen` → `Client.setupClient(mode)` | 1. `moduleManager = new ModuleManager(); reset()`.<br>2. Classic: `guiManager.useClassic()` + `Discord_ClearPresence`. Jello: `useJello()` + `initRPC()`.<br>3. `register(mode)` registers 128 modules (GamePlay is registered twice), then `sortBySuffixAndRegisterEvents()`.<br>4. `loadProfileFromJSON(config)` reads `profile`, runs `ProfileManager.loadProfile`, which calls `moduleManager.load(modConfig)`, then `KeyManager.method13732(config)` reads `keybinds`.<br>5. `loadCurrentConfig(config)`. The name is misleading: it **writes** a `mods` snapshot into config.json, which is never read back.<br>6. `System.gc()`. | Same flow. Make it idempotent so a runtime mode switch doesn't leave the old modules registered on the bus. |
| 6 | Run loop L616/618 | `EventBus.call(new EventRunLoop())` and `guiManager.endTick()` | `ClientTickEvents.END_CLIENT_TICK` or a render-frame hook |
| 7 | L1116 | `guiManager.onResize()` re-instantiates the current Sigma screen and round-trips its UI JSON | `Minecraft#resizeDisplay` mixin |
| 8 | L1986 | `EventLoadWorld` fires on world load/unload. WaypointsManager, BotManager and ViaManager reset on it. | `ClientPlayConnectionEvents.JOIN/DISCONNECT` or a `Minecraft#setLevel` mixin |
| 9 | L1299 | `Client.shutdown()`:<br>1. `guiManager.getUIConfig(config)` saves per-screen layout.<br>2. `moduleManager.method14660(config)` puts `profile`, sets the current profile's `modConfig`, then `ProfileManager.saveAndReplaceConfigs()` **deletes every `*.profile` and rewrites them all**, then `KeyManager.getKeybindsJSONObject(config)`.<br>3. `FileUtil.save(config.json)`. | `ClientLifecycleEvents.CLIENT_STOPPING`. Use atomic writes (temp file + `ATOMIC_MOVE`). |
| – | Other `saveClientData()` calls | Profile switch (`ProfileManager.loadConfig`) and the Jello options screen | There is **no autosave**: a crash loses every change made in the session except alts (saved immediately) and waypoints (saved on world change). Add debounced autosave. |
| – | Discord RPC | `initRPC()` is called only in JELLO mode. App id `693493612754763907` belongs to the original Sigma team. Presence: state "Playing Minecraft", details "Jello for Sigma", largeImageKey `jello`. | Register our own Discord app id (see §4) |

Every root path is **relative to the CWD** (`new File("sigma5")`, `new File("jello")`, `new File("ViaMCP")`). On Fabric, resolve against `FabricLoader.getInstance().getGameDir()` and keep the `sigma5/` name so existing users' configs keep working.

### 1.2 Files read and written

| Path (game dir) | Format | Writer | Reader | Compat notes |
|---|---|---|---|---|
| `sigma5/config.json` | JSON object. Upstream writes Gson pretty-print; local writes compact org.json style. Same schema. | `Client.shutdown/saveClientData`; Friend/Music/Profile managers mutate it in memory | `Client.start`; `FileUtil.readFile` | Schema in §1.3. Writes are not atomic: truncate, then write. |
| `sigma5/profiles/<Name>.profile` | JSON `{name, modConfig:{mods:[…]}}`. **The file name wins over `name`.** | `ProfileManager.saveAndReplaceConfigs` (delete-all + rewrite), `saveConfig` (`.config save`, ConfigGroup GUI) | `ProfileManager.loadProfile` (all `*.profile` files) | Bundled presets exist in `src/main/resources/profiles/*.profile` (BlocksMC, Intave, Old Hypixel, Old LibreCraft, Old Mineland, Old Minemenclub, Old NoRules, Old Vulcan), but no code loads them. Online presets come from `jelloconnect.sigmaclient.cloud` (§2). |
| `sigma5/alts.json` | `{alts:[Account…]}` | `AccountManager.saveAlts()` after every add/remove/login/ban | `AccountManager.<init>` | Passwords and MC access tokens are **Base64, not encrypted**. |
| `sigma5/music/yt-dlp(.exe)` | Native executable from `github.com/yt-dlp/yt-dlp/releases/latest/download/…`, made executable on non-Windows | `MusicManager.download()` / `NetworkUtil.download` | `YoutubeDL.setExecutablePath` | Downloaded and executed without a checksum. Drop it, or make it opt-in with a user-supplied binary. |
| `sigma5/nbs/*.nbs` | Note Block Studio song (binary, standard format) | user | `NBSFileReader` (NoteblockPlayer module) | Keep as is. |
| `sigma5/latest_packets.txt` | text | PacketDumper module (dev) | – | Dev only. |
| `sigma5/jelloai_weights.dat`, `jelloai_training.dat` | Java `ObjectOutputStream` | JelloAI training thread every 30 s | `NeuralNetwork`, `TrainingManager` (training file deleted at every start) | Java deserialisation. Drop, or switch to a plain binary/JSON format. |
| `jello/maps/{local/<worldName>\|server/<ip>}/waypoints.json` | `{waypoints:[{name,color,x,z}]}` | `WaypointsManager.method29991` (on add and on world change) | `method29992` (lazy) | The ":" in `host:port` makes the directory name **invalid on Windows** (they replace only "/"). |
| `jello/maps/…/<rx>c<rz>.jmap` | Java serialisation of `writeInt(rx)`, `writeObject(HashMap<Integer, byte[768]>)`, `writeInt(rz)`. One region is 32×32 chunks; key = `(|cx|%32)*32+|cz|%32`; value = 16×16 RGB top-colour pixels. | WaypointsManager tick (every 140 ticks for far regions, and when more than 32 chunks are dirty) and on world change | `method29996` | A minimap cache, cheap to regenerate. **Don't carry it over** (world heights and MapColor have changed). |
| `ViaMCP/` (viaversion.yml etc.) | Via config | ViaLoadingBase | same | Replaced by ViaFabricPlus' own config dir. |
| classpath `/callback.html` | HTML | – | MS OAuth local callback server | Missing from resources, so the server returns an empty body. |
| `resources/changelog.json` | JSON array `{title,changes[]}` | – | ChangelogScreen | Keep as an asset. |

### 1.3 Schema sketches (for config compatibility)

```jsonc
// sigma5/config.json
{
  "profile": "Default",                  // active profile; forced to "Classic" in CLASSIC mode
  "keybinds": [ {"type":"mod","target":"KillAura","key":82},          // GLFW key codes (same space as 26.x InputConstants)
                {"type":"screen","target":"Click GUI","key":344} ],   // screen names: "Click GUI","Keybind Manager","Jello Maps","Snake","Bird","Spotlight"
  "friends": ["name1"],                  // lower-cased; FriendManager.pureTextFriends
  "enemies": ["name2"],                  // lower-cased; FriendManager.enemies (see naming trap in §2)
  "music": {"volume":50, "spectrum":true, "repeat":1},   // repeat: 0 NO_REPEAT, 1 REPEAT, 2 LOOP_CURRENT
  "guiBlur": true, "hqIngameBlur": true, "hidpicocoa": true,
  "JelloScreen" | "ClassicScreen" | "KeybindManager" | "SnakeGameScreen" | "BirdGameScreen" | "Spotlight": {
      "id":"…","x":0,"y":0,"width":?,"height":?,"index":0,"children":[ /* same shape, recursive */ ] },
  "mods": [ /* stale snapshot written by setupClient(); ignored on load */ ]
}
// sigma5/profiles/<Name>.profile
{ "name":"<Name>", "modConfig": { "mods": [ Module… ] } }
// Module
{ "name":"KillAura", "enabled":true|"false",   // Profile.disableNonGuiModules writes the STRING "false"
  "allowed":true,
  "options":[ {"name":"Range","value":4.0} ],  // value: bool | float | string | int (ColorSetting adds "rainbow":bool)
                                               // BooleanListSetting: ["a","b"]; SpeedRampSetting: [start,mid,end,max]
                                               // SubOptionSetting2: {"name","value",children:[setting…]}
  "sub-options": { "<SubModeName>": [ {"name","value"} ] } }  // ModuleWithModuleSettings; the mode itself is option "Type"
// sigma5/alts.json
{ "alts": [ { "email":"user@x or OfflineName", "password":"<base64>", "token":"<base64 MC access token>",
              "knownName":"…", "knownUUID":"8667ba71-…", "useCount":3, "lastUsed":<ms>, "dateAdded":<ms>,
              "skin":"<base64 PNG>", "bans":[ {"server":"ip","until":<ms>} ] } ] }
//   until: Long.MAX_VALUE = permanent; 9223372036854775806 = "security alert/compromised"; legacy 1 -> treated as 9223372036854775806
//   offline alt = email matches [a-zA-Z0-9_]{2,16} AND empty password (Account.isEmailAValidEmailFormat -- misnamed)
//   token alt   = token length > 100 -> User(email, uuid=password, token)
```

**Compatibility rules for the port.**
- Match modules and settings by **exact display name**: `Module.getName()` and the setting name strings, including the special mode setting `"Type"` and the `sub-options` keys.
- Read `enabled` as either a bool or a string.
- Read numbers as float.
- Treat unknown keys as ignored and missing keys as defaults. The 1.16 loader already behaves this way.
- For alts, import `email`, `knownName`, `knownUUID`, `bans`, `useCount`, `lastUsed`, `dateAdded` and `skin`. Mark Microsoft alts as "re-login required", because only a 24 h MC token or a raw password exists for them. Write a **new** v2 file that stores MinecraftAuth session JSON instead of passwords.

---

## 2. Managers

Base class `managers/data/Manager` (12 lines): `init(){ EventBus.register(this); }`. All managers are fields on the `Client` singleton. Difficulty is S/M/L as port effort.

| Manager (lines) | Responsibility | Public API used elsewhere (call count) | Events | Port notes (Fabric 26.x) | Diff. |
|---|---|---|---|---|---|
| **ModuleManager** (344) | Registers 128 modules per ClientMode, sorts them by name, keeps a `Map<Class,Module>`, and drives profile and keybind load/save | `getModuleByClass` (125, plus 19 from patched vanilla), `getConfigurationManager` (25), `getModuleMap` (14), `getKeyManager` (10), `getModulesByCategory` (8), `loadCurrentConfig` (3; actually a save), `load`, `reset`, `register`, `loadProfileFromJSON`, **`method14660`** (save-all at shutdown) | – (registers modules on EventBus; disabled modules are unregistered in `load`) | Registry is trivial. Fix the double `GamePlay` registration. Rename `method14660`→`saveAll` and `loadCurrentConfig`→`writeModules`. Keep the JSON shape. | M |
| **ProfileManager** (194) + `util/profile/Profile` (144) | Lists `profiles/*.profile`, current profile, switch, save, delete | `getCurrentConfig`, `getAllConfigs`, `getConfigByName`, `getConfigByCaseInsensitiveName`, `loadConfig`, `saveConfig`, `removeConfig`, `checkConfig`, `listOnly`, `saveAndReplaceConfigs`; Profile: `loadFromJson`, `saveToJson`, `cloneWithName`, `disableNonGuiModules`, `getModuleConfig`, `updateModuleConfig`, `getDefaultConfig` | – | Make delete-all-then-rewrite atomic, or write only dirty profiles. `Profile.disableNonGuiModules` has a bug: `getAsJsonObject("name")` on a primitive throws. `ModuleSettingInitializr.modOffsetMap` reset is vestigial. | S |
| **OnlineProfilesManager** (98) | Fetches the preset list `GET https://jelloconnect.sigmaclient.cloud/profiles.php?v=5.1.0` and `…/profiles/<name>.profile`, then merges non-GUI modules into a new Profile | Constructor (listener), `createProfileFromOnlineConfig`, static `cachedOnlineProfiles` | – | The endpoint is a third-party server we don't control. Ship the bundled `resources/profiles/*.profile` as built-in presets and drop the network fetch. Uses Apache HttpClient; switch to `java.net.http`. | S |
| **KeyManager** (102, `gui/impl/jello/KeyManager`; local name `MacOSTouchBar`) | `LinkedHashSet<Bound>` of key→module or key→screen binds; default `344`(RShift)→ClickGui on a fresh config | `method13725(key,Module)`, `method13726(key,ScreenClass)`, `method13727(target)` (unbind), `getKeybindFor`, `method13729(Module)`, `getKeybindsJSONObject`, `method13732(json)` (load), `getBindedObjects(key)`; dispatch in `ModuleKeyPress.press(key)` | registered, but no handlers | GLFW codes carry over unchanged. Hook `KeyboardHandler#keyPress` (mixin) instead of vanilla `KeyMapping`s so the existing config stays usable. Screen targets need a name→factory registry; today screens are created reflectively through `(ITextComponent)` constructors. | S |
| **GuiManager** (443) — *covered in detail by the GUI doc* | Replaces vanilla screens with Sigma screens (`replacementScreens`); redirects MultiplayerScreen→`JelloPortalScreen` and IngameMenu→`JelloOptionsButton`; queues key, mouse and char input; GLFW standard cursors; `scaleFactor`; watermark; per-screen UI JSON; blur flags | `handleScreen` (13), `getGuiBlur`/`getHqIngameBlur` (6 each), `getCurrentScreen` (5), `onResize`, `useJello`/`useClassic`, `renderWatermark`, `handleKeyEvent`, `onMouseButtonCallback`, `addTypedChar`, `endTick`, `method33455`, `method33457`, `method33465`, `method33477` (name→screen class), `getNameForTarget` | not on the bus; called directly from patched vanilla | `glfwCreateStandardCursor` needs the window (post-init). Input is better taken from the Sigma screens' own `keyPressed`/`mouseClicked`. | L |
| **AccountManager** (156) + `Account` (339), `Ban` (68), `BanListener` (182), five `sorting/*` comparators; `util/client/network/microsoft/MicrosoftLoginUtil` (354), `CookieLoginUtil` (137) | Alt list, login, ban tracking, skin heads | `updateAccount` (8), `containsAccount()` (8; current), `saveAlts` (6), `login` (3), `getAccounts` (3), `isCurrentAccount`, `removeAccount`, `removeAccountDirectly`, `getEmail`; Account: `login()`, `toJSON()`, `getName`, `getUUID`, `getBans`, `registerBan`, `getBanInfo`, `updateSkin`, `setHeadTexture` | BanListener: `EventReceivePacket` (fires on the **Netty thread**). Parses kick/disconnect text in EN/FR/DE/ES for ban durations and a hard-coded MinemenClub blacklist message. | **Login.** Today it mutates `Session.username/playerID/token` in place; this fork made those fields public and mutable. On 26.x, `Minecraft.user` is `private final User`, so you need an accessor mixin with `@Mutable`. You must also rebuild everything derived from the user: `UserApiService`, `ProfileKeyPairManager` (chat signing), `ReportingContext`, `PlayerSocialManager`. Otherwise signed chat and social features break after a switch; Meteor's `AccountUtils` shows the pattern. **Auth.** (a) `openauth` `loginWithCredentials(email,pw)` is a password grant that 2FA and Microsoft policy routinely block. (b) The browser flow `MicrosoftLoginUtil` runs: `login.live.com/oauth20_authorize.srf` (client_id `42a60a84-599d-44b2-a7c6-b00cdef1d6a2`, a third-party Azure app; redirect `http://localhost:25575/callback`, **the default RCON port**) → `oauth20_token.srf` → `user.auth.xboxlive.com/user/authenticate` → `xsts.auth.xboxlive.com/xsts/authorize` (`rp://api.minecraftservices.com/`) → `api.minecraftservices.com/authentication/login_with_xbox` → `/minecraft/profile`. It **discards the refresh token** and stores only the 24 h MC token. (c) `CookieLoginUtil` turns a Netscape cookies.txt file into a full session through undocumented `sisu.xboxlive.com` redirects. **Drop it**: it invites abuse and is fragile. **Replace** all of this with RaphiMC **MinecraftAuth** (device-code plus local-webserver flows, refresh tokens, serialisable session JSON). Offline alts use `UUIDUtil.createOfflinePlayerUUID`. Ban parsing (BanListener) is pure string logic and ports easily. Skins: `crafatar.com/skins/<uuid>` → MC `SkinManager` or keep crafatar. Slick textures → `DynamicTexture`. `finalize()` is used to release textures (deprecated for removal) → explicit release. | L |
| **BotManager** (45; local `CombatManager`) | Maintains a `bots` list using the active AntiBot technique (`AntiBotBase` 79, `IBotDetector`, `BotRecognitionTechnique`) | `isBot(Entity)` (14), `antiBot` (3, set by the AntiBot module), `bots` (2) | `EventLoadWorld`, `EventUpdate` (both `@HighestPriority`) | Pure logic over `level.players()` | S |
| **ViaManager** (358) | Not a Via loader. It is **legacy-protocol gameplay emulation** plus server-rotation rendering:<br>• 1.8: cancel stop-use, send OPEN_INVENTORY on the inventory key below 1.12, tab-complete deferral, full-block grass path, 1.5→1.8 sneak eye height, shield→sword-block visuals (`entities` list)<br>• Below 1.13 or on Hypixel: swimming pose off, **pre-1.13 water movement physics**<br>• At or below 1.12.2: fill empty chunks, boss-bar dedupe, drop SUnloadChunk on Minemen<br>• `onRenderEntity` interpolates `EventMotion._yaw/_pitch` onto the local player model (server-side rotation visuals) | `init` only. Statics `ViaManager.entities`, `field31494` (last hotbar slot), `cTabComplete`. Reads version via `JelloPortal.getVersion()` (ViaLoadingBase). | `EventStopUseItem`, `EventKeyPress`, `EventLoadWorld`, `EventRender2DOffset`, `EventBlockCollision`, `EventUpdate`, `EventSendPacket`, `EventReceivePacket`, `EventMove`, `EventRenderEntity` | **ViaFabricPlus already provides** almost every legacy fix: 1.8 water and lava movement, sword blocking, eye height, grass path, inventory-open packet. Drop those. Keep only (1) the rotation-render interpolation, moved into a RotationService, and (2) server-specific hacks behind a version query through the ViaFabricPlus API (soft dependency; fall back to native). | M (mostly drop) |
| **CommandManager** (161) + `util/command/*` | `.`-prefixed chat commands (18: VClip HClip Damage ClearChat EntityDesync Peek Insult Bind Help Friend Enemy Toggle Config Panic HighDPI KillPotion Enchant TP). `..x` sends a literal `.x`. Main-thread runnable queue. | `getCommandByName`, `getCommands`, `getPrefix` (first call returns `§f[§6Sigma§f]§7`, later calls return spaces), `method30236` (reset prefix), static `runRunnable` | `EventUpdate` (`method30237` drains runnables), `EventSendPacket` (cancels `CChatMessagePacket`/`CTabCompletePacket` that start with ".") | Intercepting at the packet level is too late on 26.x because chat is signed. Use Fabric API `ClientSendMessageEvents.ALLOW_CHAT`/`MODIFY_CHAT`. Build commands on Brigadier (MC ships it) with a client-side dispatcher; get "." suggestions through a `CommandSuggestions` mixin. Print via `gui.getChat().addMessage(Component.literal…)`. | M |
| **FriendManager** (170) | Friend and enemy name lists, lower-cased, stored in config. Pressing **pick-block** on an entity toggles friend status. | `isFriend` (7) — **actually checks ENEMIES**; used by KillAura FriendSorter to prioritise enemies. `isFriendPure` (5) — the real friend check (Aimbot, BowAimbot, InfiniteAura, InteractAutoBlock). `method27001` addFriend, `27002` addEnemy, `27003` getFriends, `27004` getEnemies, `27005` removeFriend, `27006` removeEnemy, `27007` clearFriends, `27008` clearEnemies; `saveFriends`, `saveEnemies` | `EventKeyPress` | Rename to `isEnemy` and `isFriend` and keep the config keys. Use `mc.crosshairPickEntity` and the 26.x pick-item key (`options.keyPickItem`). | S |
| **NotificationManager** (141) + `Notification` (45) | Toast stack at bottom-right: 340×64, 4 s default, eased in/out, merges by title | `send(Notification)` (28 calls / 27 files), `isRenderingNotification` (2); `getAnimation`, `method31994` | `EventRender2DOffset` (render), `EventUpdate` (expire) | The logic is S. Rendering (rounded rects, blur, Slick `Texture` icons, Jello fonts) depends on the render layer. Keep the API `send(title, desc[, ms][, icon])`. | M |
| **SoundManager** (43) | UI sounds (`activate, deactivate, click, error, pop, connect, switch, clicksound`) from `com/mentalfrostbyte/gui/resources/audio/*.mp3`, played with **JLayer on a new Thread per sound**, outside MC's volume settings | `play(name)` (11) | – | Convert the assets to OGG and register `SoundEvent`s in our namespace (`sounds.json`). Play with `SimpleSoundInstance.forUI`, which respects the master volume. Drop JLayer. | S |
| **MusicManager** (806) + `util/Thumbnails` (52; local `MusicVideoManager`) + `util/client/network/youtube/*` + `util/system/sound/*` + `util/client/music/JavaFFT` (193) | YouTube music player for 8 hard-coded playlists (Trap Nation, Chill Nation, VEVO, Rap Nation, MrSuicideSheep, Trap City, CloudKid, NCS). The audio path:<br>1. Scrapes playlist HTML (regex over `ytInitialData`) and Google video search with a Googlebot UA.<br>2. `yt-dlp --get-url -f 18` (360p MP4).<br>3. Streams it through `MusicStream`.<br>4. **JAAD** demuxes the MP4 and decodes AAC.<br>5. Plays through `javax.sound` `SourceDataLine`, bypassing MC audio.<br>6. FFT feeds the spectrum visualiser and the blurred-thumbnail "now playing" overlay.<br>Also has Windows VC++ redist (JNA registry) and Python ≥3.12 probes. | `isPlayingSong` (6), `getDurationInt` (4), `getDuration`/`isSpectrum`/`hasVCRedist`/`hasPython` (3 each), `setPlaying`, `method24322` (position), `getSongTitle`, `amplitudes`, `visualizerData`, `setVolume`, `setSpectrum`, `setRepeat`, `setDuration` (seek), `playSong`, `playNextSong`, `playPreviousSong`, `getVolume`, `getRepeat`, `getSongThumbnail`, `getNotificationImage` | `EventRender2DOffset`, `EventRenderChat` (shifts chat up 45 px), `EventRender2DCustom` (spectrum), `EventUpdate` | **Viability: poor.**<br>• HTML scraping and itag 18 are brittle; YouTube is retiring progressive formats.<br>• Auto-downloading and running an unpinned executable is a security risk.<br>• It plays outside MC volume control.<br>• Threads share an unsynchronised `ArrayList`.<br>• It's a ToS grey area.<br>**Recommend: DROP from the MVP.** Keep the UI shell and visualiser, fed by a **local-file player** (OGG/MP3 in `sigma5/music/`, decoded with MC's bundled stb_vorbis or a small decoder, output through an OpenAL source or `SourceDataLine`). Optional later add-on: yt-dlp from a user-configured path with `--flat-playlist -J` for listing and `-f bestaudio` (Opus/M4A). No JavaFX Media. | L (or drop) |
| **WaypointsManager** (464) + `Class2531` (region key), `Class7927` (region tile store), `Waypoint2` (GUI class) | Jello Maps: renders a minimap texture from top-surface colours of loaded chunks (spawns **one thread per chunk**, up to 7 per tick); region cache; waypoint list per world/server | `getWaypoints` (5), `method29990` (add), `method29991` (save), `method29993` (remove), `method29998` (world key), `method30003(ChunkPos,size)` (builds an RGB `ByteBuffer` texture), `field36375`, `getWaypointHeight` | `EventLoadWorld`, `EventUpdate` | Threads read chunk data off-thread and mutate non-concurrent `HashMap`s, so it's racy. On 26.x: `Material`/`MaterialColor` → `BlockState.getMapColor(level,pos)`; heightmap `WORLD_SURFACE`; chunk iteration via `ClientChunkEvents.CHUNK_LOAD`. Do the work on the main thread or copy the data first. Sanitise path names. The JSON waypoint file is compatible; drop the `.jmap` cache. | M–L |
| **AnimationManager** (55) | Random slow drift value, used by ParticleOverlay and BrainFreezeOverlay | `update()`, `getCurrentValue()` | – | Pure Java | S |
| **PlayerStateTracker** (101, util/…/tracker) | Counters. `getMode()` is misnamed: it is ticks since the last inventory click. `getgroundTicks`, `focusGameTicks`, `isAlive`. `getPing()` is really a **server TPS ratio** from KeepAlive intervals (15000/Δms). | `getMode` (12), `getgroundTicks` (4), `getPing`, `isAlive`, `focusGameTicks` | `EventUpdate`, `EventSendPacket`, `EventReceivePacket` | Rename the methods. Keep-alive timing is still valid. | S |
| **SlotChangeTracker** (40) | Time since `SSetSlotPacket` per slot | `method33238(slot)` (AutoArmor, AutoSoup) | `EventReceivePacket` | **Never instantiated upstream** (`Client.slotChangeTracker` is null), so AutoArmor and AutoSoup NPE on that path. Instantiate it in the port. | S |
| **MinerTracker** (438) + `Class8627`, `Class9510`/`Class2317` (path nodes) | Path follower for Jello Maps "go to"/auto-mine. Steers yaw (`getAdjustedYaw` feeds `MovementUtil`), toggles BlockFly and Fly, renders the path. | `getAdjustedYaw` (2), `init`, `method31738`–`31753` | `EventUpdatePlayerActionState`, `EventMotion`, `EventBlockCollision`, `EventSafeWalk`, `EventRender3D` | Low priority. Port after the movement and render utilities. | M |
| **JelloAI** (413) + `NeuralNetwork` (443), `TrainingManager` (213), `ReinforcementManager` (133), `RotationManager` (163), `TrainingSample` (65), `rotation/util/*` | Toy MLP that produces "human-like" KillAura rotations; trains in the background every 30 s and persists weights | `faceEntity`, `updateRotations`, `getCurrentYaw/Pitch`, `normalizeRotations`, `recordHit/Miss` (KillAura only) | – (started in `Client.start`) | Pure Java and easy to port, but of doubtful value, and it adds a thread plus Java-serialised files. Make it optional, a KillAura rotation mode only. | S (optional) |
| *(local only)* **NetworkManager** (56) | A stub of the original Sigma backend: account register, login, captcha (`Class9507`, a 5-minute challenge texture), premium redeem. Hard-coded `premium=true`. No IRC. Gates `PremiumModule`. **Removed upstream.** | – | – | Drop. No backend, no premium gating. | – |

---

## 3. Shared util inventory (prerequisites for porting modules)

"Deps" counts files that import the class, plus same-package users. Name collisions with MC classes were excluded. MC column format: 1.16 MCP name → 26.x Mojang name.

### 3.1 `util/game/player/**` — highest priority

| Class | Lines | Purpose | MC APIs touched → 26.x | Deps | Diff |
|---|---|---|---|---|---|
| `MovementUtil` | 412 | Speed get/set, strafe, direction from input, potion speed/jump boost, `setMotion(EventMove…)`, hop speeds, randomised position packets, `silentStrafe(EventMoveInput,yaw)`; consults `MinerTracker.getAdjustedYaw` | `MovementInput` fields `moveForward/moveStrafe` (21 uses) → `ClientInput`/`Input` record with `getMoveVector()`; `CPlayerPacket` → `ServerboundMovePlayerPacket` (new onGround/horizontalCollision args); `Effects` → `MobEffects` (Holder); `Attributes.MOVEMENT_SPEED`; `MathHelper` → `Mth` | **81** | M |
| `InvManagerUtil` | 387 | Slot queries, best tool, armour scoring, potion checks, raw window clicks (`CClickWindowPacket`), hotbar swaps | `ArmorItem`, `EnchantmentHelper`/`Enchantments` → data components (`EQUIPPABLE`, `ATTRIBUTE_MODIFIERS`), registry-based `Holder<Enchantment>`, `PotionContents`, `Tool`; `ClickType`; `container` → `containerMenu`; click via `MultiPlayerGameMode.handleInventoryMouseClick` (packet now carries hashed stacks) | 22 | **L** |
| `PlayerUtil` | 180 | Entity lists (`world.entitiesById`), collision-direction probing, liquid checks, entity category, BB distance; `getMobOwners(uuid)` calls `api.ashcon.app` | `ClientWorld.entitiesById` (private) → `level.entitiesForRendering()`; `VoxelShape`; `FlyingEntity`/`SlimeEntity`/`MonsterEntity` → `FlyingMob`/`Slime`/`Monster`. Replace ashcon with Mojang sessionserver or drop it. | 19 | M |
| `combat/RotationUtil` | 267 | Rotations to entity, position or vector; angle diff and wrap; raytrace check; look vector | `RayTraceContext` → `ClipContext`; `BlockRayTraceResult` → `BlockHitResult`; `Vector3d` → `Vec3` | 15 | S–M |
| `combat/CombatUtil` | 55 | Player lists, 1.8-style block/unblock packets, team checks (scoreboard colour) | `CPlayerDiggingPacket`/`CPlayerTryUseItemPacket` → `ServerboundPlayerActionPacket`/`ServerboundUseItemPacket` (sequence ids); `ScorePlayerTeam` → `PlayerTeam` | 12 | M |
| `constructor/Rotation` | 34 | Yaw/pitch value type with `of(entity, partialTicks)` | `Entity` | 9 | S |
| `rotation/RotationCore` | 5 | **Global static** server rotation state (`lastYaw/currentYaw/sYaw…`); also `EventMotion._yaw/_pitch/_prevYaw` statics | – | 4 | S (redesign as RotationService) |
| `ServerUtil` | 24 | `isHypixel/isMinemen/isCubecraft/isMineplex` by IP substring | `ServerData.serverIP` → `ServerData.ip` | 12 | S |
| `MovementHelper` | 78 | Pre-1.13 water physics helper (ViaManager only) | `Material.WATER` (removed) → `FluidTags.WATER`/`FluidState` | 1 | S (drop with ViaManager) |
| `tracker/*` | see §2 | – | – | – | S/M |
| `rotation/util/RotationHelper` and `RotationUtils` | 321 / 259 | Older or alternative rotation maths (JelloAI, some modules) | `Vec3`, `ClipContext` | 1 / 4 | S |
| `util/game/MinecraftUtil` | 23 | Interface with **constant `mc = Minecraft.getInstance()`**; `addChatMessage`, `sendChatMessage` (raw `CChatMessagePacket`) | → `gui.getChat().addMessage(Component.literal)`, `connection.sendChat()` (signed) | 27 | S |

### 3.2 `util/game/world/**`

| Class | Lines | Purpose | MC APIs → 26.x | Deps | Diff |
|---|---|---|---|---|---|
| `blocks/BlockUtil` | 514 | Placement checks, neighbour-face search (`findValidBlockCache`), rotations to a block face, block raytrace (including from `EventMotion` rotations), reach distance, positions in range, distance sort; static `mc` and `blocksToNotPlace` | `Material.isReplaceable` → `BlockState.canBeReplaced()`; `RayTraceResult` → `HitResult`; `Vector3i`; `SnowBlock`; `playerController.getBlockReachDistance` → `player.blockInteractionRange()` | **53** | **L** |
| `EntityUtil` | 234 | Target sorting by mode, swing, entity raytrace, players list, hitbox centre | `CUseEntityPacket` → `ServerboundInteractPacket`; `EntityRayTraceResult` → `EntityHitResult`; `ProjectileHelper` → `ProjectileUtil` | 11 | M |
| `PositionUtil` | 58 | Distance squared and relative positions | `BlockPos`, `Entity` | 8 | S |
| `BoundingBox` | 41 | Double-precision AABB copy | → use `AABB` | 13 | S |
| `EntityRayTraceResult` (Sigma) | 27 | Subclass of `RayTraceResult` | → `EntityHitResult` | 2 | S |
| `PositionFacing` | 7 | record(pos, dir) | – | 2 | S |
| `pathing/PathFinder` + `Path` + `BlockCache` | 226+72+14 | A* over Sigma `Vector3d` for TP-style modules (InfiniteAura, ClickTP, TP) with passability checks | `AxisAlignedBB` → `AABB`; `world.getBlockState` | 10 | M |
| `pathing/PlayerFinder` | 160 | Packet-driven teleport helper | `CPlayerPacket`, `SPlayerPositionLookPacket` → `ClientboundPlayerPositionPacket` (new `PositionMoveRotation`/relatives format) | 1 | M |

### 3.3 `util/system/**` and misc

| Class | Lines | Purpose | MC touch | Deps | Diff |
|---|---|---|---|---|---|
| `math/MathHelper` (Sigma) | 98 | Transitions, PCM↔float, FFT amplitudes, `round`, `wrapAngleTo180` | none | 10 | S |
| `math/counter/TimerUtil` | 39 | Start/stop stopwatch | none | 25 | S |
| `math/counter/Counter` | 28 | `hasElapsed(ms, reset)` | none | 1 | S |
| `math/smoothing/QuadraticEasing` / `EasingFunctions` | 21 / 44 | Easing curves (animations, notifications) | none | 20 / 13 | S |
| `math/SmoothInterpolator` | 111 | Bezier interpolation over `Vector2d` | none | 13 | S |
| `math/RandomIntGenerator` | 10 | `Random.nextInt(min,max)` | none | 3 | S |
| `math/vector/Vector3d` (Sigma) | 78 | Mutable double vector, used by pathing and events | `BlockPos`, `Vector3i` | 5 | S (→ `Vec3`) |
| `math/vector/Vector2d` | 4 | record | none | 2 | S |
| `math/vector/Vector2m` / `Vector3m` | 546 / 448 | Documented immutable vectors | none | **0 / 3** | Drop (use JOML or `Vec3`) |
| `other/GsonUtil` | 112 | `getXOrDefault` helpers | Gson (MC-provided) | 13 | S |
| `other/Pair`, `SimpleEntryPair` | 27 / 19 | Tuples | none | 1 / 4 | S (records) |
| `other/ModuleKeyPress` | 50 | Keybind dispatch (toggle module / open screen reflectively); `listen(button)` fires `EventMouseHover` | `Screen`, `StringTextComponent` | 2 | S |
| `network/ImageUtil` | 256 | AWT image ops (blur, HSB, padding, Gaussian), skin URL, `loadTextureFromURL` (Slick) | `Minecraft` | 8 | M (→ `NativeImage`/`DynamicTexture`; AWT only for offline image maths) |
| `network/NetworkUtil` | 76 | `getPlayerResponseTime`, duplicate yt-dlp downloader | `NetworkPlayerInfo` | 0 | Drop |
| `FileUtil` | 66 | JSON read/save (Gson pretty), `freshConfig` flag, **AWT `FileDialog`** for cookie files | – | 5 | S (→ NIO + atomic write; dialogs → `org.lwjgl.util.tinyfd`, which MC ships) |
| `sound/*` (`MusicStream` 122, `AudioStreamer`, `AudioProcessor`, `BasicAudioProcessor`, `MusicByteStream`, `AudioRepeatMode`) | ~220 | Music pipeline | none | 1–3 | with MusicManager |
| `util/game/sound/NBSFile`, `NBSFileReader`, `Class2121/8084/8255/9616/9705` | ~540 | Note Block Studio parser (NoteblockPlayer) | none | 1–3 | S (rename the Class* types) |
| `util/client/spam/AutoLData` | 207 | Spammer and Insult quote lists | none | 1 | S |
| `util/client/logger/TimedMessage` | 23 | Expiring message | none | 5 | S |
| `util/client/ClientMode` | 8 | enum `INDETERMINATE, JELLO, CLASSIC, NOADDONS` | none | 25 | S |
| `util/PacketCollectorUtil` | 47 | ClassGraph scan of packet classes (PacketDumper) | `IPacket` | 1 | Drop (dev) |
| `util/system/render/ScreenDimension` | 31 | w/h tuple | none | – | S |
| `module/data/ModuleSettingInitializr` | 43 | Leftover **anti-tamper thread** started from a static initialiser. Upstream it returns immediately when there's no world, and otherwise throws CME. Local version: a busy loop. | `Minecraft` | 2 | **Drop** |
| `module/data/ModuleWithModuleSettings` | 193 | "Type" mode setting with sub-modules + `sub-options` JSON | – | 32 | M (module-system doc) |

**Utils that block module porting, in this order:**
1. `MovementUtil` (81 dependents) and the `EventMove`/`EventMotion` contract (70+ users)
2. `BlockUtil` (53)
3. `InvManagerUtil` (22)
4. `PlayerUtil` (19)
5. `RotationUtil`, `Rotation`, `RotationCore` and the server-rotation state (15+9+4)
6. `CombatUtil` and `ServerUtil` (12 each)
7. `EntityUtil` (11)
8. `MinecraftUtil` (27; trivial)
9. Pure-Java helpers that port with no MC changes: `TimerUtil`, the easing classes, `SmoothInterpolator`, `GsonUtil`, `MathHelper`.

---

## 4. Third-party libraries

### 4.1 `pom.xml` (upstream) dependencies

"Sigma" counts importing files under `com/mentalfrostbyte` + `team/`. "Vanilla" counts the patched vanilla, OptiFine and JAAD trees.

| Library (version) | Used by | Sigma / vanilla files | License | On Fabric 26.x | Modern replacement |
|---|---|---|---|---|---|
| viaversion / viabackwards 5.4.2-SNAPSHOT, viarewind 4.0.9-SNAPSHOT (system-scoped jars in `libs/`) | ViaMCP; JelloPortal version picker; 19 Sigma files (protocol checks in modules); 8 patched vanilla files | 19 / 8 (+21 in ViaMCP) | GPL-3.0 | **Don't bundle** | **ViaFabricPlus** as a separate, optional mod. Read the target version through its API; return the native version when it's absent. |
| club.minnced java-discord-rpc 2.0.1 | `Client.initRPC`, `Discord_ClearPresence` | 1 / 0 | Apache-2.0 | Replace | Uses JNA plus the archived discord-rpc natives (no arm64 macOS). Use a pure-Java IPC client (e.g. a DiscordIPC fork or MeteorDevelopment discord-ipc; check its license) through `include`. Java 16+ Unix-domain sockets mean no natives. Register our own app id. |
| fr.litarvan openauth 1.1.6 | `Account.login`, `AccountManager` | 2 / 0 | MIT (check) | Replace | **RaphiMC MinecraftAuth** (LGPL-3.0, check) through `include`, plus its small HTTP dependency. |
| com.github.sapher youtubedl-java 1.1 | MusicManager | 1 / 0 | MIT | Drop | Plain `ProcessBuilder`, if the opt-in add-on is ever built |
| javazoom jlayer 1.0.1 | SoundManager | 1 / 0 | LGPL-2.1 | Drop | OGG assets + MC `SoundManager` |
| io.github.classgraph 4.8.179 | PacketCollectorUtil (PacketDumper) | 1 / 0 | MIT | Drop | – |
| org.apache.httpcomponents httpclient 4.3.3 / httpcore 4.3.2 | MicrosoftLoginUtil, OnlineProfilesManager, ThumbnailUtil, MusicManager, PlayerUtil | 5 / 0 | Apache-2.0 | Don't depend on it | `java.net.http.HttpClient` (JDK) |
| commons-codec 1.10 | Account, Ban (Base64) | 2 / 1 | Apache-2.0 | MC provides | `java.util.Base64` |
| commons-io 2.14 / commons-lang3 3.5 | IOUtils, StringEscapeUtils, RandomStringUtils | 6 / 7 | Apache-2.0 | MC provides; don't bundle | – |
| com.ibm.icu icu4j 66.1 (+ icu4j-core-mojang 51.2) | `TwoDESP` (1 Sigma file; probably a stray import) + vanilla | 1 / 2 | ICU | MC provides | `java.text` |
| gson 2.8.9 | All config I/O (47 Sigma files) | 47 / 252 | Apache-2.0 | MC provides | – |
| guava 21, fastutil 8.2.1, DFU 4.0.26, brigadier 1.0.17, authlib 2.1.28, javabridge, jopt-simple, netty-all 4.1.25, log4j 2.8.1, oshi-core 1.1, patchy, text2speech, jna 4.4 + platform 3.4, lwjgl 3.3.6 (+ openal, opengl, glfw, jemalloc, stb, tinyfd + natives) | Vanilla MCP build. Sigma uses guava (3), DFU `Pair` (2), authlib `GameProfile` (3), log4j `Client.logger` (1), JNA (MusicManager VC-redist check), **LWJGL in 80 files (GL11: 1,339 calls)** | – | various | **All provided by MC/Fabric. Never bundle.** | LWJGL GL11 calls → Blaze3D/RenderPipeline (render doc). Log through slf4j `LoggerFactory` (Fabric convention). |
| slf4j-api / slf4j-simple 1.7.32 | nothing in Sigma | 0 | MIT | **Remove**: simple would hijack MC's slf4j→log4j binding | – |
| snakeyaml 2.2, commons-compress 1.8.1, commons-logging 1.1.3, jinput 2.0.5, jutils 1.0.0 | nothing in Sigma (realms or legacy) | 0 | – | Drop | – |
| jetbrains annotations 26.0.2 | `@NotNull` (15 files) | 15 | Apache-2.0 | compileOnly | – |

### 4.2 Vendored source trees

| Tree (upstream) | Files / lines | What it is | License | Port decision |
|---|---|---|---|---|
| `de/florianmichael/viamcp` + `vialoadingbase` | 23 / 1.6k | ViaMCP 1.x: Netty pipeline injection (`MCPVLBPipeline`), `AttackOrder` fix, protocol info, platform impls; ViaLoadingBase calls `Client.logger` | GPL-3.0 | **Drop** → ViaFabricPlus |
| `org/newdawn/slick` | 33 / 6.5k | Slick-Util subset (Texture, TextureLoader, PNG decoding, `BufferedImageUtil`) used for every Sigma texture (60 Sigma files) | BSD-3 | Drop → `NativeImage`/`DynamicTexture` (render doc) |
| `net/minecraftforge` | 20 / 249 | Empty Forge interfaces (`IForgeBakedModel`, `IModelData`, `IForgeVertexBuilder`…). They exist only because the **OptiFine-patched vanilla** (12 files) compiles against them. | LGPL-2.1 | Drop |
| `com/mojang/blaze3d` | 12 / 4.5k (local: 17 blaze3d + 82 vanilla `realmsclient`, 99 in total) | **OptiFine-patched** copies of `GlStateManager` (2,424 lines, imports `net.optifine.Config/Shaders/SmartAnimations/render.Gl*State`), `GLX`, `IVertexBuilder`, plus vanilla `RenderSystem`, `MatrixStack`. Not brigadier. The realms files in local are unmodified vanilla. | Mojang / OptiFine | Drop (MC provides) |
| `net/optifine` | 448 / 65.7k | Full OptiFine source for 1.16.4: `entity` (CEM) 121, `shaders` 87, `util` 55, `expr`, `gui`, `config`, `render`, `reflect`, `http`/`player` (capes, version check). Patched into 108 vanilla files, with 125 `Reflector.Forge*` calls. | **Proprietary; redistribution not permitted** | Drop. See §5. |
| `net/sourceforge/jaad` | 238 / 43.6k | JAAD AAC decoder + MP4 demuxer (MusicManager only) | Public domain per the jaadec project (check) | Drop with music. If kept, use a Maven artifact through `include`, not 43k vendored lines. |
| `team/sdhq/eventBus` | 7 / 210 | Sigma's reflection event bus | Sigma team | Rewrite (events doc); flaws in §6 |

---

## 5. OptiFine dependency

Sigma code (`com/mentalfrostbyte`) has **zero `net.optifine` imports**. The coupling is entirely through the OptiFine-patched vanilla it hooks into.

| # | Dependency | What happens on Fabric (Sodium/Iris) | Fix |
|---|---|---|---|
| 1 | **XRay**: `EventRenderBlocks` is fired from `net/optifine/util/BlockUtils.shouldSideBeRendered(…)`, the only OptiFine→Sigma call | Breaks. No OptiFine chunk builder, and Sodium meshes chunks itself. | Mixin vanilla `Block.shouldRenderFace` and an optional Sodium `BlockOcclusionCache` compat mixin. Force a rebuild with `levelRenderer.allChanged()`. Handle AO and light (Fullbright). |
| 2 | Render hooks placed among OptiFine shader calls: `GameRenderer` has 63 OF refs around `EventRender2D` (L552) and `EventRender3D` (L878); `Minecraft`, `KeyboardListener`, `LivingRenderer`, `FirstPersonRenderer`, `IngameGui` also mix the two | Hook points move. With **Iris** shaders, world overlays (ESP, Tracers, Breadcrumbs, Projectiles, Search, NameTags) get shaded or hidden unless drawn after composite. | Render through Fabric `WorldRenderEvents.LAST`/`AFTER_TRANSLUCENT` or our own framebuffer. Test with Iris. |
| 3 | `GlStateManager` patched by OptiFine (cached alpha/blend/cull state, LockCounter) underneath 1,339 direct `GL11` calls and Slick textures | Fixed-function GL is gone in 26.x | Full render rewrite (render doc) |
| 4 | `BlurEngine` and GUI blur use a vanilla `PostChain` ("jelloblur") | Conflicts with Iris composite; Iris may disable post chains | Own blur pass with a shaders-on fallback (no blur) |
| 5 | OptiFine features the fork silently gave Sigma users: zoom key, dynamic lights, connected textures, CEM/CIT/random entities, custom sky, emissive and natural textures, smart animations, fast render/math, OptiFine capes (`s.optifine.net`), video settings UI, Lagometer, shader packs | Lost | Not Sigma's job. Recommend Sodium, Iris, Continuity, EMF/ETF, CIT Resewn, LambDynamicLights, Zoomify. |
| 6 | Forge stub interfaces and Reflector calls | Dead code | Drop |
| 7 | Licensing | OptiFine source can't be redistributed | Copy nothing from `net/optifine` |
| – | Not OptiFine but broken anyway: `Fullbright` sets `gamma=999` | 26.x `OptionInstance` validates and clamps it | Lightmap mixin or night vision |

---

## 6. Risks

### 6.1 Unmapped generated names (upstream Sigma code, 682 files)

| Kind | Unique | Occurrences | Notes |
|---|---|---|---|
| `methodNNNN` | **926** | 2,397 | managers 57, util 134, module 408, gui 382, event 9, command 15 |
| `fieldNNNN` | **949** | 5,330 | managers 42, util 87, module 321, gui 495, event 17, command 8 |
| `ClassNNNN` (referenced names) | **67** | 490 | **42 classes** still named `ClassNNNN.java` (managers 3, util 16, module 18, gui 37 referenced) |
| `varNNNN` locals | – | 18,096 | Cosmetic |
| Leftover SRG `func_*` / `field_*` | 6 / 2 | 15 / 2 | e.g. `func_241790_c_` in ViaManager |
| Files containing any generated member or class name | 328 / 682 (48%) | | Local checkout: 1,074 methods / 1,034 fields / 115 Class names (unique) |

Generated names that other code calls (rename them during the port): `ModuleManager.method14660`; `KeyManager.method13725/13726/13727/13729/13732`; `FriendManager.method27001`–`27008`; `WaypointsManager.method29990/29991/29993/29998/30003`, `field36375`; `CommandManager.method30236/30237`; `MusicManager.method24322`; `NotificationManager.method31994`; `SlotChangeTracker.method33238`; `PlayerStateTracker.method31324`–`31334`; `ViaManager.method23344/23345`, `field31494`; `GuiManager.method33455/33457/33465/33477`; `MinerTracker.method31738`–`31753` (`Class9510`, `Class2317`); waypoints `Class2531`/`Class7927`; NBS `Class2121/8084/8255/9616/9705`.

### 6.2 Reflection

- `EventBus` dispatches every event through `Method.invoke` and calls `setAccessible` on each call.
- `GuiManager` creates screens with `newInstance`.
- `ModuleKeyPress` uses `getDeclaredConstructor(ITextComponent)`.
- `KillAura` reflects on `event.getClass().getDeclaredField("yaw"/"pitch")`. Use an accessor instead.
- `PacketDumper` reads packet fields with `setAccessible`.
- `PacketCollectorUtil` uses ClassGraph.

All of these are fine on Java 21/25 for our own classes. Reflecting into MC classes needs Fabric accessors or access wideners (no `--add-opens` problem, because MC is on the classpath).

### 6.3 Static singletons and global state

- `Client.getInstance()`: 494 uses in 170 Sigma files, plus 41 from patched vanilla. Lazy initialisation, not thread-safe.
- `MinecraftUtil.mc`: an interface constant captured on first class load, so touching it from a mixin before `Minecraft` exists would capture null. There are also 17 `static Minecraft mc` fields and 345 `Minecraft.getInstance()` calls.
- Other mutable statics: `EventBus.REGISTERED_METHODS`; `RotationCore.*`; `EventMotion._yaw/_pitch/_prevYaw`; `KillAura.targetEntity` (read by `GameRenderer`); `FPSBooster.isEnabled`; `ViaManager.entities`; the `GuiManager` maps, `scaleFactor` and cursors; `Client.textureList`; `OnlineProfilesManager.cachedOnlineProfiles`; the JelloAI statics.

Port approach: one `SigmaClient` instance created in `onInitializeClient`, with services passed explicitly or behind a small static accessor. Never cache `mc` before `CLIENT_STARTED`.

### 6.4 Threading

26 `new Thread` sites in 24 files, plus 4 files using executors or CompletableFuture. The problems:

- **Packet events run on the Netty IO thread.** `EventReceivePacket` and `EventSendPacket` are fired in `NetworkManager.channelRead0` and `sendPacket`, so BanListener, ViaManager (`mc.world.getEntityByID`), trackers and modules touch the world off-thread.
  On Fabric, choose this deliberately: mixin `Connection#channelRead0` for cancel-capable early handling, but marshal world access to the main thread with `mc.execute`.
- **WaypointsManager** spawns up to 7 threads per tick that read chunks and write `HashMap`s.
- **MusicManager:**
  - The audio thread and per-frame FFT threads share an `ArrayList`.
  - It busy-interrupts the previous thread (`while(isAlive) interrupt()`).
  - It downloads yt-dlp on a startup thread.
- `SoundManager` starts one thread per click sound.
- `Account.updateSkin` uses a thread plus `ImageIO` from a URL.
- `OnlineProfilesManager` does HTTP on a raw thread.
- JelloAI runs a training daemon that writes files every 30 s.
- `ModuleSettingInitializr` is a static-initialiser thread (CPU burn in local; CME upstream).
- `EventBus` uses plain `HashMap`s and swallows `ConcurrentModificationException`.
- `finalize()` is used to queue GL texture release (deprecated for removal; finalizers run on a non-render thread).

### 6.5 Event bus flaws to fix in the rewrite

Details are in the events doc; listed here because every manager depends on the bus.

- Listeners are keyed by `Method`, so two instances of the same class overwrite each other.
- `unregister` removes the method for **all** instances.
- Only `getDeclaredMethods` is scanned, so inherited `@EventTarget`s are ignored.
- Dispatch matches the exact class only; there is no supertype dispatch.
- Listener exceptions are logged without a stack trace.

### 6.6 Native code, external processes and network

| Item | Risk | Decision |
|---|---|---|
| discord-rpc natives via JNA | No arm64 macOS; archived upstream | Pure-Java IPC |
| yt-dlp auto-download and exec | Unpinned binary from GitHub "latest"; arbitrary code execution if the download is tampered with | Drop, or opt-in with a user path |
| Windows registry probe (JNA `Advapi32Util`), Python probe (`cmd /c`, `bash -c`) | Unneeded process spawning | Drop |
| JavaFX (local pom), jtouchbar (local) | Platform natives | Drop |
| AWT (33 Sigma files: `BufferedImage`, `Color`, `FileDialog`, `Desktop.browse`) | Heavyweight AWT windows on macOS with GLFW can deadlock or crash | Headless image maths is fine. Dialogs → TinyFD; browser → `Util.getPlatform().openUri` |
| Local OAuth callback server on **port 25575** | Collides with the default RCON port; `/callback.html` is missing | MinecraftAuth flows (device code needs no port) |
| Endpoints: `jelloconnect.sigmaclient.cloud` (profiles; also SwitchScreen YouTube/Reddit/Guilded link redirects), `crafatar.com`, `api.ashcon.app`, Google search scraping, YouTube HTML scraping | Third-party servers outside our control; some are probably dead or rate-limited | Bundle the presets; use Mojang APIs; drop the scraping |
| Secrets at rest | `alts.json` holds Base64 passwords and MC access tokens | Store MinecraftAuth refresh sessions. Optionally encrypt with an OS keystore. Never store passwords. |
| Java deserialisation | `.jmap`, `jelloai_*.dat` | Drop, or use DataInput/NBT |

### 6.7 Smaller bugs worth knowing about

1. `FriendManager.isFriend` checks enemies.
2. `SlotChangeTracker` is never created, which causes an NPE.
3. `GamePlay` is registered twice.
4. `Profile.disableNonGuiModules` throws a ClassCastException.
5. Profile saving deletes all profile files first.
6. Waypoint directory names contain ":".
7. The config's `mods` snapshot is never read.
8. ClientMode is not persisted.
9. `ModuleManager.loadCurrentConfig` writes rather than loads.
10. `PlayerStateTracker.getPing` is really a TPS ratio, and `getMode` is a tick counter.
11. `Discord_ClearPresence` is called even when RPC was never initialised (Classic mode).

---

## 7. Local-only extras (`D:\Projects\SigmaRebase`, not in upstream)

These come from the user's own local commits ("added javafx, musicplayer"), plus older code that upstream has since removed or renamed.

| Item | Size | What it is | Carry over? |
|---|---|---|---|
| `xyz/devmello/player/**` | 32 files / 10.7k | MP3 player: `Player` static facade + `MP3Player` + a **vendored copy of JLayer** in `util/` (Decoder, LayerIIIDecoder, Bitstream…; LGPL-2.1). The local `MusicManager` calls `Player.play(...)` with a **hard-coded absolute path** to a test MP3 under the user's `.minecraft` folder, and `resolveAudioStream` returns a **hard-coded, expired googlevideo URL** (the yt-dlp call is commented out). The FFT visualiser is commented out. | The idea fits the recommended "local-file player". Reuse it only as a design reference. Decode MP3 with a Maven JLayer/MP3SPI artifact through `include` instead of vendored source, or prefer OGG through MC's stb_vorbis. Remove the hard-coded paths. |
| `jaco/mp3/**` | 30 / 5.8k | jacomp3player (LGPL); the old `SoundManager` builds `MP3Player` objects into a static map | No |
| `totalcross/json/**` | 18 / 5.5k | org.json fork (`JSONObject`, `JSONException2`, `CJsonUtils`) used by all local config I/O. Upstream migrated to Gson. **Same on-disk schema** (compact instead of pretty), so local and upstream configs are interchangeable. | No (Gson) |
| `com/tagtraum/**` | 89 / 19.7k | jipes audio/FFT library (LGPL-2.1) for the visualiser; upstream replaced it with `JavaFFT` (193 lines) | No |
| `com/thizzer/jtouchbar/**` + pom `jtouchbar` | 29 / 1.1k | macOS Touch Bar keybind display (`MacOSTouchBar`, which upstream renamed to `KeyManager`) | No |
| `mcp/MethodsReturnNonnullByDefault`, top-level `Play.java` | 1 + 1 | MCP annotation; scratch AAC/MP3 decode test with hard-coded local paths | No |
| pom: `javafx-media 13`, `org.json 20140107`, `jsr305`, beatunes repo, viaversion 5.2.2 / viarewind 4.0.6 from repo | – | No source imports `javafx`. It was probably meant for the openauth WebView login (`loginWithAsyncWebview`, used by local `AccountManager.cookieLogin`), but `javafx-web` is missing, so it would fail at runtime. | No |
| `NetworkManager` (premium/register/captcha stub, `Class9507`), `CombatTracker` (sets the anti-tamper flag), `ModuleSettingInitializr` **busy loop with no sleep** (burns a CPU core while in a world), `ClientLogger`, `MovementUtil2` (387), `RotationHelper` (338), `Vector2m/3m`, `ColorHelper`/`Class9291` | – | Pre-refactor versions of upstream classes | No; use the upstream versions |
| `com/mojang/realmsclient/**` | 82 | Unmodified vanilla Realms | No |

Local Sigma code size: 613 files / 61.9k lines, with 1,074 / 1,034 / 115 unique generated method / field / class names. Upstream is cleaner on every axis, so port from upstream and take only the music-player intent from local.

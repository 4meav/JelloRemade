# Visual parity tests

The new client must look exactly like the old one (Sigma Jello 5.1 on MCP 1.16.4). Screenshots
of the old client, taken under fully controlled conditions, are the acceptance gate.

| Path | What |
|---|---|
| `gallery/src/.../PrimitiveGallery.java`, `GalleryGL.java` | Primitive gallery: canonical source, byte-identical in both clients |
| `scenarios/*.txt` | Scenario scripts (DSL below), shared by both clients |
| `reference/<gpu-id>/<W>x<H>-s<guiScale>/<name>.png` | Old-client references, plus `manifest.json` (sha256, stability, env) |
| `atlas-dumps/` | Font atlases and Sigma textures exactly as uploaded by the old client, per JDK |
| `masks/<prefix>.json` | Sigma-owned area per shot prefix (`gallery/…` → `masks/gallery.json`) |
| `compare.py` | Comparator (Pillow + numpy). Run with `python -I` |
| `collect_refs.py` | Turns repeated capture runs into `reference/` and checks zero noise |
| `atlas_diff.py` | Diffs atlas dumps across JDKs |
| `new-client-run.sh` | Runs a scenario in the new client (`gradlew runClient` in capture mode) |
| `diff-new.sh <scenario>` | Captures a scenario in the new client at all four configs and diffs it against `reference/` (pass rates + heatmaps) |
| `old-client-capture.patch` | Capture mode for the old client: `git diff` of the capture fork against the upstream export |
| `output/` | Heatmaps and reports (gitignored) |

## Pass rule

Inside the mask, at least 99.95% of pixels must have a per-channel |Δ| ≤ 2, and no pixel may
have |Δ| > 16:

```
python -I tests/visual/compare.py --ref tests/visual/reference/nvidia-rtx4060ti-610.88 \
    --config 1280x720-s2 --new <new-client capture dir> [--only gallery/]
```

`--new` is a capture output dir (`manifest.jsonl` + `<name>.png`). Failing shots get
`output/<config>/<name>.heat.png`: the reference dimmed to grey, with blue for Δ ≤ 2, orange for
Δ ≤ 16, red for Δ > 16, and a magenta box around the failing pixels. `output/<config>/report.json`
holds the numbers. The exit status is 1 if any shot fails or is missing.

## Capture mode

- **Old client (capture fork):** `-Dsigma.capture=true -Dsigma.capture.scenario=<file> -Dsigma.capture.out=<dir>`.
- **New client:** `SIGMA_CAPTURE_SCENARIO=<file> SIGMA_CAPTURE_OUT=<dir>` (environment, like `CompatTestScreen`).
  Code is in `jello/debug/capture/**` and `mixin/capture/*`:
  - scenario steps run at `Minecraft.renderFrame` HEAD (not in the nested frames a world load renders);
  - the frame is read back after `GameRenderer.render`, before the swapchain blit;
  - the clock is `SigmaClock` with the same virtual source;
  - `world capture` creates the same void world through `WorldOpenFlows.createFreshLevel` (the run script deletes
    `run/saves/capture` first); the gamerules are set and `cmd` runs on the integrated server with output suppressed;
  - `backdrop true` blits the same photo as the first element of each GUI frame (`mixin/capture/GuiCaptureMixin`),
    under the HUD and the screen. The Sigma blur must blur it, as it blurs the world under a Sigma screen.
    `gallery-blur/r00` (radius 0) is pixel-exact against the old client.

  It supports the commands needed for `gallery`, `gallery-blur` and `jello-clickgui` so far, plus `enable`, `disable`
  and `notify`. Any other command fails the run (exit 3). With `SIGMA_CAPTURE_LENIENT=1`, which `diff-new.sh` sets,
  the command is logged as `[capture] SKIPPED` and the run goes on. An unsupported `open` leaves no screen, so the
  shots it affects fail the diff instead of silently showing the previous screen. Run it with `bash tests/visual/new-client-run.sh <scenario> <w> <h> <guiScale> <out>`, or capture and
  diff in one go with `bash tests/visual/diff-new.sh <scenario> [configs]`.

In the old client's capture mode:

- **Clock.** Every Sigma `System.currentTimeMillis/nanoTime`, `new Date()`, `Math.random()` and
  `new Random()` goes through `CaptureClock`. The clock is virtual: it starts at epoch
  1 600 000 000 000 and advances 16 ms per rendered frame, or stays pinned while a scenario
  holds it. Randomness is one seeded stream (`seed <n>` reseeds it). The new client's capture mode
  has the same clock (`SigmaClock`) and stream (`CaptureRunner.newRandom()`); there only the main
  menu's floating bubbles draw from it, so scenarios reseed right before `open mainmenu`.
- **FPS, ticks, toasts.** `Minecraft.getFps()` reports a fixed 62 (one 16 ms frame): TabGUI's slide
  speed depends on it. Game ticks run on real time unless a scenario says `tick-clock true` (entity
  idle animation then repeats exactly). Vanilla toasts are cleared every frame (real-time animation,
  not Sigma UI).
- **Input.** Real mouse and keyboard input is ignored. The scenario sets the mouse position and
  injects clicks, keys and typed characters.
- **Network.** The network is off: dead proxies, no Discord RPC, and the bundled head texture
  instead of crafatar avatars.
- **Run directory.** Each run starts from a fresh copy of the fixture run dir. It contains
  `options.txt` (guiScale from the run), `jello/` (default config with HQ blur on, 4 module
  keybinds + Click GUI on Right Shift, 3 offline alts, Default profile,
  `maps/local/capture/waypoints.json`). No personal data. `optionsof.txt` turns OptiFine's
  vignette off: the vanilla vignette eases 1% per rendered frame, so it depended on how many frames
  the world took to load.
- **Frame capture.** A capture reads Minecraft's main framebuffer right before it is blitted
  to the window and swapped. The image is written as an RGB PNG, and `manifest.jsonl` gets its
  name, sha256, size, GUI scale, frame number and clock. `env.json` records GL vendor/renderer/version,
  Java and OS.
- **Music player.** The 8 station tabs are built by racing threads, so their order was random per open.
  The capture fork runs the loaders inline in declaration order (Trap Nation, Chill Nation, VEVO, Rap Nation,
  MrSuicideSheep, Trap City, CloudKid, NCS), with the network off (no songs or thumbnails). The new client
  must do the same under `CaptureRunner.ENABLED` (lane MU).
- **World.** In-world shots use a void, peaceful spectator world (`world capture`, seed
  20201216, no daylight/weather cycle). The player is teleported to 0.5 80 0.5 facing south at
  noon. `backdrop true` draws the fixed photo (`Resources.backgroundPNG`, 1:1 from the top-left)
  over the world right after world rendering, before the blur pass and the HUD. No vanilla world
  pixels remain, and the blur has high-frequency input.

## Scenario DSL

One command per line; `#` starts a comment.

| Command | Effect |
|---|---|
| `mode jello\|classic` | `Client.setupClient(mode)` and show the main menu |
| `open <screen> [arg]` | Show a screen and pin the clock, with t0 = now. Screens: `none switch mainmenu changelog altmanager clickgui keyboard maps snake bird spotlight options credits`, `gallery <page>`, `gallery-blur <radius>` |
| `at <ms>` | Pin the clock to t0 + ms |
| `run <ms>` | Let the clock run (16 ms per frame) for about ms, then pin it again. Needed for chained animations |
| `mark` | t0 = now |
| `frames <n>` | Render n frames |
| `capture <name>` | Capture the next frame as `<name>.png` |
| `mouse <x> <y>` | Pin the mouse. Values are window pixels (= Sigma coordinates) or `w`/`h`/`cx`/`cy` with an optional ±offset |
| `point <text or name> [\| fx fy]` | Mouse to the visible Sigma element whose text (first) or name matches, at fraction fx, fy of its box (default centre) |
| `click [right]` | Press now, release next frame. The new client first lets one frame pass if the pointer just moved (Sigma hit-tests with the last frame's hover state; 1.16 got that frame from its tick-time input drain) |
| `bindscreen <key name> <screen name>`, `press <key name>` | Binds a key to a screen for this run; a press as the input hook reports it (runs binds) |
| `key <glfw code\|escape\|enter>`, `type <text>`, `scroll <dy>` | Injected input |
| `enable/disable <Module>`, `setting <Module>\|<Setting>\|<value>` | Module state, no sounds; the value is parsed as the setting's type. The new client also accepts 1.16 module names (legacy names) |
| `ticks <n>` | Wait for n client ticks (real time; under `tick-clock true`: run the clock n × 50 ms) |
| `tick-clock true\|false` | Game ticks (entity animation, partial ticks) follow the capture clock, frozen while it is pinned; `true` restarts the tick timer at partial tick 0 |
| `module-rows <file>\|all` | ClickGUI and TabGUI rows: only the modules named in the file (category, tab, name per line, relative to the scenario), in both clients (the new one matches legacy names too), so screenshots compare the rows both have (`fixtures/modules-jello-shared.txt`). The new client writes its extra and missing rows to `module-rows.txt`. `jello-clickgui-raw` keeps every row (report only) |
| `clock <ms>` | Pin the capture clock at EPOCH + ms: animations on absolute time (Bird's ground stripe) then match whatever the world load took. Not under `tick-clock` |
| `rerender` | Old fork: rebuild every chunk section (F3+A), since 1.16 does not re-mesh a section a setblock changed while the clock is pinned. Follow it with frames. A no-op in the new client |
| `sleep-real <ms>` | Keep rendering for ms of real time with the capture clock unchanged (wait for server commands' packets) |
| `seed <n>` | Reseed the capture random stream |
| `fakeplayer <name> <x> <y> <z> <yaw>` | Client-side remote player, fixed UUID, Steve skin in both clients (26.3: the wide Steve) |
| `notify <title>\|<text>` | Sigma notification |
| `loading <0..1>\|off` | Sigma loading overlay at a fixed progress |
| `world <name>` | Create or load the void spectator world and wait until it is ready; `world <name> normal [structures] [seed=<n>] [creative]` makes a generated one |
| `cmd </command>` | Chat command (`/tp`, `/time`) |
| `hide-gui true\|false`, `backdrop true\|false` | F1 state, photo backdrop |
| `clear-frames true\|false` | Old client: clear the framebuffer every frame while there is no world (1.16 does not; the new client always does) |
| `tree` | Log the Sigma element tree (names, text, boxes) for writing `point` lines |
| `quit` | End |

## Primitive gallery

`PrimitiveGallery` draws 9 pages: fills, circles, alpha, transforms, fonts-registry,
fonts-registry-shadow, fonts-resources, images and gradients. Each page has four 320×720
bands over black, white, mid-grey and the photo. The gallery calls only
`RenderUtil`/`RenderUtil2`/`ResourceRegistry`/`Resources` and Slick `drawString`. Blur pages
drive the vanilla blur through `RenderUtil2.blur()`/`setShaderParams(R)` over the photo backdrop,
with radii 0–20 and 35 (35 = HQ blur kernel).

The host supplies `GalleryGL`: matrix push/pop/translate/scale/rotate, `alphaFunc(func, ref)`
(which also enables the alpha test) and `textState()`. `textState()` runs before every text
draw. It turns blend on with `SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ZERO`, forgets Slick's
last-bound texture, and sets the client's texture-binding cache to 0.

This hook is needed because of two old-client behaviours:

- Slick text inherits the current blend state, and `RenderUtil.drawRect`/`drawRoundedRect`
  end with `disableBlend()`.
- `TextureImpl.bind()` skips `glBindTexture` when its static `lastBind` already matches, even
  if vanilla bound another texture since. Sigma works around this with `TextureImpl.unbind()`
  after item rendering.
- Slick binds with raw `glBindTexture`, so the 1.16 GlStateManager texture cache goes stale and the
  vanilla font (DefaultClientFont) can sample a Slick atlas.

Without the hook, labels drawn after fills come out as solid bars, and the default font draws wrong glyphs.

How each client wires it:

- **Old client (capture fork).** The fork keeps a copy at
  `src/main/java/com/mentalfrostbyte/jello/debug/capture/gallery/`.
  `com.mentalfrostbyte.capture.GalleryScreen` is a Sigma `critical.Screen` that hosts the gallery
  with an LWJGL `GL11` implementation of `GalleryGL` and is shown through `CaptureHolder`.
- **New client.** `jello/debug/capture/GalleryScreen` is the same Sigma `critical.Screen`, shown
  through `SigmaScreenHost`. Its `GalleryGL` runs on the compat layer (`compat.gl.GL11`/`RenderSystem116`).
  It compiles a copy of the two gallery files at `jello/debug/capture/gallery/`. Keep that copy
  byte-identical to `gallery/src`: `cmp` both before capturing.

## Rebuilding the old-client references

Scenarios: `gallery`, `gallery-blur`, `jello-menus`, `jello-world` (HUD, in-world ClickGUI, Jello screens) and
`jello-clickgui` (ClickGUI with no world, for new-vs-old diffs while blur and the backdrop are stubs in the new
client). Classic mode is out of scope (Jello client only).

1. Copy `..\SigmaRebase-upstream` (the read-only export) to `..\SigmaRebase-capture`.
   In the copy, run `git apply tests/visual/old-client-capture.patch`.
2. `bash capture/build.sh` compiles with plain `javac --release 17` (JDK 17). It uses jars
   from `~/.m2` and the Gradle cache (`capture/classpath.sh`), so Maven is not needed.
3. `bash capture/capture-set.sh <repo>/tests/visual/scenarios/<s>.txt` runs the scenario at
   1920x1080 and 1280x720 × GUI scale 2 and 4 × 3 repeats.
4. `python -I tests/visual/collect_refs.py <fork>/out/ref <s>` checks that the repeats are
   byte-identical and copies them into `reference/<gpu-id>/`.
5. `bash capture/atlas-dump.sh <JAVA_HOME> <dir>` dumps the atlases headlessly. Then run
   `python -I tests/visual/atlas_diff.py <dirA> <dirB>`.

## ESP: on minus off

`jello-esp` shots differ from the 1.16 references in vanilla rendering (sky, fog, the hand skin), so the whole-frame gate does not apply to them. Compare each module shot with its "off" partner instead:

    python -I tests/visual/esp_onoff.py <old dir with esp/> <new dir with esp/>

For every pair it prints the overlay pixels (|on - off| > 16) in each client, their IoU, and the share of the overlap with the same on-minus-off delta (within 16). It compares deltas, not absolute colours, because under a translucent fill the absolute colour mostly measures the sky behind it.

## Gate exceptions (integrator decisions)

Captured and compared as usual, but they don't count toward the gate:

| shots | status | why |
|---|---|---|
| `screens/maps` | intentional | the user-requested UX redesign of the maps screen |
| `menus/altmanager` | intentional | lane B's mipmapped minification keeps the empty-state hint text readable (with it off the shot passes at 99.976%) |
| `menus/altmanager_selected`, `menus/altmanager_sort_dropdown` | report-only | the skin preview uses 26.3's default skin and lighting by design |
| `menus/loading_p*` | report-only | 3–5 edge pixels (logo, bar end cap, centre mark) are known alpha-test ties, per lane B; the rest of the screen passes |
| `*_t<ms>` animation frames | report-only | animation timing; the switch-screen fade-in was the one exception (fixed) |
| `menus/mainmenu*` version text (bottom-right box) | masked | differs by design (D11), see masks/menus.json |
| `clickgui-raw/*` | report-only | all rows in both clients; the gate uses the shared rows (`module-rows`) |
| `jello-esp` | on−off only | vanilla 1.16 vs 26.3 rendering differs; compare with esp_onoff.py |

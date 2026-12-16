# Jello Studio

Instant replay, the replay library, the timeline editor and video export. Code: `jello/studio/**`, on the replay
system (`module/impl/misc/replay/**`, `mixin/replay/**`). Studio replaces the old Replays screens for every player, in
both styles (Jello 5 and Jello 6 only change the look). It runs in the Jello and Jello Legit modes; in No Addons the
keys, the HUD and the recording are off.

The old screens (`gui/impl/jello/replay/**`) are no longer opened and can be removed; `ReplaysHolder` is still what the
Keybind Manager's "Replays" entry names, and `StudioEntry.swap` turns it into the library.

## Entry points

- F8 saves the last seconds (rebindable in Studio's settings). An unbound second key opens the library.
- "Jello Studio" in the pause menu, the instant replay pill and toast, and the Replays screen (swapped for the library).
- The launcher's "Open in Studio" (`open.json`, below).

## HUD

The "Replay buffer" pill and the "Saved" toast keep the Jello 5.1 HUD where it was, and are sized like it, in window
pixels whatever the GUI scale (over a UI 6 screen the toast follows that screen's scale):

- The toast sits where 5.1 showed its notifications (bottom right, same margins), above any notification on screen, and
  above the input line while chat is open.
- The pill sits beside the watermark, top left, and hides while the F3 screen is open.

PotionTimers and Danger Radar also default to the bottom right corner, so the toast covers them while it shows.

## Controls

The screens' buttons, switches, sliders, segmented controls, text fields, right-click menu, dialogs, time ruler,
playhead and progress bar are the UI 6 widget kit's (`ui6.widgets`), placed by `studio/ui/Ui`. The pictures, lists,
tracks and camera path are drawn and hit-tested by Studio. Both get every pointer and key event and cover each other in
paint order (`StudioScreen`). Kept as Studio's own: the instant replay toast (the board's thumbnail does not fit the
kit's toast), the HUD pill, tags over pictures, text links and the path view's icon chips.

`tests/visual/scenarios/studio-input.txt` clicks and types through them in game.

## Files

Everything is under `<game dir>/jello/studio/`:

| Path | What |
|---|---|
| `replays/`, `clips/` | `.sreplay` recordings (instant replays, clips) |
| `projects/<id>.json` | editor projects (`jello-studio-project/1`) |
| `exports/` | finished videos, unless another folder is set |
| `thumbs/` | posters and preview strips |
| `music/` | songs for the timeline |
| `planes/` | pictures of Jello screens used as UI planes |
| `library.json` | titles, tags, favourites, shared |
| `settings.json` | Studio's settings |
| `media.json` | index for the launcher |
| `open.json` | the launcher's request |

Recordings made by the old recorder stay in `sigma5/replays` and show in the library.

## The launcher's Media tab (agreed with launcher-j6)

The launcher only **reads** `media.json` and **writes** `open.json`.

`media.json`, rewritten after every scan:

```json
{ "schema": "jello-media/1", "updated": 0, "items": [ {
  "id": "exports/x.mp4", "kind": "export", "title": "...", "file": "exports/x.mp4", "poster": "thumbs/x.png",
  "createdAt": 0, "durationMs": 0, "sizeBytes": 0, "width": 1920, "height": 1080, "fps": 60,
  "server": "...", "tags": [], "favourite": false, "shared": true, "project": "a1b2c3d4" } ] }
```

`id`, `file` and `poster` are relative to `jello/studio` (absolute for a video saved elsewhere). `kind` is `replay`,
`clip`, `project` or `export`.

`open.json`: `{ "schema": "jello-studio-open/1", "id": "<item id>" }`. The launcher writes it and starts the game; Studio
takes it once the game is outside a world, deletes it and opens the item.

The launcher lists every export, whatever `shared` says, and links it to its project by `project`. Its delete button
moves the file to the launcher's bin, so a project that used a binned replay loses that clip.

## Styling

Every colour, corner, text size, shadow and blur is read from the UI 6 tokens while drawing, through
`jello/studio/ui/StudioStyle` (the one place that names token paths, with the boards' values where a token set has
none). Studio's own colours are `color.studio.*` (`inkOnAccent`, `camera`, `focus`, `title`, `plane`, `path`, `music`),
which the UI engine has in both token files. The rendered video and the player's titles are
content and keep their own colours.

## ffmpeg

Video is encoded by piping raw frames to ffmpeg: the path in Studio's settings, else `ffmpeg` on PATH. Jello neither
downloads nor bundles it. Without it an export writes a folder of numbered PNG pictures (no sound), and music shows no
waveform or beats.

**A release has to decide how players get ffmpeg.** The options are to tell them to install it, or to have the launcher
offer a download with their consent. Bundling a build brings that build's licence with it (builds with x264 are GPL),
so it needs a decision first.

## How the export works

The game's tick clock follows the video. For each frame the replay is advanced to that frame's time, the world is drawn
off screen at the video's size, titles, planes and the visualizer are composited on the CPU, and the pixels go to a
writer thread. A slow frame only makes the export slower; nothing is dropped.

## Differences from the boards

- **No "keep playing" while exporting.** The render uses the game's own world and renderer, so the player cannot play at
  the same time. The export screen says so and offers Cancel.
- **UI planes are pictures** of the real Jello screen, taken when the plane is added ("Retake picture" refreshes it),
  not a live render.
- **Waypoint follow is not live:** a move is built around the waypoint when applied; moving the waypoint later does not
  move existing keys.
- "Replay & Studio" is not a row in Jello's settings screen (not this lane's file).

## Limits

- Instant replay starts with the next world or server joined after it is turned on.
- The preview is a crop of the game window: on a window that is not 16:9 its field of view differs slightly from the
  export.

## Screenshots and checks

`tests/visual/new-client-run.sh tests/visual/scenarios/studio.txt 1920 1080 2 <out>`; the `studio ...` commands are in
`jello/studio/screen/StudioCapture`. `studio-hud.txt` shoots the pill and toast over the standard 5.1 HUD.

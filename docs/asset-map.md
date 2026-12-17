# Sigma asset map (1.16 → 26.3)

Lane F2. Every file is a byte-identical copy of the 1.16 client's file (`D:\Projects\SigmaRebase-upstream`, commit f07acc6b): 129 files, verified with `cmp`.

## Rules

- **GUI assets** (`assets/minecraft/com/mentalfrostbyte/gui/resources/<path>`, 125 files, 11,966,506 bytes) move to `assets/sigma/gui/<path'>`.
  `<path'>` is `<path>` lowercased, with `' '` → `'-'` and `'@'` → `'_'`, so every file is also a valid resource identifier path.
  Only 6 paths change beyond the prefix (marked ✱ below).
- **Code keeps the 1.16 path strings.** `Resources.readInputStream("com/mentalfrostbyte/gui/resources/...")` applies the rule above (`Resources.toAssetPath`) and reads the file from the jar, so `Resources`, `ResourceRegistry`, `SoundManager`, `NoteblockPlayer`, `BirdGroup` and `LoadingScreen` paths port verbatim.
- **Capes** (Cape module) move to `assets/sigma/textures/entity/capes/<lowercase>.png`. The module must build `Identifier.fromNamespaceAndPath("sigma", "textures/entity/capes/" + name.toLowerCase(Locale.ROOT) + ".png")` instead of the 1.16 `new ResourceLocation("textures/entity/capes/" + name + ".png")`.
- **`ascii.png`** is the vanilla 1.16.4 bitmap font sheet, shipped for `DefaultClientFont` (research doc 04 §6.3).
- **Not carried over:** vanilla and OptiFine trees (blockstates, models, other textures, lang, font, particles, texts, optifine, data, shaders), `pack.png`, `pack.mcmeta`. `changelog.json` is not read by any code (the changelog screen fetches it online). `profiles/*.profile` are configs (config lane).
- **Removed later:** the three SF UI Display TTFs (Sigma's font). The client draws those slots in Jello's Helvetica Neue (`regular.ttf` for regular, `helvetica-neue medium.ttf` for bold and medium).
- Unreferenced but copied for completeness: `sigma/gem.png`, `sigma/uglygui/visuals.png`, `sigma/uglygui/xmark.png` (`Resources` loads `visuals2`/`xmark2` for both fields).

## Map

| 1.16 path | 26.3 path | Bytes |
|---|---|---|
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/active.png` | `assets/sigma/gui/alt/active.png` | 433 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/cercle.png` | `assets/sigma/gui/alt/cercle.png` | 6084 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/errors.png` | `assets/sigma/gui/alt/errors.png` | 516 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/img.png` | `assets/sigma/gui/alt/img.png` | 700282 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/select.png` | `assets/sigma/gui/alt/select.png` | 651 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/shadow.png` | `assets/sigma/gui/alt/shadow.png` | 50367 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/alt/skin.png` | `assets/sigma/gui/alt/skin.png` | 2865 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/activate.mp3` | `assets/sigma/gui/audio/activate.mp3` | 20292 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/click.mp3` | `assets/sigma/gui/audio/click.mp3` | 4342 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/clicksound.mp3` | `assets/sigma/gui/audio/clicksound.mp3` | 38195 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/connect.mp3` | `assets/sigma/gui/audio/connect.mp3` | 119697 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/deactivate.mp3` | `assets/sigma/gui/audio/deactivate.mp3` | 20292 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/error.mp3` | `assets/sigma/gui/audio/error.mp3` | 10788 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/pop.mp3` | `assets/sigma/gui/audio/pop.mp3` | 1350 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/audio/switch.mp3` | `assets/sigma/gui/audio/switch.mp3` | 13209 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/background/background.png` | `assets/sigma/gui/background/background.png` | 1988011 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/background/foreground.png` | `assets/sigma/gui/background/foreground.png` | 744459 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/background/middle.png` | `assets/sigma/gui/background/middle.png` | 932319 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/background/panorama5.png` | `assets/sigma/gui/background/panorama5.png` | 3401909 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/component/check.png` | `assets/sigma/gui/component/check.png` | 642 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/component/trashcan.png` | `assets/sigma/gui/component/trashcan.png` | 305 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/component/verticalscrollbarbottom.png` | `assets/sigma/gui/component/verticalscrollbarbottom.png` | 207 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/component/verticalscrollbartop.png` | `assets/sigma/gui/component/verticalscrollbartop.png` | 207 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/component/waypoint.png` | `assets/sigma/gui/component/waypoint.png` | 1302 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/SF-UI-Display-Bold.ttf` | removed (replaced by Helvetica Neue) | 289304 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/SF-UI-Display-Medium.ttf` | removed (replaced by Helvetica Neue) | 286368 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/SF-UI-Display-Regular.ttf` | removed (replaced by Helvetica Neue) | 268724 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/helvetica-neue medium.ttf` | `assets/sigma/gui/font/helvetica-neue-medium.ttf` ✱ | 39656 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/helvetica-neue-light.ttf` | `assets/sigma/gui/font/helvetica-neue-light.ttf` | 136416 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/font/regular.ttf` | `assets/sigma/gui/font/regular.ttf` | 49424 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/games/bg.png` | `assets/sigma/gui/games/bg.png` | 6894 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/games/bird.png` | `assets/sigma/gui/games/bird.png` | 499 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/games/fg.png` | `assets/sigma/gui/games/fg.png` | 582 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/games/pipe.png` | `assets/sigma/gui/games/pipe.png` | 2493 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/games/pipe2.png` | `assets/sigma/gui/games/pipe2.png` | 2470 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/account.png` | `assets/sigma/gui/jello/account.png` | 859 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/dvd.png` | `assets/sigma/gui/jello/dvd.png` | 7582 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/floating_border.png` | `assets/sigma/gui/jello/floating_border.png` | 581 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/floating_corner.png` | `assets/sigma/gui/jello/floating_corner.png` | 625 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/icons/alt.png` | `assets/sigma/gui/jello/icons/alt.png` | 31080 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/icons/multiplayer.png` | `assets/sigma/gui/jello/icons/multiplayer.png` | 30428 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/icons/options.png` | `assets/sigma/gui/jello/icons/options.png` | 31384 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/icons/shop.png` | `assets/sigma/gui/jello/icons/shop.png` | 31473 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/icons/singleplayer.png` | `assets/sigma/gui/jello/icons/singleplayer.png` | 29156 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/loading_indicator.png` | `assets/sigma/gui/jello/loading_indicator.png` | 4383 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/logo_large.png` | `assets/sigma/gui/jello/logo_large.png` | 34529 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/logo_large@2x.png` | `assets/sigma/gui/jello/logo_large_2x.png` ✱ | 59920 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/options.png` | `assets/sigma/gui/jello/options.png` | 1618 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/search.png` | `assets/sigma/gui/jello/search.png` | 760 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_bottom.png` | `assets/sigma/gui/jello/shadow_bottom.png` | 546 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_corner.png` | `assets/sigma/gui/jello/shadow_corner.png` | 716 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_corner_2.png` | `assets/sigma/gui/jello/shadow_corner_2.png` | 757 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_corner_3.png` | `assets/sigma/gui/jello/shadow_corner_3.png` | 727 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_corner_4.png` | `assets/sigma/gui/jello/shadow_corner_4.png` | 735 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_left.png` | `assets/sigma/gui/jello/shadow_left.png` | 532 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_right.png` | `assets/sigma/gui/jello/shadow_right.png` | 541 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/jello/shadow_top.png` | `assets/sigma/gui/jello/shadow_top.png` | 539 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/back.png` | `assets/sigma/gui/loading/back.png` | 985255 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/guilded.png` | `assets/sigma/gui/loading/guilded.png` | 1170 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/jello.png` | `assets/sigma/gui/loading/jello.png` | 11148 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/noaddons.png` | `assets/sigma/gui/loading/noaddons.png` | 64908 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/reddit.png` | `assets/sigma/gui/loading/reddit.png` | 984 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/sigma.png` | `assets/sigma/gui/loading/sigma.png` | 10814 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/loading/youtube.png` | `assets/sigma/gui/loading/youtube.png` | 1322 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/mentalfrostbyte/mentalfrostbyte.png` | `assets/sigma/gui/mentalfrostbyte/mentalfrostbyte.png` | 51347 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/mentalfrostbyte/sigma.png` | `assets/sigma/gui/mentalfrostbyte/sigma.png` | 39850 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/mentalfrostbyte/tomy.png` | `assets/sigma/gui/mentalfrostbyte/tomy.png` | 4652 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/artwork.png` | `assets/sigma/gui/music/artwork.png` | 42252 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/backwards.png` | `assets/sigma/gui/music/backwards.png` | 1669 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/bg.png` | `assets/sigma/gui/music/bg.png` | 28151 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/forwards.png` | `assets/sigma/gui/music/forwards.png` | 1269 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/particle.png` | `assets/sigma/gui/music/particle.png` | 18447 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/pause.png` | `assets/sigma/gui/music/pause.png` | 962 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/play.png` | `assets/sigma/gui/music/play.png` | 1109 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/rememberthis.nbs` | `assets/sigma/gui/music/rememberthis.nbs` | 1405 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/music/repeat.png` | `assets/sigma/gui/music/repeat.png` | 843 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/alert-icon.png` | `assets/sigma/gui/notifications/alert-icon.png` | 463 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/cancel-icon.png` | `assets/sigma/gui/notifications/cancel-icon.png` | 964 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/direction-icon.png` | `assets/sigma/gui/notifications/direction-icon.png` | 1002 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/done-icon.png` | `assets/sigma/gui/notifications/done-icon.png` | 927 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/gingerbread-icon.png` | `assets/sigma/gui/notifications/gingerbread-icon.png` | 1115 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/info-icon.png` | `assets/sigma/gui/notifications/info-icon.png` | 1010 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/play-icon.png` | `assets/sigma/gui/notifications/play-icon.png` | 1158 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/notifications/shout-icon.png` | `assets/sigma/gui/notifications/shout-icon.png` | 788 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/andro.png` | `assets/sigma/gui/sigma/andro.png` | 6290 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/gem.png` | `assets/sigma/gui/sigma/gem.png` | 3050 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/jello_watermark.png` | `assets/sigma/gui/sigma/jello_watermark.png` | 9673 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/jello_watermark@2x.png` | `assets/sigma/gui/sigma/jello_watermark_2x.png` ✱ | 22516 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/logo.png` | `assets/sigma/gui/sigma/logo.png` | 26890 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/lp.png` | `assets/sigma/gui/sigma/lp.png` | 10052 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/accounts.png` | `assets/sigma/gui/sigma/uglygui/accounts.png` | 21186 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/big.png` | `assets/sigma/gui/sigma/uglygui/big.png` | 20950 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/checkbox.png` | `assets/sigma/gui/sigma/uglygui/checkbox.png` | 1460 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/colors.png` | `assets/sigma/gui/sigma/uglygui/colors.png` | 4693 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/colors2.png` | `assets/sigma/gui/sigma/uglygui/colors2.png` | 5700 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/combat.png` | `assets/sigma/gui/sigma/uglygui/combat.png` | 7292 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/combat2.png` | `assets/sigma/gui/sigma/uglygui/combat2.png` | 7912 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/downarrow.png` | `assets/sigma/gui/sigma/uglygui/downarrow.png` | 905 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/exit.png` | `assets/sigma/gui/sigma/uglygui/exit.png` | 23521 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/gear.png` | `assets/sigma/gui/sigma/uglygui/gear.png` | 6433 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/gear2.png` | `assets/sigma/gui/sigma/uglygui/gear2.png` | 6437 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/language.png` | `assets/sigma/gui/sigma/uglygui/language.png` | 24372 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/mainmenubackground.png` | `assets/sigma/gui/sigma/uglygui/mainmenubackground.png` | 866187 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/movement.png` | `assets/sigma/gui/sigma/uglygui/movement.png` | 5406 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/movement2.png` | `assets/sigma/gui/sigma/uglygui/movement2.png` | 6028 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/msgo.png` | `assets/sigma/gui/sigma/uglygui/msgo.png` | 5854 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/msgo2.png` | `assets/sigma/gui/sigma/uglygui/msgo2.png` | 7395 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/multiplayer.png` | `assets/sigma/gui/sigma/uglygui/multiplayer.png` | 22555 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/options.png` | `assets/sigma/gui/sigma/uglygui/options.png` | 25503 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/others.png` | `assets/sigma/gui/sigma/uglygui/others.png` | 6784 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/others2.png` | `assets/sigma/gui/sigma/uglygui/others2.png` | 8299 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/player.png` | `assets/sigma/gui/sigma/uglygui/player.png` | 5332 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/player2.png` | `assets/sigma/gui/sigma/uglygui/player2.png` | 6326 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/singleplayer.png` | `assets/sigma/gui/sigma/uglygui/singleplayer.png` | 19755 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/switch.png` | `assets/sigma/gui/sigma/uglygui/switch.png` | 11854 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/uparrow.png` | `assets/sigma/gui/sigma/uglygui/uparrow.png` | 882 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/uparrow2.png` | `assets/sigma/gui/sigma/uglygui/uparrow2.png` | 3184 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/visuals.png` | `assets/sigma/gui/sigma/uglygui/visuals.png` | 5642 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/visuals2.png` | `assets/sigma/gui/sigma/uglygui/visuals2.png` | 6277 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/world.png` | `assets/sigma/gui/sigma/uglygui/world.png` | 7158 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/world2.png` | `assets/sigma/gui/sigma/uglygui/world2.png` | 22188 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/xmark.png` | `assets/sigma/gui/sigma/uglygui/xmark.png` | 1069 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/sigma/uglygui/xmark2.png` | `assets/sigma/gui/sigma/uglygui/xmark2.png` | 3790 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/user/cody.png` | `assets/sigma/gui/user/cody.png` | 12403 |
| `assets/minecraft/com/mentalfrostbyte/gui/resources/user/cx.png` | `assets/sigma/gui/user/cx.png` | 11294 |
| `assets/minecraft/textures/entity/capes/Minecraft.png` | `assets/sigma/textures/entity/capes/minecraft.png` | 490 |
| `assets/minecraft/textures/entity/capes/Monkey.png` | `assets/sigma/textures/entity/capes/monkey.png` | 29237 |
| `assets/minecraft/textures/entity/capes/Spade.png` | `assets/sigma/textures/entity/capes/spade.png` | 619 |
| `assets/minecraft/textures/font/ascii.png (vanilla 1.16.4)` | `assets/sigma/textures/font/ascii.png` | 1494 |

## Sounds (lane B)
`assets/sigma/sounds.json` registers `sigma:ui.<name>` for every 1.16 UI sound (`SoundManager.VALID_SOUNDS`: activate, deactivate, click, error, pop, connect, switch, clicksound). The files are `assets/sigma/sounds/ui/<name>.ogg`, converted from `assets/sigma/gui/audio/<name>.mp3` (the 1.16 files) with `ffmpeg -i <name>.mp3 -map_metadata -1 -c:a libvorbis -q:a 6 <name>.ogg`. The MP3 encoder padding is dropped (the OGGs start up to ~30 ms earlier than JLayer played them).

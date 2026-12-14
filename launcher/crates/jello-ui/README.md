# jello-ui

The GPU UI engine behind the Jello launcher. `winit` window, `wgpu` (D3D12 on Windows, Metal on Mac),
`glyphon` text, an SDF box shader and a real backdrop blur. No web view, no widget toolkit.

It is **immediate mode**: your `App::frame` draws the whole screen every time a frame is needed.
State (selected tab, text typed, scroll offsets that you own) lives in your own structs. The engine only
keeps animation tweens, scroll offsets, text-field carets and hover fades, keyed by `Id`.

## Making a screen

A screen is a function `fn draw(app: &mut MyApp, ui: &mut Ui) -> Option<Screen>` in
`jello-launcher/src/screens/`. Look at `screens/settings.rs` (small) and `screens/logs.rs` (scroll, text
field, filters) as templates.

```rust
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui};

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();                                    // logical px, DPI already applied
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);   // goes into the backdrop
    let nav = shell::sidebar(ui, &l.icons, &SidebarOpts { .. });    // shared chrome
    let (toolbar, click) = shell::toolbar(ui, &l.icons, true);
    shell::page_title(ui, "Skins", "Your skin library");

    let card = Rect::new(262.0, 150.0, 740.0, 380.0);
    let xf = ui.rise(28.0, 0.15, 0.7, Ease::SPRING);       // jUp entrance
    ui.with_xf(xf, |ui| {
        widgets::glass_card(ui, card, 26.0);
        if widgets::button(ui, Id::new("wear"), Rect::new(280.0, 170.0, 90.0, 34.0), "Wear", ButtonKind::Glass).clicked {
            // do the thing
        }
    });

    shell::window_chrome(ui, toolbar);                      // LAST: caption buttons + drag regions
    None
}
```

Rules of the road:

1. **Coordinates are logical pixels**, origin top left, `ui.size()` is the window size. The 1280x800
   mocks are the design size; the window is resizable down to 960x640.
2. **Ids.** Anything interactive or animated needs a stable `Id::new("name")` (use `.with(i)` in loops).
   Two things with the same id share a tween.
3. **Draw order is call order**, except `ui.layer()`: everything drawn after it (boxes *and* text) is
   above everything before. Text is drawn per layer, so a card's text sits above the card's glass but
   below the next layer. Use a new layer for popups/dropdowns/chrome.
4. **The backdrop.** `ui.backdrop(|ui| ..)` draws the wallpaper that `BoxStyle::backdrop` (all `glass*`
   presets) blurs and saturates. Do this once per screen, first. The blur is only recomputed when the
   backdrop contents change.
5. **Transforms and fades.** `ui.with_xf(xf, |ui| ..)` applies scale-about-a-point, offset and alpha to
   everything inside. Entrance helpers return an `Xf`:
   `ui.pop(origin, delay, dur)` (scale 0.9 -> 1, jIn), `ui.rise(px, delay, dur, ease)` (jUp),
   `ui.side(..)` (slide in from the left), `ui.rise_since(t0, ..)` (relative to your own start time, for
   lists that appear later). Text follows position and fade but is **not scaled** so glyphs stay sharp.
   `ui.restart_entrance()` replays them (the launcher calls it on screen change).
6. **Clipping.** `ui.with_clip(rect, |ui| ..)`. Scroll views do this for you.
7. **Animation.** `ui.tween(id, target, secs, Ease)` returns the current value;
   `ui.hover_t(id, hovered)` is a 140 ms hover fade 0..1. The loop only redraws while something
   animates (`ui.animating()`); a screen that needs a periodic redraw calls `ui.request_frame_in(secs)`.
   `ui.set_reduced_motion(true)` turns entrances into instant states (Settings > Motion does this).
8. **Easings.** `Ease::SPRING` is `cubic-bezier(0.34,1.56,0.64,1)` (jIn/jUp, same as the Jello client),
   `Ease::OUT` `(0.22,1,0.36,1)`, `Ease::EASE`, `Ease::Linear`, or `Ease::Bezier(a,b,c,d)`.

## What you can draw

| Call | Does |
|---|---|
| `ui.rect(r, &BoxStyle)` | Rounded box: fill (solid / 2- and 3-stop gradient / hard split), radius, 1 px border, inset top and bottom highlight, drop shadow, backdrop blur |
| `style::glass(r)`, `glass_pill`, `dark_panel(r)`, `primary(r)` | The mock's glass, pill, dark log panel and blue button looks. Tweak with `.border(..)`, `.shadow(..)` etc. |
| `ui.text(rect, str, &TextStyle)` | Text in a rect. `TextStyle::new(size, color).weight(600).mono().align(Align::Center).wrap().ellipsis().line(18.0).top().spacing(0.5)`. Returns drawn height |
| `ui.measure(str, &style)`, `ui.text_height(..)` | Width and wrapped height for layout |
| `ui.icon(&Icon, rect, size, color)` | Vector icon from SVG path data (`Icon::stroke(24.0, 1.8, &["M.."])` or `Icon::fill`), rasterised once into an atlas |
| `ui.image(img, dst, uv, tint, radius)`, `ui.image_fit` | Textures. Load them in `App::init(&mut Gfx)` with `gfx.load_image(rgba, w, h, mips)` |

Images that arrive while the app runs (screenshot thumbnails, skins): decode on a worker thread, then call
`ui.upload_image(rgba, w, h) -> Image` from inside a frame. It can be drawn in the same frame; the pixels are
uploaded when that frame renders. `ui.free_image(img)` releases it (nothing frees it for you; keep a cap, as
`screens/shots.rs` does). `jello_ui::platform::clipboard_set_image(rgba, w, h)` puts a picture on the Windows
clipboard.

Fonts: Segoe UI Variable, then Segoe UI, then Arial. Mono: Cascadia Mono, then Consolas.

## Widgets (`jello_ui::widgets`)

`glass_card`, `label`, `nav_item`, `button` (`ButtonKind::{Glass, GlassOn, Soft, Danger}`),
`primary_button` (hover scale 1.05 with the spring), `toggle`, `segmented`, `pill_tabs`
(`TabsLook::SETTINGS` / `TabsLook::COMPACT`; `Tab { dot: Some((color, pulse)), badge: Some((text, color)), ..Tab::new("x") }`), `list_row`, `text_field`
(caret, selection, copy/paste, placeholder), `scroll_view` (+ `scroll_to_end`, `scroll_at_end`),
and `Stack` for stacking rows. They take the current `Ui`, an `Id`, a `Rect` and return a `Response`
(`clicked`, `hovered`, ...) or a `bool` for "changed". For a new look write it in your screen from
`ui.interact(id, rect)` + `ui.rect/text`; do not edit widgets for a one-off.

## Shared chrome

`jello-launcher/src/shell.rs` has the pieces every screen shares: `wallpaper`, `sidebar`,
`toolbar` (version pill, bell, gear), `window_chrome`, `page_title`. Windows gets 46x32 caption buttons
(close hover `#c42b1c`) top right; `Platform::Mac` draws traffic lights instead (`--platform mac`
to preview; not tested on a Mac). Drag regions come from `chrome::drag_region`.

## Running and checking

```
cargo run -p jello-launcher                                   # real window (set JELLO_HOME first)
cargo run -p jello-launcher -- --snapshot logs out.png        # off-screen PNG, no window
cargo run -p jello-launcher -- --snapshot settings out.png --click 445,117 --wait 0.6
cargo run -p jello-launcher -- --snapshot logs out.png --size 1280x500 --wheel 300 --move 700,300
```

Snapshot flags: `--size WxH`, `--scale 1.5`, `--platform mac|windows`, then events in order:
`--move x,y`, `--click x,y`, `--type text`, `--key enter|backspace|left|right`, `--wheel dy`, `--wait seconds`
(**seconds**, simulated at 60 fps). Add `--timing` to the real window to print time to first frame.

Add a new screen: create `screens/<name>.rs`, add the variant to `Screen` in `launcher.rs`, the
`Screen::parse` name, the match in `Launcher::frame`, and its `nav_target` row if it has one.

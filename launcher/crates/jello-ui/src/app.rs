//! The window loop (winit) and the off-screen snapshot path.
use crate::geom::{Vec2, vec2};
use crate::input::{Input, Key};
use crate::render::Gfx;
use crate::ui::{Cursor, Platform, Ui, WindowCmd};
use winit::event_loop::EventLoopProxy;
use std::path::Path;
use std::sync::Arc;
use std::time::{Duration, Instant};
use winit::application::ApplicationHandler;
use winit::dpi::{LogicalSize, PhysicalPosition};
use winit::event::{ElementState, MouseButton, MouseScrollDelta, StartCause, WindowEvent};
use winit::event_loop::{ActiveEventLoop, ControlFlow, EventLoop};
use winit::keyboard::{Key as WKey, NamedKey};
use winit::window::{CursorIcon, ResizeDirection, Window, WindowId};

/// A screen host. `frame` is called whenever a frame is needed; draw everything from scratch.
pub trait App {
    /// Called once with the GPU context, before the first frame: load images here.
    fn init(&mut self, _gfx: &mut Gfx) {}
    fn frame(&mut self, ui: &mut Ui);
    /// Called once before the window opens (real window only). Keep the `Waker` and call
    /// [`Waker::wake`] from any thread when there is something for the app to look at.
    fn set_waker(&mut self, _waker: Waker) {}
    /// Called on the UI thread each time a `Waker` fires, also while the window is minimised or
    /// hidden and no frame is drawn. Returns window commands to run now. A frame is requested after.
    fn background(&mut self) -> Vec<WindowCmd> {
        Vec::new()
    }
    /// A file was dropped on the window (real window), or `SnapEvent::Drop` in a snapshot.
    fn file_dropped(&mut self, _path: std::path::PathBuf) {}
}

/// Wakes the window loop from another thread.
#[derive(Clone)]
pub struct Waker(EventLoopProxy<()>);

impl Waker {
    pub fn wake(&self) {
        let _ = self.0.send_event(());
    }
}

#[derive(Clone, Debug)]
pub struct Config {
    pub title: String,
    /// Initial logical size.
    pub size: (f32, f32),
    pub min_size: (f32, f32),
    pub platform: Platform,
    /// Print "first frame" timing to stdout.
    pub report_timing: bool,
    /// Windows: the id of the exe's icon resource, shown on the taskbar and in Alt+Tab. Other platforms ignore it.
    pub icon_resource: Option<u16>,
}

impl Default for Config {
    fn default() -> Self {
        Config { title: "Jello".into(), size: (1280.0, 800.0), min_size: (960.0, 640.0), platform: default_platform(), report_timing: false, icon_resource: None }
    }
}

pub fn default_platform() -> Platform {
    if cfg!(target_os = "macos") {
        Platform::Mac
    } else if cfg!(target_os = "linux") {
        Platform::Linux
    } else {
        Platform::Windows
    }
}

/// The app id on Linux (Wayland `app_id`, X11 `WM_CLASS`): it matches `jello.desktop` and its `StartupWMClass`, so
/// the dock and the top bar show Jello's name and icon.
pub const LINUX_APP_ID: &str = "jello";

const EDGE: f64 = 8.0;

struct State {
    surface: wgpu::Surface<'static>,
    gfx: Gfx,
    ui: Ui,
    input: Input,
    ctrl: bool,
    shift: bool,
    last_press: Option<(Instant, Vec2)>,
    edge: Option<ResizeDirection>,
    shown: bool,
    /// Frames still to draw after a click, key or scroll, so what it changed shows without waiting for the mouse.
    settle: u8,
    /// The cursor the window shows; None while it shows a resize arrow (at an edge, and after leaving by one).
    cursor: Option<Cursor>,
    // keep last: dropped after the surface
    window: Arc<Window>,
}

struct Runner<A: App> {
    cfg: Config,
    app: A,
    state: Option<State>,
    t0: Instant,
}

pub fn run<A: App + 'static>(cfg: Config, mut app: A) -> anyhow::Result<()> {
    let el = EventLoop::<()>::with_user_event().build()?;
    el.set_control_flow(ControlFlow::Wait);
    app.set_waker(Waker(el.create_proxy()));
    let mut r = Runner { cfg, app, state: None, t0: Instant::now() };
    el.run_app(&mut r)?;
    Ok(())
}

fn edge_dir(pos: PhysicalPosition<f64>, w: f64, h: f64, scale: f64) -> Option<ResizeDirection> {
    let e = EDGE * scale;
    let (l, r, t, b) = (pos.x < e, pos.x >= w - e, pos.y < e, pos.y >= h - e);
    Some(match (l, r, t, b) {
        (true, _, true, _) => ResizeDirection::NorthWest,
        (_, true, true, _) => ResizeDirection::NorthEast,
        (true, _, _, true) => ResizeDirection::SouthWest,
        (_, true, _, true) => ResizeDirection::SouthEast,
        (true, ..) => ResizeDirection::West,
        (_, true, ..) => ResizeDirection::East,
        (_, _, true, _) => ResizeDirection::North,
        (_, _, _, true) => ResizeDirection::South,
        _ => return None,
    })
}

fn resize_cursor(d: ResizeDirection) -> CursorIcon {
    match d {
        ResizeDirection::North => CursorIcon::NResize,
        ResizeDirection::South => CursorIcon::SResize,
        ResizeDirection::East => CursorIcon::EResize,
        ResizeDirection::West => CursorIcon::WResize,
        ResizeDirection::NorthEast => CursorIcon::NeResize,
        ResizeDirection::NorthWest => CursorIcon::NwResize,
        ResizeDirection::SouthEast => CursorIcon::SeResize,
        ResizeDirection::SouthWest => CursorIcon::SwResize,
    }
}

impl<A: App> ApplicationHandler<()> for Runner<A> {
    fn user_event(&mut self, el: &ActiveEventLoop, _: ()) {
        let cmds = self.app.background();
        if let Some(s) = self.state.as_ref() {
            for c in cmds {
                if exec_cmd(el, &s.window, c) {
                    return;
                }
            }
            s.window.request_redraw();
        }
    }

    fn resumed(&mut self, el: &ActiveEventLoop) {
        if self.state.is_some() {
            return;
        }
        let attrs = Window::default_attributes()
            .with_title(self.cfg.title.clone())
            .with_inner_size(LogicalSize::new(self.cfg.size.0 as f64, self.cfg.size.1 as f64))
            .with_min_inner_size(LogicalSize::new(self.cfg.min_size.0 as f64, self.cfg.min_size.1 as f64))
            .with_visible(false);
        // Windows and Linux: no system frame; Jello draws the buttons and resizes from its own edges
        #[cfg(not(target_os = "macos"))]
        let attrs = attrs.with_decorations(false);
        #[cfg(windows)]
        let attrs = {
            use winit::platform::windows::WindowAttributesExtWindows;
            attrs.with_undecorated_shadow(true)
        };
        // macOS: a titled window whose title bar is see-through, without its title or its buttons, with the content
        // under it; macOS then gives the native corners, shadow, edge resizing and tiling, and Jello draws the traffic
        // lights in the sidebar
        #[cfg(target_os = "macos")]
        let attrs = {
            use winit::platform::macos::WindowAttributesExtMacOS;
            attrs.with_titlebar_transparent(true).with_title_hidden(true).with_titlebar_buttons_hidden(true).with_fullsize_content_view(true)
        };
        #[cfg(target_os = "linux")]
        let attrs = {
            use winit::platform::{wayland::WindowAttributesExtWayland, x11::WindowAttributesExtX11};
            let a = WindowAttributesExtWayland::with_name(attrs, LINUX_APP_ID, LINUX_APP_ID);
            WindowAttributesExtX11::with_name(a, LINUX_APP_ID, LINUX_APP_ID)
        };
        let window = Arc::new(el.create_window(attrs).expect("window"));
        #[cfg(windows)]
        if let Some(id) = self.cfg.icon_resource {
            // the icon at the window's own scale: 16 px small (Alt+Tab, title) and 32 px big (taskbar) at 100%
            use winit::platform::windows::{IconExtWindows, WindowExtWindows};
            use winit::window::Icon;
            let px = |n: f64| {
                let v = (n * window.scale_factor()).round() as u32;
                Some(winit::dpi::PhysicalSize::new(v, v))
            };
            window.set_window_icon(Icon::from_resource(id, px(16.0)).ok());
            window.set_taskbar_icon(Icon::from_resource(id, px(32.0)).ok());
        }
        #[cfg(windows)]
        {
            use raw_window_handle::{HasWindowHandle, RawWindowHandle};
            if let Ok(h) = window.window_handle()
                && let RawWindowHandle::Win32(w) = h.as_raw() {
                    crate::platform::round_corners(w.hwnd.get());
                }
        }
        // Linux: OpenGL (the fallback when Vulkan is missing) needs the display connection to present on Wayland
        #[cfg(target_os = "linux")]
        let desc = wgpu::InstanceDescriptor::new_with_display_handle(Box::new(el.owned_display_handle()));
        #[cfg(not(target_os = "linux"))]
        let desc = wgpu::InstanceDescriptor::new_without_display_handle();
        let instance = wgpu::Instance::new(desc);
        let surface = instance.create_surface(window.clone()).expect("surface");
        let mut gfx = Gfx::new(&instance, Some(&surface)).expect("gpu");
        let ps = window.inner_size();
        gfx.configure_surface(&surface, ps.width, ps.height);
        let ui = Ui::new(self.cfg.platform);
        self.app.init(&mut gfx);
        window.request_redraw();
        self.state = Some(State {
            surface,
            gfx,
            ui,
            input: Input::default(),
            ctrl: false,
            shift: false,
            last_press: None,
            edge: None,
            shown: false,
            settle: 0,
            cursor: Some(Cursor::Default),
            window,
        });
        // a hidden window gets no RedrawRequested, so draw the first frame here; it then shows the window
        self.redraw(el);
    }

    fn new_events(&mut self, _el: &ActiveEventLoop, cause: StartCause) {
        if let (StartCause::ResumeTimeReached { .. }, Some(s)) = (cause, &self.state) {
            s.window.request_redraw();
        }
    }

    fn window_event(&mut self, el: &ActiveEventLoop, _id: WindowId, ev: WindowEvent) {
        let Some(s) = self.state.as_mut() else { return };
        let scale = s.window.scale_factor();
        match ev {
            WindowEvent::CloseRequested => el.exit(),
            WindowEvent::Resized(ps) => {
                s.gfx.configure_surface(&s.surface, ps.width, ps.height);
                s.window.request_redraw();
            }
            WindowEvent::ScaleFactorChanged { .. } => s.window.request_redraw(),
            WindowEvent::CursorMoved { position, .. } => {
                s.input.mouse = vec2((position.x / scale) as f32, (position.y / scale) as f32);
                s.input.mouse_inside = true;
                let ps = s.window.inner_size();
                // a Mac window has a frame of its own that resizes it
                s.edge = if s.window.is_maximized() || cfg!(target_os = "macos") { None } else { edge_dir(position, ps.width as f64, ps.height as f64, scale) };
                if let Some(d) = s.edge {
                    s.window.set_cursor(resize_cursor(d));
                    s.cursor = None;
                }
                s.window.request_redraw();
            }
            // JELLO_DEV_POSTED_INPUT: scripted runs post mouse messages to the window without moving the real
            // cursor, and Windows answers the first one with a leave because the cursor is elsewhere.
            WindowEvent::CursorLeft { .. } if std::env::var_os("JELLO_DEV_POSTED_INPUT").is_some() => {}
            WindowEvent::CursorLeft { .. } => {
                s.input.mouse_inside = false;
                s.window.request_redraw();
            }
            WindowEvent::MouseInput { state, button: MouseButton::Left, .. } => {
                if state == ElementState::Pressed {
                    if let Some(d) = s.edge {
                        let _ = s.window.drag_resize_window(d);
                        return;
                    }
                    let now = Instant::now();
                    if let Some((t, p)) = s.last_press
                        && now.duration_since(t) < Duration::from_millis(400) && (p - s.input.mouse).x.abs() < 5.0 && (p - s.input.mouse).y.abs() < 5.0 {
                            s.input.double_click = true;
                        }
                    s.last_press = Some((now, s.input.mouse));
                    s.input.pressed = true;
                    s.input.down = true;
                } else {
                    s.input.released = true;
                    s.input.down = false;
                }
                s.window.request_redraw();
            }
            WindowEvent::MouseWheel { delta, .. } => {
                s.input.wheel += match delta {
                    MouseScrollDelta::LineDelta(_, y) => -y * 54.0,
                    MouseScrollDelta::PixelDelta(p) => -(p.y / scale) as f32,
                };
                s.window.request_redraw();
            }
            WindowEvent::ModifiersChanged(m) => {
                s.ctrl = m.state().control_key() || m.state().super_key();
                s.shift = m.state().shift_key();
            }
            WindowEvent::KeyboardInput { event, .. } if event.state == ElementState::Pressed => {
                s.input.ctrl = s.ctrl;
                s.input.shift = s.shift;
                let key = match &event.logical_key {
                    WKey::Named(NamedKey::Backspace) => Some(Key::Backspace),
                    WKey::Named(NamedKey::Delete) => Some(Key::Delete),
                    WKey::Named(NamedKey::ArrowLeft) => Some(Key::Left),
                    WKey::Named(NamedKey::ArrowRight) => Some(Key::Right),
                    WKey::Named(NamedKey::ArrowUp) => Some(Key::Up),
                    WKey::Named(NamedKey::ArrowDown) => Some(Key::Down),
                    WKey::Named(NamedKey::Home) => Some(Key::Home),
                    WKey::Named(NamedKey::End) => Some(Key::End),
                    WKey::Named(NamedKey::PageUp) => Some(Key::PageUp),
                    WKey::Named(NamedKey::PageDown) => Some(Key::PageDown),
                    WKey::Named(NamedKey::Enter) => Some(Key::Enter),
                    WKey::Named(NamedKey::Escape) => Some(Key::Escape),
                    WKey::Named(NamedKey::Tab) => Some(Key::Tab),
                    WKey::Character(c) if s.ctrl => match c.to_lowercase().as_str() {
                        "a" => Some(Key::A),
                        "c" => Some(Key::C),
                        "v" => Some(Key::V),
                        "x" => Some(Key::X),
                        _ => None,
                    },
                    _ => None,
                };
                if let Some(k) = key {
                    s.input.keys.push(k);
                }
                if !s.ctrl
                    && let Some(t) = &event.text {
                        s.input.text.push_str(t);
                    }
                s.window.request_redraw();
            }
            WindowEvent::DroppedFile(path) => {
                self.app.file_dropped(path);
                s.window.request_redraw();
            }
            WindowEvent::RedrawRequested => self.redraw(el),
            _ => {}
        }
    }
}

/// Run one window command; true if the loop is exiting.
fn exec_cmd(el: &ActiveEventLoop, window: &Window, c: WindowCmd) -> bool {
    match c {
        WindowCmd::Close => {
            el.exit();
            return true;
        }
        WindowCmd::Minimize => window.set_minimized(true),
        WindowCmd::ToggleMaximize => window.set_maximized(!window.is_maximized()),
        WindowCmd::DragMove => {
            let _ = window.drag_window();
        }
        WindowCmd::Restore => {
            window.set_visible(true);
            window.set_minimized(false);
            window.focus_window();
        }
    }
    false
}

impl<A: App> Runner<A> {
    fn redraw(&mut self, el: &ActiveEventLoop) {
        let Some(s) = self.state.as_mut() else { return };
        let ps = s.window.inner_size();
        if ps.width == 0 || ps.height == 0 {
            return;
        }
        let scale = s.window.scale_factor() as f32;
        let frame = match s.surface.get_current_texture() {
            wgpu::CurrentSurfaceTexture::Success(f) => f,
            wgpu::CurrentSurfaceTexture::Suboptimal(f) => f,
            _ => {
                s.gfx.configure_surface(&s.surface, ps.width, ps.height);
                s.window.request_redraw();
                return;
            }
        };
        let view = frame.texture.create_view(&Default::default());
        let size = vec2(ps.width as f32 / scale, ps.height as f32 / scale);
        let maximized = s.window.is_maximized();
        let mut input = s.input.clone();
        input.ctrl = s.ctrl;
        input.shift = s.shift;
        // a click, key or scroll handled in this frame may change what is drawn only later (a stepper's value is drawn
        // before its click is applied; some screens apply a change on the frame after), so two more frames follow it;
        // without them the change waited for the next mouse move
        if input.pressed || input.released || input.double_click || input.wheel != 0.0 || !input.text.is_empty() || !input.keys.is_empty() {
            s.settle = 2;
        }
        s.input.end_frame();
        s.ui.begin_frame(size, scale, self.t0.elapsed().as_secs_f32(), input, maximized);
        self.app.frame(&mut s.ui);
        s.gfx.render(&mut s.ui, &view, (ps.width, ps.height));
        s.window.pre_present_notify();
        s.gfx.queue.present(frame);

        if !s.shown {
            s.shown = true;
            s.window.set_visible(true);
            if self.cfg.report_timing {
                let since_main = self.t0.elapsed().as_secs_f64() * 1000.0;
                let since_proc = crate::platform::since_process_start_ms();
                println!("first_frame_ms_since_main={since_main:.0}");
                if let Some(p) = since_proc {
                    println!("first_frame_ms_since_process_start={p:.0}");
                }
                println!("adapter={}", s.gfx.adapter_name);
                let (a, b) = s.ui.font_names();
                println!("fonts={a} / {b}");
            }
        }

        for c in s.ui.take_window_cmds() {
            if exec_cmd(el, &s.window, c) {
                return;
            }
        }
        if let Some(t) = s.ui.take_clipboard_request() {
            crate::platform::clipboard_set(&t);
        }
        if s.edge.is_none() && s.cursor != Some(s.ui.cursor()) {
            let c = s.ui.cursor();
            s.cursor = Some(c);
            s.window.set_cursor(match c {
                Cursor::Default => CursorIcon::Default,
                Cursor::Pointer => CursorIcon::Pointer,
                Cursor::Text => CursorIcon::Text,
            });
        }
        if s.settle > 0 {
            s.settle -= 1;
            s.window.request_redraw();
        }
        if s.ui.animating() {
            el.set_control_flow(ControlFlow::Wait);
            s.window.request_redraw();
        } else if let Some(w) = s.ui.wake_in() {
            if w <= 0.0 {
                s.window.request_redraw();
            } else {
                el.set_control_flow(ControlFlow::WaitUntil(Instant::now() + Duration::from_secs_f32(w)));
            }
        } else {
            el.set_control_flow(ControlFlow::Wait);
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Snapshot mode

/// Scripted input for `snapshot`, applied in order before the final frame.
#[derive(Clone, Debug)]
pub enum SnapEvent {
    Move(f32, f32),
    Click(f32, f32),
    Type(String),
    Key(Key),
    Wheel(f32),
    /// Let `secs` of animation time pass.
    Wait(f32),
    /// A file dropped on the window.
    Drop(std::path::PathBuf),
    /// Press at the first point, move to the second, release.
    Drag(f32, f32, f32, f32),
}

/// Render `app` off-screen at `size` physical px and write a PNG. No window is created.
/// Animations are advanced until `settle` seconds have passed, so entrance animations are finished.
#[allow(clippy::type_complexity)]
pub fn snapshot<A: App>(cfg: &Config, app: &mut A, size: (u32, u32), scale: f32, events: &[SnapEvent], settle: f32, out: &Path) -> anyhow::Result<()> {
    let instance = wgpu::Instance::new(wgpu::InstanceDescriptor::new_without_display_handle());
    let mut gfx = Gfx::new(&instance, None)?;
    app.init(&mut gfx);
    let mut ui = Ui::new(cfg.platform);
    let logical = vec2(size.0 as f32 / scale, size.1 as f32 / scale);
    let mut input = Input { mouse: vec2(-100.0, -100.0), ..Default::default() };
    let mut t = 0.0f32;
    let dt = 1.0 / 60.0;
    let mut step = |ui: &mut Ui, app: &mut A, gfx: &mut Gfx, input: &mut Input, t: &mut f32, render: bool| -> Option<Vec<u8>> {
        ui.begin_frame(logical, scale, *t, input.clone(), false);
        app.frame(ui);
        input.end_frame();
        *t += dt;
        if render {
            Some(gfx.render_to_rgba(ui, size.0, size.1))
        } else {
            gfx.render_discard(ui, size.0, size.1);
            None
        }
    };
    let advance = |ui: &mut Ui, app: &mut A, gfx: &mut Gfx, input: &mut Input, t: &mut f32, secs: f32, step: &mut dyn FnMut(&mut Ui, &mut A, &mut Gfx, &mut Input, &mut f32, bool) -> Option<Vec<u8>>| {
        let n = (secs / dt).ceil().max(1.0) as usize;
        for _ in 0..n {
            step(ui, app, gfx, input, t, false);
        }
    };
    // initial layout frames so hover state starts clean
    advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.05, &mut step);
    for e in events {
        match e {
            SnapEvent::Move(x, y) => {
                input.mouse = vec2(*x, *y);
                input.mouse_inside = true;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Click(x, y) => {
                input.mouse = vec2(*x, *y);
                input.mouse_inside = true;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
                input.pressed = true;
                input.down = true;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
                input.released = true;
                input.down = false;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Type(s) => {
                input.text.push_str(s);
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Key(k) => {
                input.keys.push(*k);
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Wheel(dy) => {
                input.wheel += dy;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Wait(s) => advance(&mut ui, app, &mut gfx, &mut input, &mut t, *s, &mut step),
            SnapEvent::Drop(p) => {
                app.file_dropped(p.clone());
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
            SnapEvent::Drag(x0, y0, x1, y1) => {
                input.mouse = vec2(*x0, *y0);
                input.mouse_inside = true;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
                input.pressed = true;
                input.down = true;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
                for i in 1..=6 {
                    let k = i as f32 / 6.0;
                    input.mouse = vec2(x0 + (x1 - x0) * k, y0 + (y1 - y0) * k);
                    advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
                }
                input.released = true;
                input.down = false;
                advance(&mut ui, app, &mut gfx, &mut input, &mut t, 0.02, &mut step);
            }
        }
    }
    let remaining = (settle - t).max(0.0);
    advance(&mut ui, app, &mut gfx, &mut input, &mut t, remaining, &mut step);
    let mut px = step(&mut ui, app, &mut gfx, &mut input, &mut t, true).expect("frame");

    if cfg.platform == Platform::Windows {
        // the real window is clipped by DWM to 8 px corners; mimic that so the PNG matches the mock
        let r = 8.0 * scale;
        let (w, h) = (size.0 as usize, size.1 as usize);
        for y in 0..h {
            for x in 0..w {
                let (fx, fy) = (x as f32 + 0.5, y as f32 + 0.5);
                let cx = if fx < r { r } else if fx > w as f32 - r { w as f32 - r } else { fx };
                let cy = if fy < r { r } else if fy > h as f32 - r { h as f32 - r } else { fy };
                let d = ((fx - cx).powi(2) + (fy - cy).powi(2)).sqrt() - r;
                if d > -0.5 {
                    px[(y * w + x) * 4 + 3] = ((0.5 - d).clamp(0.0, 1.0) * 255.0) as u8;
                }
            }
        }
    }
    image::save_buffer(out, &px, size.0, size.1, image::ColorType::Rgba8)?;
    Ok(())
}

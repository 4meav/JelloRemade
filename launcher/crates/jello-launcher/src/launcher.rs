//! App state and screen switching.
use crate::assets::{self, Assets, Jobs};
use crate::icons::Icons;
use crate::screens::{home, logs, settings};
use jello_ui::{App, Gfx, Ui};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Screen {
    Home,
    Settings,
    Logs,
}

impl Screen {
    pub fn parse(s: &str) -> Option<Screen> {
        match s {
            "home" => Some(Screen::Home),
            "settings" => Some(Screen::Settings),
            "logs" => Some(Screen::Logs),
            _ => None,
        }
    }
}

pub struct Launcher {
    pub screen: Screen,
    shown: Option<Screen>,
    jobs: Option<Jobs>,
    pub assets: Option<Assets>,
    pub icons: Icons,
    /// Show the extra "Logs" nav row (not in the mocks); snapshots turn it off.
    pub dev_nav: bool,
    pub settings: settings::SettingsState,
    pub logs: logs::LogsState,
    pub last_play: Option<f32>,
}

impl Launcher {
    pub fn new(screen: Screen, dev_nav: bool) -> Launcher {
        Launcher {
            screen,
            shown: None,
            jobs: Some(assets::spawn_decoders()),
            assets: None,
            icons: Icons::new(),
            dev_nav,
            settings: settings::SettingsState::new(),
            logs: logs::LogsState::new(),
            last_play: None,
        }
    }

    /// Where a sidebar nav click goes. Only Play and Logs exist so far.
    pub fn nav_target(&self, i: usize) -> Option<Screen> {
        match i {
            0 => Some(Screen::Home),
            5 => Some(Screen::Logs),
            _ => None,
        }
    }
}

impl App for Launcher {
    fn init(&mut self, gfx: &mut Gfx) {
        self.assets = Some(self.jobs.take().expect("init once").upload(gfx));
    }

    fn frame(&mut self, ui: &mut Ui) {
        if self.shown != Some(self.screen) {
            self.shown = Some(self.screen);
            ui.restart_entrance();
            self.logs.list_t0 = ui.time();
        }
        let go = match self.screen {
            Screen::Home => home::draw(self, ui),
            Screen::Settings => settings::draw(self, ui),
            Screen::Logs => logs::draw(self, ui),
        };
        if let Some(s) = go {
            self.screen = s;
        }
    }
}

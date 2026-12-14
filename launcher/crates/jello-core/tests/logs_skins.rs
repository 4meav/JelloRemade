mod common;

use jello_core::*;

fn line(time: &str, level: Level, source: &str, message: &str) -> RunLine {
    RunLine { time: time.into(), level, source: source.into(), message: message.into(), continuation: false }
}

#[test]
fn run_log_records_lines_and_outcome() {
    let (_t, paths) = common::temp_paths();
    let store = RunLogStore::new(&paths);
    let mut w = store.begin_at("default", 1_000).unwrap();
    assert!(w.record().running());
    w.append(&line("21:14:02", Level::Info, "main", "Loading Minecraft 26.3")).unwrap();
    // Visible to a reader while the game is still running.
    assert_eq!(store.read("default", "run-1000").unwrap().len(), 1);
    w.append(&line("21:14:04", Level::Warn, "mixin", "Optional mixin skipped")).unwrap();
    w.append(&RunLine { message: "at Foo.bar(Foo.java:1)".into(), level: Level::Error, continuation: true, ..RunLine::default() }).unwrap();
    assert_eq!(store.read_from("default", "run-1000", 1).unwrap().len(), 2);

    let rec = w
        .finish_at(RunOutcome { exit_code: Some(1), crashed: true, crash_report: Some("crash-reports/c.txt".into()), likely_cause: Some("a mod".into()) }, 14_000)
        .unwrap();
    assert_eq!(rec.duration_ms(), Some(13_000));

    let runs = store.list("default");
    assert_eq!(runs.len(), 1);
    assert_eq!(runs[0], rec);
    assert!(runs[0].crashed && !runs[0].running());
    assert_eq!(runs[0].exit_code, Some(1));
    assert_eq!(runs[0].crash_report.as_deref(), Some(std::path::Path::new("crash-reports/c.txt")));

    let lines = store.read("default", "run-1000").unwrap();
    assert_eq!(lines.len(), 3);
    assert_eq!(LevelCounts::of(&lines), LevelCounts { all: 2, warnings: 1, errors: 0 });
    assert!(lines[0].matches("loading"));
    assert!(lines[1].matches("MIXIN"));
    assert!(!lines[0].matches("zzz"));
    assert_eq!(lines[0].to_text(), "21:14:02 INFO main Loading Minecraft 26.3");
}

#[test]
fn run_log_keeps_only_the_last_ten_runs_per_profile() {
    let (_t, paths) = common::temp_paths();
    let store = RunLogStore::new(&paths);
    for i in 0..13 {
        let mut w = store.begin_at("default", 1_000 + i).unwrap();
        w.append(&line("00:00:00", Level::Info, "main", &format!("run {i}"))).unwrap();
        w.finish_at(RunOutcome::default(), 2_000 + i).unwrap();
    }
    store.begin_at("other", 5).unwrap();
    let runs = store.list("default");
    assert_eq!(runs.len(), RUNS_KEPT);
    assert_eq!(runs[0].id, "run-1012"); // newest first
    assert_eq!(runs[9].id, "run-1003");
    for gone in ["run-1000", "run-1001", "run-1002"] {
        assert!(!store.file_of("default", gone).exists());
        assert!(store.read("default", gone).is_err());
    }
    assert!(store.file_of("default", "run-1003").is_file());
    let files = std::fs::read_dir(paths.profile_logs_dir("default")).unwrap().count();
    assert_eq!(files, RUNS_KEPT + 1); // logs + index.json
    assert_eq!(store.list("other").len(), 1); // another profile is untouched
}

#[test]
fn run_log_same_millisecond_and_unfinished_runs() {
    let (_t, paths) = common::temp_paths();
    let store = RunLogStore::new(&paths);
    let a = store.begin_at("p", 7).unwrap();
    let b = store.begin_at("p", 7).unwrap();
    assert_ne!(a.record().id, b.record().id);
    drop(a); // launcher died: the run stays listed as not ended
    assert!(store.list("p").iter().all(|r| r.running()));
    assert!(store.list("nobody").is_empty());
}

#[test]
fn run_log_reader_skips_bad_lines_and_old_runs_finish_quietly() {
    let (_t, paths) = common::temp_paths();
    let store = RunLogStore::new(&paths);
    let mut w = store.begin_at("p", 1).unwrap();
    w.append(&line("1", Level::Info, "a", "one")).unwrap();
    std::fs::OpenOptions::new().append(true).open(store.file_of("p", "run-1")).unwrap().write_all_ok(b"{ torn line\n");
    w.append(&line("2", Level::Error, "a", "two")).unwrap();
    assert_eq!(store.read("p", "run-1").unwrap().len(), 2);
    // Unknown level names read back as INFO.
    std::fs::write(store.file_of("p", "run-1"), "{\"level\":\"FATAL\",\"message\":\"x\"}\n").unwrap();
    assert_eq!(store.read("p", "run-1").unwrap()[0].level, Level::Info);
    // Finishing a run that has since been pruned does not fail.
    let old = store.begin_at("q", 1).unwrap();
    for i in 2..13 {
        store.begin_at("q", i).unwrap();
    }
    old.finish(RunOutcome::default()).unwrap();
    assert_eq!(store.list("q").len(), RUNS_KEPT);
}

trait WriteAllOk {
    fn write_all_ok(self, b: &[u8]);
}
impl WriteAllOk for std::fs::File {
    fn write_all_ok(mut self, b: &[u8]) {
        use std::io::Write;
        self.write_all(b).unwrap();
    }
}

#[test]
fn skin_import_validates_png_size() {
    let (t, paths) = common::temp_paths();
    let mut lib = SkinLibrary::open(&paths).unwrap();
    let src = t.path().join("in");
    std::fs::create_dir_all(&src).unwrap();

    common::write_png(&src.join("Summer.png"), 64, 64);
    let s = lib.import_file(&src.join("Summer.png"), None, SkinModel::Classic).unwrap().clone();
    assert_eq!((s.id.as_str(), s.name.as_str()), ("summer", "Summer"));
    assert!(lib.png_path("summer").is_file());

    common::write_png(&src.join("old.png"), 64, 32);
    assert!(lib.import_file(&src.join("old.png"), Some("Old format"), SkinModel::Slim).is_ok());

    common::write_png(&src.join("big.png"), 128, 128);
    let e = lib.import_file(&src.join("big.png"), None, SkinModel::Classic).unwrap_err();
    assert!(e.to_string().contains("128x128"), "{e}");
    common::write_png(&src.join("tiny.png"), 32, 32);
    assert!(lib.import_file(&src.join("tiny.png"), None, SkinModel::Classic).is_err());

    std::fs::write(src.join("fake.png"), b"not a png at all").unwrap();
    assert!(lib.import_file(&src.join("fake.png"), None, SkinModel::Classic).is_err());
    // Right header, damaged pixel data.
    let mut bad = common::png_bytes(64, 64);
    bad.truncate(bad.len() / 2);
    std::fs::write(src.join("trunc.png"), bad).unwrap();
    assert!(lib.import_file(&src.join("trunc.png"), None, SkinModel::Classic).is_err());
    assert!(lib.import_file(&src.join("missing.png"), None, SkinModel::Classic).is_err());
    assert!(lib.import_file(&src.join("Summer.png"), Some("  "), SkinModel::Classic).is_err());

    assert_eq!(lib.list().len(), 2);
    let leftovers: Vec<_> = std::fs::read_dir(paths.skins_dir()).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().into_owned()).collect();
    assert_eq!(leftovers.len(), 3, "{leftovers:?}"); // two pngs + library.json, no partial files
}

#[test]
fn skin_library_rename_model_select_delete_persist() {
    let (_t, paths) = common::temp_paths();
    let mut lib = SkinLibrary::open(&paths).unwrap();
    lib.import_bytes(&common::png_bytes(64, 64), "Night", SkinModel::Classic).unwrap();
    lib.import_bytes(&common::png_bytes(64, 64), "Night", SkinModel::Slim).unwrap();
    assert_eq!(lib.list()[1].id, "night-2");
    lib.rename("night", "Knight").unwrap();
    lib.set_model("night", SkinModel::Slim).unwrap();
    lib.select("night-2").unwrap();
    assert!(lib.select("nope").is_err());

    let lib2 = SkinLibrary::open(&paths).unwrap();
    assert_eq!(lib2.get("night").unwrap().name, "Knight");
    assert_eq!(lib2.get("night").unwrap().model, SkinModel::Slim);
    assert_eq!(lib2.selected().unwrap().id, "night-2");

    let mut lib = lib2;
    lib.delete("night-2").unwrap();
    assert!(lib.selected().is_none());
    assert!(!lib.png_path("night-2").exists());
    assert!(paths.trash_dir().join("skins").read_dir().unwrap().next().is_some());
    assert!(lib.delete("night-2").is_err());
    // A PNG deleted behind our back drops out of the library on load.
    std::fs::remove_file(lib.png_path("night")).unwrap();
    assert!(SkinLibrary::open(&paths).unwrap().list().is_empty());
}

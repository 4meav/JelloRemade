# Capture fixtures (new client)

`run/` is copied over the new client's run directory before every capture run (`new-client-run.sh` deletes
`run/sigma5` and `run/jello` first), so no state leaks between runs. The files are the same as the old capture
fork's `capture/fixtures/run/`, which keeps all but the maps in `sigma5/`:

- `jello/config.json`: the default config with HQ blur on, 4 module keybinds and Click GUI on Right Shift.
- `jello/profiles/Default.profile`.
- `jello/alts.json`: 3 offline alts (CaptureAlt, SecondAlt, Third_Alt_Name).
- `jello/maps/local/capture/waypoints.json`: 2 waypoints (Home, Outpost). The new client imports them into
  `jello/waypoints/local_capture.json`.

They contain no personal data. Keep them in sync with the fork; `old-client-capture.patch` carries the fork's copy.

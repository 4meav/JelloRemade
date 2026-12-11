# Dev rules: read before touching code

Full detail: `MIGRATION_PLAN.md` §4.4–4.5. Lane cards: §5–6.

1. **Know your lane.** Your session brief names a lane (F1–F4, V, A, B, C1, C2, D, W1, W2, M1–M7). Write only the paths that lane owns (plan §4.2 and your card). Read anything.
2. **Old code is read-only.** Never modify `D:\Projects\SigmaRebase` or `D:\Projects\SigmaRebase-upstream`. Port from the upstream snapshot (`f07acc6b`).
3. **Git:**
   - Work in your own worktree on branch `lane/<id>`.
   - Commit often to that branch.
   - Never push to a remote.
   - Only the integrator merges into `main`.
4. **Frozen after the `contracts-v1` tag:**
   - `build.gradle.kts`, `gradle.properties`, `fabric.mod.json`
   - `ModuleManager.java`
   - event classes
   - the Module and settings API
   - the `pathing`, `waypoint` and `hud` interfaces
   - `Client.java`

   To change one, append a request to `docs/CONTRACT_CHANGES.md`, tell the integrator, and work around it inside your own files meanwhile.
5. **Mixins:**
   - Use your lane's own `sigma.<lane>.mixins.json`.
   - Use MixinExtras injectors; never `@Overwrite`.
   - Prefer accessor mixins over the class tweaker. If you must touch the class tweaker, stay inside your lane's comment-delimited section.
6. **No raw GL.** GUI and HUD code draws only through the compat layer (`compat.gl.*`, `RenderUtil*`, Slick). New screens are built from Sigma's own widget library, so they look native.
7. **Port GUI code verbatim.** Change only imports and Mojang API renames. Generated names (`ClassNNNN`/`methodNNNN`) in GUI code stay as-is until the visual gallery is green.
8. **Ground truth** is the 26.3 sources (`gradlew genSources`), the NeoForge 26.3 primer and the Fabric 26.3 blog. Research docs sometimes cite 26.4 APIs; check them.
9. **Keep the build green.**
   - Run `gradlew build` before handing in.
   - An unfinished module stays `@InDevelopment` rather than breaking the build.
   - Do not port the upstream bugs listed in the research docs.
10. **Excluded features** are never built: ServerCrasher, Spammer/Jargon, Meteor Spam/MessageAura, BookBot Random mode, or any server-crash or lag exploit.
11. **No GPL code.** Never copy code from Meteor, Wurst, LiquidBounce or ViaFabricPlus; use them for architecture reference only.
12. **Session memory.** At the end of a work session, update `latest.md`, append to `completed_tasks.md`, and adjust `pending_tasks.md`.

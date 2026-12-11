# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.
## CR-W1-1: Baritone dependency (W1 → integrator, build.gradle) — 2026-12-11
- **What:** vendored official `libs/baritone-api-fabric-1.20.0.jar` (unmodified, SHA-256 `49adfc06…cbca6`, LGPL-3.0; see `libs/README.md`), as `compileOnly` + `include` (jar-in-jar) + `localRuntime` (dev runs), a SHA-256 check before `compileJava`, and the license texts in the release jar's `META-INF/licenses/`.
- **Why:** MIGRATION_PLAN D10 and the W1 card: one-click Goto must work with zero setup.
- **Tested** on lane-w1 with `gradlew build` (Loom 1.19.7): the nested jar is byte-identical, `-PnoBaritone` drops it from `runtimeClasspath`, and a wrong hash fails the build. `include files(...)` does **not** work in Loom 1.19 ("not a module component"), hence the `flatDir` repository.
- **Patch** (`git apply`-able copy in the shared notes folder: `W1-baritone-build.patch`):

```diff
diff --git a/build.gradle b/build.gradle
index aa722bb..c671866 100644
--- a/build.gradle
+++ b/build.gradle
@@ -9,8 +9,25 @@ base {
 
 repositories {
 	// Mod/library mavens are added here by the integrator when a lane requests a dependency.
+	// W1: vendored jars in libs/ (Baritone). Resolved as module components so Loom can nest them.
+	flatDir { dirs 'libs' }
 }
 
+// W1: vendored Baritone, checked against libs/*.sha256 before compiling.
+def baritoneJar = file('libs/baritone-api-fabric-1.20.0.jar')
+def baritoneSha = file('libs/baritone-api-fabric-1.20.0.jar.sha256')
+def verifyVendoredLibs = tasks.register('verifyVendoredLibs') {
+	inputs.files(baritoneJar, baritoneSha)
+	doLast {
+		def expected = baritoneSha.text.trim().split(/\s+/)[0].toLowerCase()
+		def actual = java.security.MessageDigest.getInstance('SHA-256').digest(baritoneJar.bytes).encodeHex().toString()
+		if (actual != expected) {
+			throw new GradleException("SHA-256 mismatch for ${baritoneJar.name}: expected ${expected}, got ${actual}")
+		}
+	}
+}
+tasks.named('compileJava') { dependsOn verifyVendoredLibs }
+
 loom {
 	accessWidenerPath = file("src/main/resources/sigma.classtweaker")
 }
@@ -21,6 +38,14 @@ dependencies {
 	implementation "net.fabricmc:fabric-loader:${project.loader_version}"
 	implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
 
+	// W1: vendored official Baritone (LGPL-3.0, unmodified). API compile-time only; nested as jar-in-jar.
+	// A user-installed `baritone` jar in mods/ wins over the nested one (Fabric Loader root-mod priority).
+	compileOnly ':baritone-api-fabric:1.20.0'
+	include ':baritone-api-fabric:1.20.0'
+	if (!project.hasProperty('noBaritone')) {
+		localRuntime ':baritone-api-fabric:1.20.0'   // dev runClient only; `-PnoBaritone` tests the fallback
+	}
+
 	testImplementation platform("org.junit:junit-bom:5.11.4")
 	testImplementation "org.junit.jupiter:junit-jupiter"
 	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
@@ -46,6 +71,11 @@ java {
 	targetCompatibility = JavaVersion.VERSION_25
 }
 
+// W1: LGPL-3.0 notice for the nested Baritone jar (research 07 §C.5.1).
+jar {
+	from('libs/licenses') { into 'META-INF/licenses' }
+}
+
 test {
 	useJUnitPlatform()
 }
```

## CR-W1-2: C5 `pathing` and C6 `waypoint` interfaces (W1 → F3, frozen at contracts-v1) — 2026-12-11
- **What:** W1-drafted, javac-checked interface files for F3 to ship verbatim:
  - `jello/pathing/{PathingService, Pathing, NoPathing, GotoTarget, GotoOptions, GotoHandle, GotoState, PathStatus, PathSnapshot, PathListener, PathingSettings}`
  - `jello/waypoint/{Waypoint, WaypointCoords, WaypointStore, WaypointListener}`
  - plus a `managers/WaypointsManager` stub with the old public API (`getWaypoints`, `method29990/29991/29993/29998/30003`, `getWaypointHeight`, `field36375`) and `store()`
- **Source:** `prep/w1/src/main/java/com/mentalfrostbyte/jello/` on `claude/lane-w1-e9c23d`. Rationale and signatures are in the notes folder: `W1-C5-C6-proposal.md`.
- **Why it differs from the §3.3 sketch:**
  - `goTo` returns the orchestrated goto handle.
  - Pause is per owner.
  - Added `walkInDirection` (M2), `pickup`/`clearArea` (M7), `executeCommand` (D), `settings()` (W2) and `setOverride` (Jesus, Step, NoFall).
  - `Waypoint` gains `createdAt` and `linkedId` (portal pairing).

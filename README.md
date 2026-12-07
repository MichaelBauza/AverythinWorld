# Averythin World

A top-down, point-and-click colony sim for Android about deeply simulated people: needs, emotions,
memories, personalities, ambitions, skills, relationships, and bodies that can be hurt and healed.

**Stage 1 — People and the wild** (this build): procedural map, six settlers, campfire camp,
foraging / woodcutting / mining, weather, seasons, social life (friends, rivals, romance, gossip, fights),
full body and injury simulation with medicine and surgery, autosave.

## Get the APK
Every push to `main` is built by GitHub Actions. Open the repo's **Releases → latest** on your phone and
download `AverythinWorld.apk`. Every build is signed with the same private key (see `tools/sign-apk.sh`), so a new build installs over the old one and keeps your save.

## One game, two versions
Gameplay (people, world, jobs, saves) is shared: change it once and both the APK and the exe get it on the next push to `main`.
Anything that should differ between phone and PC sits behind `Platform.desktop` (`ui/Platform.kt`): it is `true` only in the PC
build, so the phone app never sees PC layouts, keyboard shortcuts or the Update window. Wrap a PC-only change as
`if (Platform.desktop) { ... } else { ...phone version... }`. For a bigger PC-only screen or panel, put it in a new class and
create it only when `Platform.desktop` is true.

## Get the PC version
Download `AverythinWorld.exe` from the [`pc` release](https://github.com/MichaelBauza/AverythinWorld/releases/tag/pc) (64-bit Windows, one file, nothing to
install). Each start it looks there for a newer version and offers to update itself. `Build PC` publishes every build that passes its tests;
write what changed in `desktop/WHATS_NEW.txt`, which the update pop-up shows. The exe unpacks itself to
`%LOCALAPPDATA%\Averythin World`; saves are kept in `%APPDATA%\Averythin World`.

## Controls
- Drag to pan, pinch to zoom.
- Tap a person (or their name in the strip at the top) to inspect them.
- With someone selected: tap ground to send them, tap a tree / bush / boulder to put them to work.
- Tools: Chop, Harvest, Mine, Clear — tap or drag to mark tiles; people take the jobs on their own.
- Health tab: plan surgery or amputation; healers bandage, stitch and set bones by themselves.

## Code layout
- `app/src/main/java/com/averythin/world/sim/` — the simulation, plain Kotlin with no Android code.
- `app/src/main/java/com/averythin/world/ui/` and `MainActivity.kt` — Android rendering and panels.
- `desktop/` — the PC version. It compiles the same game sources against a small stand-in for Android (`desktop/src/android/java/android`)
  drawn with Java2D, so a new feature in the game reaches both. `SelfTest.kt` plays a script and takes pictures.

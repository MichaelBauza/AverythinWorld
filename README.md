# Averythin World

A top-down, point-and-click colony sim for Android about deeply simulated people: needs, emotions,
memories, personalities, ambitions, skills, relationships, and bodies that can be hurt and healed.

**Stage 1 — People and the wild** (this build): procedural map, six settlers, campfire camp,
foraging / woodcutting / mining, weather, seasons, social life (friends, rivals, romance, gossip, fights),
full body and injury simulation with medicine and surgery, autosave.

## Get the APK
Every push to `main` is built by GitHub Actions. Open the repo's **Releases → latest** on your phone and
download `AverythinWorld.apk`. Every build is signed with the same private key (see `tools/sign-apk.sh`), so a new build installs over the old one and keeps your save.

## Controls
- Drag to pan, pinch to zoom.
- Tap a person (or their name in the strip at the top) to inspect them.
- With someone selected: tap ground to send them, tap a tree / bush / boulder to put them to work.
- Tools: Chop, Harvest, Mine, Clear — tap or drag to mark tiles; people take the jobs on their own.
- Health tab: plan surgery or amputation; healers bandage, stitch and set bones by themselves.

## Code layout
- `app/src/main/java/com/averythin/world/sim/` — the simulation, plain Kotlin with no Android code.
- `app/src/main/java/com/averythin/world/ui/` and `MainActivity.kt` — Android rendering and panels.

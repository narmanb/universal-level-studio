# Universal Level Studio

An offline Android level editor for game-specific ZIP packs, built in this
NotTiled fork. The Studio target shares NotTiled's terrain corner propagation
and variant lookup with the original editor. It has its own Android canvas,
touch controls and project storage. The full classic editor is available
through an optional integrated build.

[Build and phone checklist](docs/STUDIO_TESTING.md) ·
[Autotiling rules and Ruin Digger example](docs/AUTOTILING.md) ·
[Game pack format](docs/GAME_PACK_SPEC.md) ·
[Map format](docs/MAP_FORMAT.md) ·
[AI game integration](docs/AI_GAME_INTEGRATION.md) ·
[Baseline and license notes](docs/STUDIO_PLAN.md)

![Studio with both panels in landscape](docs/screens/both.png)

## First room

1. Launch the app to open [Reedbank](studio/src/main/assets/Reedbank.zip).
   Tap the level name at the top for File, Projects, ZIP import, new levels,
   notes and exports. The sample is already installed.
2. Open ☰, search for Water and drag on the map. Toggle Auto to paint raw
   tiles. Pinch with two fingers to zoom and pan. Hand pans with one finger.
   Switch Direct to Classic to pan quickly or hold before painting.
3. Tap the active tool for shapes and selection. Swipe the bottom strip for
   more tools and recent sprites. Hold an asset to favorite it. Use the gear
   for grid, snap, markers and brush size. Tap minus to minimize the strip.
4. Choose Slime and tap to place it. Open ▤ to edit the selection, layer
   order or visibility. Select drags a sprite or moves a single raw tile
   into an empty cell. The layer inspector can duplicate or delete it.
5. Wait for Saved. Export a level and AI handoff with the Android document
   picker. Check [the example ZIP](examples/landing.level.zip) with the
   included readers. Each export backs up one map plus the pack snapshot.

Studio v1 supports orthogonal maps and static sprite frames. Panels switch
sides on narrow phones and coexist on wider screens. It does not execute
game logic, import arbitrary TMX into the pack workspace, generate missing
art or implement multi-tile clipboard stamps, animated previews, scatter,
custom panel resizing, isometric or 3D editing. Existing NotTiled projects
stay in the classic workflow. Updates preserve the older project and
reject incompatible migrations.

Studio modifications and the original Reedbank demonstration are provided
under GPL-3.0-or-later. See [the notices](studio/src/main/assets/NOTICE.txt)
and [the GPL](LICENSE.md). Game owners retain their own map and asset rights.
Review third-party art terms before sharing an export.

---

## Upstream NotTiled README

# NotTiled

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0.html)
[![Latest Release](https://img.shields.io/github/v/release/wandsmire/NotTiled)](https://github.com/wandsmire/NotTiled/releases/latest)

NotTiled is a powerful, open-source 2D and 3D map editor built for gamers and developers. Inspired by the popular Tiled Map Editor, NotTiled is optimized from the ground up for touch devices and mobile screens, enabling you to build, customize, and prototype game maps directly from your Android device or desktop.

Whether you are designing tactical maps for *Rusted Warfare*, dungeon levels for *Remixed Dungeon*, farm layouts for *Stardew Valley*, or prototyping your own custom games, NotTiled provides a robust suite of tools to bring your worlds to life in both 2D and full 3D views.

> **Maintenance:** NotTiled is a hobby project I maintain in my spare time. Bug reports are welcome and do get fixed, but replies and updates can take a while, and not every feature request will happen. Pull requests are appreciated.
>
> Report bugs in [GitHub Issues](https://github.com/wandsmire/NotTiled/issues) or on Discord. A log, screenshot or the map file helps a lot.

---

## 🌟 Key Features

* **Dual-Mode Rendering (2D & 3D):**
  * Seamlessly toggle between classic 2D grid mapping and an **Interactive 3D Mode**.
  * Real-time 3D rendering with height layering, dynamic shadows, and camera-relative controls.
  * Pitch/yaw rotation, zoom, and automated boundary-based face culling for high-performance 3D mapping.
* **Optimized Mobile UX:**
  * Intuitive touch-screen navigation, multi-finger drag/zoom, and radial tool menus.
* **Built-in Assets & Utilities:**
  * Interactive **PNG Editor** to create or refine sprites on the fly.
  * Automated **Random Map Generator** and **Tileset Generator**.
* **Wide File Format Support:**
  * Import and export standard `.tmx` (XML), `.json`, and `.png` map and tileset formats.
* **Cross-Platform Compatibility:**
  * Native builds for Android, Windows, macOS, and Linux.

---

## 🛠️ Installation & Building

### Prerequisites
* **Android SDK** and **Gradle** (configured via Android Studio).

### Building from Source
To compile NotTiled on your machine:
```bash
git clone https://github.com/wandsmire/NotTiled.git
cd NotTiled
./build_debug.sh
```
Or open the project in **Android Studio** and click **Run**.

---

## 📄 License

This project is licensed under the **GNU General Public License v3.0 (or later)**.

To view a copy of this license, visit [gnu.org/licenses/gpl-3.0.html](https://www.gnu.org/licenses/gpl-3.0.html) or see the [LICENSE.md](LICENSE.md) file.

Versions prior to this relicensing were distributed under CC BY-SA 4.0; that license still applies to those earlier releases.

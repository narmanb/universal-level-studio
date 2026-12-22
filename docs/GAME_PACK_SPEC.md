# Studio game pack format

A ZIP contains UTF-8 `pack.json` at its root and project-owned PNGs under
`assets/`. Definitions are inline. There are no external URLs, scripts, or
engine plug-ins. Only the definitions and referenced images are part of a
portable snapshot. Keep licensing information with your game and secure
permission to share each image before exporting it.

See [the complete example](../studio/demo/pack.json) and its
[installable ZIP](../studio/src/main/assets/Reedbank.zip). From the repo root,
run `python studio/tools/pack.py path/to/game-pack MyGame.zip`. The builder
packages the referenced files. Import in Studio to validate. Only regenerating
the example with `python studio/tools/pack.py --demo` requires Pillow.

## Minimal pack

Supply a PNG at the path below. Without starter maps Studio creates a blank
32 × 24 room. All v1 grids are finite, orthogonal, with pixels increasing right
and down. Side-view and overhead games use the same coordinates.

```json
{
  "schemaVersion": 1, "packId": "mygame", "packVersion": "1.0.0",
  "displayName": "My Game", "tileWidth": 16, "tileHeight": 16,
  "layers": [{"id": "ground", "name": "Ground", "kind": "tile"}],
  "assets": [
    {"id": "sand", "displayName": "Sand", "category": "Terrain/Coast",
     "kind": "tile", "image": "assets/sand.png", "defaultLayerId": "ground"}
  ]
}
```

All keys above are required except that invisible markers omit image.
IDs match `[a-z0-9][a-z0-9._-]{0,63}` and are unique per collection. Labels
are nonblank and at most 160 UTF-16 code units. Use three dotted version
integers with 1–8 digits each and no leading zeros. Tile dimensions are
integers from 1 through 512. Optional `starterMaps` holds up to 64
[map documents](MAP_FORMAT.md) with the same pack ID and version. All their
nonempty map references must resolve within the starter set.

## Layers, art and entities

* Define 1–64 layers in back-to-front order. Each needs id, name and kind
  (tile or object). Defaults are visible true, locked false, opacity 1 (0–1).
  Optional `allowedKinds` is a list containing tile for tile layers or a subset
  of entity, trigger and collision for object layers. Put content in maps.
* Define 1–10240 assets (4096 through Studio 0.3). An asset's category is a slash-delimited path up to
  eight components deep. Optional tags are searchable strings. A compatible
  defaultLayerId is required. The optional integer `frame` array gives source
  x, y, width, height in pixels, including atlas margins in the computed x/y.
  Omit it for the full PNG. Tiles are drawn into one grid cell.
* Assets with kind entity require an image and entityTypeId. Rectangular
  trigger and collision assets require entityTypeId and omit image and frame.
  Their initial size is one cell. Origin defaults to originX 0.5, originY 1.0.
  Both are fractions in [0,1] of the displayed width and height.
* Optional `entities` contains up to 512 definitions, each with a unique
  typeId, a fields list (default empty, up to 64) and optional maxInstances
  (per map, 0 or omitted means unlimited). Give the player its own type and
  use 1 only when the game requires at most one spawn. Studio imposes no
  minimum. Roles and behavior are defined by the game.

```json
{
  "typeId": "enemy.slime",
  "fields": [
    {"id":"health","label":"Health","type":"integer","min":1,"default":25},
    {"id":"mode","label":"Mode","type":"enum","options":{"idle":"Idle","patrol":"Patrol"},"default":"idle"},
    {"id":"respawn","label":"Respawn","type":"boolean","default":false}
  ]
}
```

Each field requires id, label, type and a typed default. String-valued types
are string, text (multiline), enum, asset, entity (instance ID on this map)
and map (map ID in this project). Empty reference strings mean unset.
An enum requires an options object mapping stable values to display labels.
Strings allow 8192 code units. Boolean uses JSON true/false. Integer and
decimal require finite numbers, optionally constrained by inclusive min/max
and a positive step measured from min or zero. Use exactly representable
integers for interoperability with JavaScript. Unknown instance properties
are retained. Missing declared fields take their defaults.

## Terrain adapter

The optional `corners` array on a tile stores logical center asset IDs in
NotTiled order, top left, top right, bottom left, bottom right. A grass center
uses `["grass","grass","grass","grass"]`. A bank with water on the left uses
`["water","grass","water","grass"]`. Supply one actual frame per pattern,
including all 16 patterns for a complete two-terrain pair. Do not assign
duplicate patterns. There is no generated transition art.

Studio resolves IDs to temporary numbers for the same TerrainRules.terrainInt
and variant index used by NotTiled's Terrainify and tileset. A center brush
updates shared corners of the eight existing neighboring terrain cells.
A missing pattern leaves that neighbor intact and reports a warning.
Blank cells stay blank. Erasure clears the cell and can restore neighbors
from uniform outside corners. Manual stamps, mixed frames and unruled tiles
do not propagate. Native TSX, Wang sets, random variants and macro paths
are outside v1. Convert compatible corner definitions to these stable IDs.

## Import and migration

The running validators are [Model](../studio/src/main/java/studio/Model.java),
[JsonGuard](../studio/src/main/java/studio/JsonGuard.java),
[Archive](../studio/src/main/java/studio/Archive.java) and
[Library](../studio/src/main/java/studio/Library.java). The tests exercise
these classes through actual ZIPs.

* ZIP32 only, up to 2048 entries, 64 MiB input and total expanded,
  20 MiB per entry. Above 64 KiB, expansion cannot exceed 200×. No encrypted,
  absolute, linked, duplicate (case-insensitive) or conflicting entries.
  Use slash-separated ASCII paths up to 220 characters, components up to
  100 starting with a letter, digit or underscore, then those characters,
  spaces, hyphens or dots. No trailing spaces or dots.
* PNG dimensions up to 4096 per side, 12 million decoded pixels total across
  distinct referenced files. Frames must fit. Leave headroom for map data,
  summary, preview and optional Tiled frames within the ZIP limits.
* Strict JSON, unique keys, nesting below 32, up to 1.5 million values,
  50,000 containers, 250,000 fields, keys up to 256 and strings up to 16,384
  code units per document. Unknown top-level keys have no guaranteed meaning.
* Imports stage privately and require confirmation. A newer pack copies maps
  into a new version and applies new field defaults. Existing layer stacks
  remain intact. New default layers apply to new maps. In Studio 0.4+
  a new layer definition with `addOnUpgrade: true` also inserts an empty
  layer into upgraded copies after the preceding available default. Existing
  IDs are preserved and previously deleted defaults stay deleted. Removed definitions
  still in use, changed grid size or incompatible values block migration.
  Open the old project in Projects to roll back. Older or duplicate pack
  imports are rejected. A level ZIP may use an installed version only if the
  manifest and referenced art are byte-identical. A colliding map ID creates
  a copy with a new ID, with typed self-links adjusted. No project is uploaded.

## Pack schema 2 and neighbor terrain

See the [autotiling guide and working pack generator](AUTOTILING.md).

Studio 0.2 and later read both pack schemas. Patterns require 0.3 or later. Use pack schema 2 when adding
`neighborTerrains` or `connectGroup`. Map and package manifests still use
schema 1, including when they reference a schema 2 pack.

A tile participates in neighbor autotiling when its asset ID appears in a
rule's variants table. Other assets can use corner rules or remain manual.
Do not assign a variant to more than one rule or combine it with corners.

| Rule field | Meaning |
| --- | --- |
| `id` | Stable terrain family ID |
| `match` | `occupied` matches any tile in the current layer, `family` matches the same rule, and `group` matches tiles with the same `connectGroup` |
| `neighbors` | 4 (default) or 8 |
| `outsideMatches` | Treat out-of-map cells as matching, default false |
| `gateDiagonals` | For eight neighbors, count a diagonal only where both bordering sides match, default false |
| `invert` | Invert the mask after testing connectivity and gating, default false |
| `patternWidth`, `patternHeight` | Optional dimensions in tiles, each 1–64, default 1 |
| `variants` | 16 or 256 masks, each with `patternWidth × patternHeight` asset IDs. A repeated ID reuses a frame. Null leaves the existing tile alone and produces a warning when used |

The mask bits are N, E, S, W (1, 2, 4, 8), then NE, SE, SW, NW
(16, 32, 64, 128). For group rules, use the same `connectGroup` on all the
family's assets. Manual tiles may declare a group so connected terrain can
recognize their edges. A pack can declare up to 256 rules.

List masks in numeric order. Within each mask, list pieces left to right,
then top to bottom. Studio anchors the pattern at map cell (0, 0). A 4×4
pattern with four neighbors uses 256 entries. Cell (x, y) selects entry
`mask * 16 + (y % 4) * 4 + (x % 4)`, so separate strokes line up.
For upgrades from single-frame terrain, keep the previous asset ID as
the first piece of each mask. Studio uses that ID to select the matching
piece in the upgraded copy, preserving the saved edge shape.

Ruin Digger rock uses four neighbors, `match: "occupied"`, `invert: true`,
and `outsideMatches: true`. Its mask describes exposed sides in the same
order as the game's atlas. An erase or paint updates the edited cell and
its adjacent cells in that layer. Other layers and manual tile sprites stay
as authored. With Auto off, edits use the exact selected tile. With Auto
on, Fill treats different sprites from the same family as the same terrain.
Existing maps keep their saved Auto setting when a pack is upgraded.

## Map size presets

Studio 0.5 reads the optional top-level `sizePresets` array in either pack
schema. Each of up to 32 entries has a `name`, `width` in columns, and
`height` in rows. Studio shows the entries in order under **New level**.
**Custom** allows dimensions within Studio's map limits. Presets guide
creation. They do not change the map JSON or enforce game-specific rules.

The Neon Descent Godot floor generator's eight size options can be copied
into a game pack. Verify the list against the game's
`scripts/world/floor_gen.gd` when the generator changes.

```json
{
  "sizePresets": [
    {"name": "Room", "width": 14, "height": 9},
    {"name": "Room with foundation", "width": 14, "height": 12},
    {"name": "Wide room", "width": 28, "height": 9},
    {"name": "Wide room with foundation", "width": 28, "height": 12},
    {"name": "Tall room", "width": 14, "height": 21},
    {"name": "Tall room with foundation", "width": 14, "height": 24},
    {"name": "Big room", "width": 28, "height": 21},
    {"name": "Big room with foundation", "width": 28, "height": 24}
  ]
}
```

A game-side converter still needs to write the game's chunk schema and
validate its room roles, entry points and placement rules.

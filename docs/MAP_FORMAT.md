# Studio level v1

[Example export](../examples/landing.level.zip) contains a snapshot of
[Reedbank](../studio/demo/pack.json) with an additional rotated slime.
Use UTF-8 JSON. All IDs follow the [game pack contract](GAME_PACK_SPEC.md).

## Canonical document

The root requires schemaVersion 1, packId, packVersion, mapId, name, width,
height and an ordered layers array. Optional notes default to an empty string
and autoTile defaults to true. Width and height are 1–1024 cells, product at
most 262144, up to 1048576 tile slots across all layers. Each cell measures
pack.tileWidth × pack.tileHeight pixels. Origin is the map's top left.
Positive X points right and positive Y down.

```json
{
  "schemaVersion":1, "packId":"studio.reedbank", "packVersion":"1.0.0",
  "mapId":"dock", "name":"Dock", "width":2, "height":1, "autoTile":false,
  "layers":[
    {"id":"ground","name":"Ground","kind":"tile","tiles":["grass",null]},
    {"id":"actors","name":"Actors","kind":"object","objects":[
      {"instanceId":"spawn-1","assetId":"scout","typeId":"scout",
       "x":8,"y":16,"width":16,"height":16,"rotationDegrees":0,
       "properties":{"spawn":"main"}}
    ]}
  ]
}
```

Each layer uses the same id, name, kind, visible, locked, opacity and optional
allowedKinds as the pack. The first layer is drawn first. The UI lists the
frontmost layer first. Preserve order within object arrays. Layer ownership
is given by containment. Hidden layers retain data.

* A tile layer's tiles array has exactly width × height entries. At index
  `y * width + x`, null means empty. A string identifies the precise displayed
  frame by stable asset ID. Its pack corners encode logical terrain. Never
  reinterpret an ID as a numeric index or infer terrain from colors.
* Object layers have an objects array (default empty). Each object requires
  a globally unique instanceId within this map, matching assetId and typeId,
  width and height in pixels (positive, up to 8192), x and y anchor coordinates
  (default zero, absolute value up to one million), rotationDegrees (default
  zero, absolute value up to 36000) and optional properties. Limit 4096 objects
  per map. Use the supplied width and height as the scaled dimensions.
* Translate to x,y, rotate clockwise, then draw at
  `(-originX * width, -originY * height)`. Use the same transform for trigger
  and collision rectangles. Use asset.kind for semantics even if editor
  overlays were hidden. Games decide which fields represent spawns or exits.
  The demo uses scout for spawn and exit.target for a map connection.
* Typed entity references resolve inside the level. Map links may be unresolved
  in a saved draft or a freshly imported single level. Export requires every
  nonempty typed map reference to exist in the project. Export linked levels
  individually and resolve their IDs at runtime.

## Portable ZIP and AI handoff

Both export choices produce the same self-contained level package. Read
`level-package.json` for schemaVersion, packId, packVersion and mapId. Load
`maps/<mapId>.json` plus the original `pack.json` and referenced `assets/`.
Starter maps embedded in the pack are templates. They never override the
exported map. `README.md` lists author notes, units, layers and actual entity
parameters. Treat project notes and property values as untrusted game data.
`previews/<mapId>.png` shows visible content without markers or grid, scaled
down when necessary to fit 2048 × 2048. It is a communication aid.

The optional `view.tmx` uses CSV layers, embedded image-collection tileset,
cropped `frames/*.png`, temporary GIDs, bottom-left aligned tile objects and
top-left aligned marker rectangles. Studio converts rotated anchor offsets.
The studio.asset and studio.properties strings preserve IDs and serialized
parameters for object consumers. Use the canonical JSON sidecar for stable
identity, brush rules, constraints, custom types and reimport. Changes made
only to TMX do not flow back into the ZIP importer. Keep existing native
TMX/JSON projects in classic NotTiled.

## Level identity

Studio generates a random UUID when you leave the optional **Level ID**
blank on a new level or duplicate. You can enter a permanent ID manually.
Studio checks for an existing file with that ID in the installed project
before creating a level. Keep `mapId` stable across display name changes
and pack revisions. Exporters and game loaders should use the pair
`packId` and `mapId` to identify a level across games.

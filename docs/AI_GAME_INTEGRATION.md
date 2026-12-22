# Integrating a game

Copy the following request into a coding session that can read your game
repository. Include [autotiling rules](AUTOTILING.md), [the pack contract](GAME_PACK_SPEC.md), [the map
contract](MAP_FORMAT.md) and a [working export](../examples/landing.level.zip).

> Build a Universal Level Studio game pack and a level reader for this
> game. Inventory existing sprites, frame rectangles, tile size, terrain
> rules, interactions, triggers, collision and spawn conventions. Use only
> art supplied for this game that I have permission to package. Keep a
> mapping from permanent Studio IDs to game resources. Reuse those IDs in
> updates even if names or files move. Document missing art. Do not recreate
> game assets or fabricate transition frames.
>
> Write pack.json, local assets/ PNGs, compatible layer defaults, typed
> properties and one tiny starter level. Read docs/AUTOTILING.md. Check every biome,
> material and overlay against the game renderer. Use pack schema 2 for
> neighbor masks and position patterns. Map corner sets onto Studio corners.
> Verify edits across patch boundaries and document manual assets.
> For procedural chunks, copy the game generator’s supported dimensions into
> sizePresets and validate the exported map against the game’s chunk rules.
> Define the units, anchors, semantic roles, spawn constraints and level
> connections this game uses. Keep behavior in the game. Include no executable content,
> external dependencies, credentials or unrelated files in the ZIP. Build
> with studio/tools/pack.py and verify import in Studio.
>
> Add a game-side loader for the canonical maps/ JSON and its exact pack
> version. Check schema and references before creating game objects. Draw
> tiles row-major, honor ordering, visibility, frame bounds and clockwise
> transforms. Map collision rectangles and trigger parameters onto the
> game's own systems. Resolve exits by stable map ID and spawns by the
> game's declared role. Load a real Studio export as a regression fixture.
> Verify player start, a transformed object, health or other properties,
> and a transition into a second map. Document how to add the next exported
> level without recompiling Studio. Deliver the game pack ZIP, mapping,
> importer, tests and remaining limitations.

## Inspect the example

Use trusted exports for these small inspection scripts. For arbitrary
archives use the Android importer and its validation limits. These examples
inspect data. They do not create game scenes, run physics or execute scripts.

```sh
unzip -q examples/landing.level.zip -d landing
node examples/inspect.js landing
godot --headless --script examples/inspect.gd -- examples/landing.level.zip
```

For a browser run `python -m http.server 4793 --bind 127.0.0.1 -d examples`
and open [the local inspector](http://127.0.0.1:4793/inspect.html). Select
the extracted landing directory in a browser with directory input support.
It reads the chosen JSON files locally.

Check for 18 columns, 22 rows, 396 painted cells, five instances including
a collision rectangle, scout spawn at (56, 144) and a slime at (43.25, 96.5)
with health 50 and rotation 35 degrees. Replace the demo's scout check with
the spawn mapping for your own game. For a Y-up engine convert the Y axis
and rotation direction once at the integration boundary.

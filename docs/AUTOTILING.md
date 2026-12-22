# Autotiling reference for game packs

Start with the game's tile renderer and atlas generator. Record which cells
connect, how the game numbers edges and corners, how it treats map borders,
and whether it selects a second frame by position. Filenames alone do not
enable autotiling. Keep an inventory of every material, biome and overlay.

Use [pack schema 2](GAME_PACK_SPEC.md#pack-schema-2-and-neighbor-terrain)
for neighbor rules. Set `autoTile` to true in the starter map. The map and
level package still use schema 1. Patterns require Studio 0.3 or newer.
See [NeighborTerrain.java](../studio/src/main/java/studio/NeighborTerrain.java)
and [tests](../studio/src/test/java/studio/NeighborTerrainTest.java).

## Choose a rule for each brush

| Game behavior | Studio representation |
| --- | --- |
| A path joins itself | `match: "family"` |
| Different surfaces join within one class | `match: "group"` with the same `connectGroup` on every participating asset |
| All filled cells on this layer join | `match: "occupied"` |
| Texture repeats by position only | Repeat the same patch for every mask |
| Four corner labels define a transition | Use [corners](GAME_PACK_SPEC.md) in TL, TR, BL, BR order |
| Single stamp, prop or unsupported behavior | Leave the asset manual and document any game-side work |

Use one rule per family. An asset ID can repeat inside that rule. It cannot
belong to another rule or also use corners. Put nonblocking decorations on a
different layer when using occupied matching.

## Build the lookup

1. Count matching neighbors on this layer. Bits in order are N=1, E=2,
   S=4, W=8 and optionally NE=16, SE=32, SW=64, NW=128. Use `neighbors`
   of 4 or 8. `outsideMatches` sets the result beyond the map boundary.
2. With eight neighbors, `gateDiagonals` drops each diagonal unless both
   adjoining sides match. With `invert` set, flip all 4 or 8 bits after
   gating. This turns a connectivity mask into an exposure mask.
3. Each mask owns one row-major patch of width W and height H, both 1 by
   default. List masks in ascending order. For cell (x,y), read
   `variants[mask * W * H + (y % H) * W + x % W]`. The origin is map cell
   (0,0). For procedural chunks, align origins to patch multiples or resolve
   again in world coordinates after assembly, including boundary neighbors.
4. Emit one tile asset per distinct ID with a valid image, frame and layer.
   The array length must be `(1 << neighbors) * W * H`. A null slot keeps
   the current tile and warns when used. Fill slot zero with the intended
   brush for patterned families. Auto off exposes manual pieces.

This Python example produces one complete entry for `pack.json`'s
`neighborTerrains` array. Each of the 256 IDs must also exist in `assets`.

```python
rule = dict(
    id="basalt", match="occupied", neighbors=4,
    outsideMatches=True, invert=True, patternWidth=4, patternHeight=4,
    variants=[f"basalt-{mask}-{phase}"
              for mask in range(16) for phase in range(16)]
)
```

For a tile at (5,6) with open space only above, the connectivity mask is
14, the exposed mask is 1, and the phase is 9. Entry 25 selects
`basalt-1-9`. For a position-only texture, use `variants=patch * 16`
where patch is the row-major list of IDs for a single four-neighbor mask.

## Ruin Digger example

[Pack builder](../studio/tools/ruindigger.py) and
[overlay renderer](../studio/tools/RuinAtlas.java) use a local game checkout
(tested with 8216549). Run from the Studio repo with Python 3.9+ and JDK 17.
Game art stays in the generated ZIP. Use Studio 0.4+ for this catalog.

```sh
python3 studio/tools/ruindigger.py /path/to/ruindigger Ruin-Digger-1.3.zip
```

Compare the game files under `src/terrain/` with these mappings.

| Source | Mapping |
| --- | --- |
| `cell.gd`, `terrain_grid.gd` | All seven solids connect across material boundaries. Outside is bedrock. Air, ladders and platforms leave edges open. |
| `terrain_view.gd` block_index and tile_rect | Each 256×256 block holds 16 rows of exposure masks and 16 columns of 4×4 phases. For block b, frame origin is (256 × (b mod 8) + 16 × phase, 256 × floor(b / 8) + 16 × mask). |
| Soft dirt, hard rock, rubble, bedrock, alloy | For zones 0–4 use blocks 3z, 3z+1, 3z+2, 15+z and 20. The First Civilization uses 21–25. The first five zones share one alloy brush. |
| Gas and cracked walls | Bake gas over soft and tinted cracks over hard. Crack column is (x+y) mod 4. Keep distinct brush IDs so gameplay can recover the material. |
| Cave backwalls | Six 4×4 patches, one per zone. Paint on the backwall layer. |
| Copper, cobalt, aether, fossil | Four overlay rows. Column is (3x+7y) mod 4. Paint on Ore and Traversal. Erase overlays separately when removing the supporting terrain. |
| Wood and metal ladders, platform | Manual, nonblocking stamps on Ore and Traversal. |

The 48 rules cover 38 solid brushes, six backwalls and four ore types.
Terrain Gallery shows the six zones from top to bottom. Read across each
row for dirt, rock, rubble, bedrock, alloy, gas, cracked walls and ore.
The game handles damage stages, falling bodies, sand, fluids, lighting,
and procedural decoration. This builder does not install a game loader.

## Verify before handing off

- Precompute starter cells using the same lookup. Studio preserves saved
  frames on load. Test separate strokes across a patch boundary, mixed
  materials, a hole, a map edge, a refill and undo. Compare actual source
  rectangles with the game, including several cells with identical masks.
- Check Auto off, then export and reimport the level ZIP. Verify tile IDs,
  layers and pack version. Keep old IDs on upgrades and increment packVersion.
- Report which materials use each rule, which remain manual and why.
  Include the minimum Studio version and a preview rendered by Studio.

import json
import shutil
from pathlib import Path

import subprocess
import sys
from tempfile import TemporaryDirectory
from pack import build

if len(sys.argv) != 3:
    sys.exit("Usage: python ruindigger.py GAME_ROOT OUTPUT.zip")
src = Path(sys.argv[1]) / "assets/gen"
temp = TemporaryDirectory()
pack = Path(temp.name)
(pack / "assets").mkdir(parents=True, exist_ok=True)
for name in ("terrain_atlas", "backwalls", "player", "crawler", "relic", "props", "ore_overlay"):
    shutil.copyfile(src / (name + ".png"), pack / "assets" / (name + ".png"))

subprocess.run(
    [
        "java",
        str(Path(__file__).with_name("RuinAtlas.java")),
        str(src),
        str(pack / "assets/special.png"),
    ],
    check=True,
)
layers = [
    dict(id="backwall", name="Cave Backwall", kind="tile", locked=False),
    dict(id="terrain", name="Mine Terrain", kind="tile"),
    dict(id="details", name="Ore and Traversal", kind="tile"),
    dict(id="props", name="Relic and Lift", kind="object"),
    dict(id="actors", name="Miner and Enemies", kind="object"),
]
assets = []


def asset(key, name, category, layer, image, frame, kind="tile", **extra):
    assets.append(
        dict(
            id=key,
            displayName=name,
            category=category,
            kind=kind,
            defaultLayerId=layer,
            image=f"assets/{image}.png",
            frame=frame,
            **extra,
        )
    )


zones = [
    "Dustworks",
    "Spore Veins",
    "Forgotten Engine",
    "Drowned Aqueducts",
    "Crystal Hollows",
    "The First Civilization",
]
names = ["Soft Dirt", "Hard Rock", "Rubble", "Bedrock", "Alloy", "Gas Sac", "Cracked Wall"]
keys = ["soft", "hard", "loose", "bedrock", "alloy", "gas", "cracked"]
rules = []


def family(zone, index):
    # The first five zones share the same alloy slot and brush.
    if index == 4 and zone < 5:
        return "alloy"
    return (f"z{zone}." if zone else "") + keys[index]


def variant(key, mask, phase):
    base = f"{key}-{mask}" if mask else key
    return f"{base}.p{phase}" if phase else base


def rule(key, variants):
    rules.append(
        dict(
            id=key,
            match="occupied",
            neighbors=4,
            invert=True,
            outsideMatches=True,
            patternWidth=4,
            patternHeight=4,
            variants=variants,
        )
    )


for z, zone in enumerate(zones):
    slots = [3 * z, 3 * z + 1, 3 * z + 2, 15 + z, 20] if z < 5 else list(range(21, 26))
    for i, slot in enumerate(slots + [2 * z, 2 * z + 1]):
        if i == 4 and 0 < z < 5:
            continue
        image, cols = ("terrain_atlas", 8) if i < 5 else ("special", 4)
        key = family(z, i)
        name = names[i] if i == 4 and z < 5 else zone + " " + names[i]
        ids = []
        for mask in range(16):
            exposed = (
                "".join(letter for bit, letter in enumerate("NESW") if mask & (1 << bit)) or "Inner"
            )
            for phase in range(16):
                primary = not mask and not phase
                ids.append(variant(key, mask, phase))
                asset(
                    ids[-1],
                    name if primary else f"{name} · {exposed} {phase}",
                    (
                        ("Terrain" if key == "alloy" else "Terrain/" + zone)
                        if primary
                        else f"Manual/{name}/{exposed}"
                    ),
                    "terrain",
                    image,
                    [slot % cols * 256 + phase * 16, slot // cols * 256 + mask * 16, 16, 16],
                    tags=[keys[i]],
                )
        rule(key, ids)
    wall = f"z{z}.wall" if z else "wall"
    ids = [f"{wall}-{p}" for p in range(16)]
    for p, k in enumerate(ids):
        asset(
            k,
            f"{zone} Backwall {p+1}",
            "Background",
            "backwall",
            "backwalls",
            [z * 64 + p % 4 * 16, p // 4 * 16, 16, 16],
        )
    rule(wall, ids * 16)

for row, name in enumerate(["Copper", "Cobalt", "Aether", "Fossil"]):
    ids = [f"{name.lower()}-{v}" for v in range(4)]
    for v, k in enumerate(ids):
        asset(k, f"{name} Ore {v+1}", "Ore", "details", "ore_overlay", [v * 16, row * 16, 16, 16])
    rule(name.lower(), [ids[(x * 3 + y * 7) % 4] for y in range(4) for x in range(4)] * 16)
meta = json.loads((src / "sprites_meta.json").read_text())["props"]
for k in ["ladder_wood", "ladder_metal", "platform"]:
    asset(k, k.replace("_", " ").title(), "Traversal", "details", "props", meta[k])
for key, name, layer, img, frame, anchor in [
    ("miner", "Miner Spawn", "actors", "player", [0, 0, 32, 32], 30 / 32),
    ("crawler", "Crawler", "actors", "crawler", [0, 0, 32, 20], 0.9),
    ("relic", "Relic", "props", "relic", [0, 0, 16, 20], 1),
    ("lift", "Lift", "props", "props", meta["lift"], 1),
    ("pedestal", "Relic Pedestal", "props", "props", meta["pedestal"], 1),
]:
    asset(
        key,
        name,
        "Actors" if layer == "actors" else "Props",
        layer,
        img,
        frame,
        "entity",
        entityTypeId=key,
        originY=anchor,
    )

W, H = 26, 13


def material(x, y):
    if x in (0, W - 1) or y in (0, H - 1):
        return "bedrock"
    if y < 3 or y >= 10:
        return "hard"
    if x in (12, 13) and y >= 4:
        return "soft"
    if y == 9 and (5 <= x <= 7 or 18 <= x <= 20):
        return "loose"
    return None


tiles = []
for y in range(H):
    for x in range(W):
        key = material(x, y)
        mask = sum(
            1 << i
            for i, (dx, dy) in enumerate([(0, -1), (1, 0), (0, 1), (-1, 0)])
            if 0 <= x + dx < W and 0 <= y + dy < H and material(x + dx, y + dy) is None
        )
        tiles.append(variant(key, mask, x % 4 + 4 * (y % 4)) if key else None)


def place(key, x, y, **props):
    a = next(a for a in assets if a["id"] == key)
    return dict(
        instanceId=key + "-1",
        assetId=key,
        typeId=key,
        x=x,
        y=y,
        width=a["frame"][2],
        height=a["frame"][3],
        rotationDegrees=0,
        properties=props,
    )


version = dict(schemaVersion=1, packId="ruindigger.dustworks", packVersion="1.3.0")
m = dict(
    **version,
    mapId="dustworks-side-shaft",
    name="Dustworks Side Shaft",
    width=W,
    height=H,
    autoTile=True,
    notes="Start by the lift on the left. Erase a passage through the soft dirt seam, place one crawler in the far chamber, then recover the relic and return to the lift.",
    layers=[dict(l, visible=True, opacity=1, objects=[]) for l in layers],
)
m["layers"][0]["tiles"] = [f"wall-{x%4+y%4*4}" for y in range(H) for x in range(W)]
m["layers"][1]["tiles"] = tiles
m["layers"][2]["tiles"] = [None] * (W * H)
m["layers"][3]["objects"] = [
    place("lift", 40, 160),
    place("pedestal", 360, 160),
    place("relic", 360, 144),
]
m["layers"][4]["objects"] = [place("miner", 72, 160)]
entities = [
    dict(typeId=k, fields=[], maxInstances=int(k == "miner"))
    for k in ("miner", "crawler", "relic", "lift", "pedestal")
]
# Display all zones in the same map, with an exposed edge above and below each strip.
gallery = json.loads(json.dumps(m))
gallery.update(
    mapId="terrain-gallery",
    name="Terrain Gallery",
    width=32,
    height=25,
    notes="Rows follow biome order from Dustworks to The First Civilization. Columns show dirt, rock, rubble, bedrock, alloy, gas, cracked walls and ore. Erase on Mine Terrain to expose edges.",
)
for layer in gallery["layers"]:
    layer["objects"] = []
    if layer["kind"] == "tile":
        layer["tiles"] = [None] * (32 * 25)
walls, solids, details = [l["tiles"] for l in gallery["layers"][:3]]
for y in range(25):
    z = min(y // 4, 5)
    for x in range(32):
        p = x % 4 + 4 * (y % 4)
        j = y * 32 + x
        walls[j] = (f"z{z}." if z else "") + f"wall-{p}"
        if y % 4 in (1, 2):
            mask = 1 if y % 4 == 1 else 4
            solids[j] = variant(family(z, x // 4 if x < 28 else 1), mask, p)
            if x >= 28:
                details[j] = ["copper", "cobalt", "aether", "fossil"][x - 28] + f"-{(x*3+y*7)%4}"
layers[2]["addOnUpgrade"] = True
p = dict(
    **{**version, "schemaVersion": 2},
    neighborTerrains=rules,
    displayName="Ruin Digger · All Biomes",
    tileWidth=16,
    tileHeight=16,
    layers=layers,
    assets=assets,
    entities=entities,
    starterMaps=[m, gallery],
)
(pack / "pack.json").write_text(json.dumps(p, separators=(",", ":")) + "\n")
build(pack, Path(sys.argv[2]))
print(len(assets), "assets,", len(rules), "rules")

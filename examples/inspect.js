// Inspect a trusted, extracted Studio export in Node or the companion HTML file.
function inspectLevel(pack, map) {
  if (map.schemaVersion !== 1 || ![1, 2].includes(pack.schemaVersion) ||
      map.packId !== pack.packId || map.packVersion !== pack.packVersion) {
    throw Error("Map and pack versions do not match");
  }
  const assets = new Map(pack.assets.map(a => [a.id, a]));
  const get = id => {
    if (!assets.has(id)) throw Error("Unresolved asset " + id);
    return assets.get(id);
  };
  const report = {
    level: map.mapId, columns: map.width, rows: map.height,
    pixelsPerTile: [pack.tileWidth, pack.tileHeight],
    layers: [], objects: [], spawns: []
  };
  for (const layer of map.layers) {
    const summary = {id: layer.id, kind: layer.kind, visible: layer.visible, opacity: layer.opacity};
    report.layers.push(summary);
    if (layer.kind === "tile") {
      if (layer.tiles.length !== map.width * map.height) throw Error("Grid size mismatch");
      summary.painted = layer.tiles.filter(id => id !== null && get(id).kind === "tile").length;
    } else {
      for (const object of layer.objects) {
        const a = get(object.assetId);
        report.objects.push({...object, layerId: layer.id, kind: a.kind,
          anchor: [a.originX ?? .5, a.originY ?? 1]});
        if (object.typeId === "scout") report.spawns.push([object.x, object.y]);
      }
    }
  }
  return report;
}
if (typeof module !== "undefined") {
  module.exports = inspectLevel;
  if (require.main === module) {
    const read = path => JSON.parse(require("node:fs").readFileSync(process.argv[2] + "/" + path));
    const meta = read("level-package.json");
    if (!/^[a-z0-9][a-z0-9._-]*$/.test(meta.mapId)) throw Error("Invalid map ID");
    const result = inspectLevel(read("pack.json"), read("maps/" + meta.mapId + ".json"));
    console.log(JSON.stringify(result, null, 2));
  }
}

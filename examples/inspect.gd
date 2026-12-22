# Read trusted Studio output without extracting. Run from the repo root.
extends SceneTree

func _init():
    var zip = ZIPReader.new()
    if zip.open(OS.get_cmdline_user_args()[0]) != OK:
        quit(1)
        return
    var meta = JSON.parse_string(zip.read_file("level-package.json").get_string_from_utf8())
    var pack = JSON.parse_string(zip.read_file("pack.json").get_string_from_utf8())
    var level = JSON.parse_string(zip.read_file("maps/%s.json" % meta.mapId).get_string_from_utf8())
    if (pack.schemaVersion != 1 and pack.schemaVersion != 2) or level.schemaVersion != 1 or pack.packId != level.packId or pack.packVersion != level.packVersion:
        quit(2)
        return
    var art = {}
    for asset in pack.assets:
        art[asset.id] = asset
    print(level.mapId, " ", level.width, " x ", level.height, " cells")
    for layer in level.layers:
        if layer.kind == "tile":
            var cells = 0
            for key in layer.tiles:
                if key != null:
                    assert(art.has(key))
                    cells += 1
            assert(layer.tiles.size() == level.width * level.height)
            print(layer.id, " painted ", cells)
        else:
            for obj in layer.objects:
                var a = art[obj.assetId]
                var offset = Vector2(-a.get("originX", 0.5) * obj.width, -a.get("originY", 1.0) * obj.height)
                var position = Vector2(obj.x, obj.y)
                var rotation = deg_to_rad(obj.rotationDegrees)
                print(layer.id, " ", obj.instanceId, " ", position, " top left ", position + offset.rotated(rotation), " ", obj.properties)
                if obj.typeId == "scout":
                    print("Player spawn ", position)
    zip.close()
    quit(0)

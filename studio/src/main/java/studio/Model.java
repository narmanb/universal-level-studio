package studio;

import com.google.gson.*;
import com.google.gson.annotations.SerializedName;
import com.mirwanda.nottiled.TerrainRules;
import java.util.*;
import java.util.function.Function;

final class Model {
  static final Gson JSON =
      new GsonBuilder()
          .registerTypeAdapterFactory(new JsonGuard())
          .setStrictness(Strictness.STRICT)
          .disableHtmlEscaping()
          .create();

  static void check(boolean ok, String why) {
    if (!ok) throw new IllegalArgumentException(why);
  }

  static String uid() {
    return UUID.randomUUID().toString();
  }

  static String id(String s) {
    check(s != null && s.matches("[a-z0-9][a-z0-9._-]{0,63}"), "Invalid ID: " + s);
    return s;
  }

  static boolean label(String s) {
    return s != null && !s.trim().isEmpty() && s.length() <= 160;
  }

  static <T> Map<String, T> index(List<T> list, Function<T, String> key, int limit) {
    check(list != null && list.size() <= limit, "Missing or oversized definition list");
    Map<String, T> out = new LinkedHashMap<>();
    for (T t : list) {
      String k = id(key.apply(t));
      check(out.put(k, t) == null, "Duplicate ID: " + k);
    }
    return out;
  }

  static class Pack {
    int schemaVersion, tileWidth, tileHeight;
    String packId, packVersion, displayName;
    List<Layer> layers;
    List<Asset> assets;
    List<Type> entities = new ArrayList<>();
    List<SizePreset> sizePresets = new ArrayList<>();
    List<Level> starterMaps = new ArrayList<>();
    List<NeighborTerrain> neighborTerrains = new ArrayList<>();
    transient Map<String, Asset> art;
    transient Map<String, Type> types;
    transient Map<String, Layer> defaults;
    transient TerrainRules<String> terrain;
    transient List<String> warnings;

    String key() {
      return packId + "@" + packVersion;
    }

    int compare(Pack other) {
      String[] a = packVersion.split("\\."), b = other.packVersion.split("\\.");
      for (int i = 0; i < 3; i++) {
        int d = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
        if (d != 0) return d;
      }
      return 0;
    }

    void prepare() {
      check(schemaVersion == 1 || schemaVersion == 2, "Unsupported pack schema " + schemaVersion);
      check(
          neighborTerrains != null && (schemaVersion == 2 || neighborTerrains.isEmpty()),
          "Neighbor terrain requires pack schema 2");
      id(packId);
      check(
          packVersion != null
              && packVersion.matches("(0|[1-9][0-9]{0,7})(\\.(0|[1-9][0-9]{0,7})){2}")
              && label(displayName),
          "Invalid version or name");
      check(
          tileWidth > 0 && tileWidth <= 512 && tileHeight > 0 && tileHeight <= 512,
          "Invalid tile size");
      art = index(assets, a -> a.id, 10240);
      types = index(entities, e -> e.typeId, 512);
      defaults = index(layers, l -> l.id, 64);
      check(!layers.isEmpty() && !assets.isEmpty(), "Empty catalog or layer list");
      check(sizePresets != null && sizePresets.size() <= 32, "Expected up to 32 size presets");
      for (SizePreset preset : sizePresets) {
        check(preset != null && label(preset.name), "Missing size preset name");
        Level.dimensions(preset.width, preset.height);
        Level.tileBudget(this, preset.width, preset.height);
      }
      for (Layer l : layers) {
        l.validate();
        check(l.tiles == null && l.objects.isEmpty(), "Put content in starterMaps");
      }
      warnings = new ArrayList<>();
      terrain = new TerrainRules<>();
      int n = 0;
      for (Asset a : assets) {
        a.number = n++;
        a.neighborTerrain = null;
      }
      for (Asset a : assets) {
        check(
            label(a.displayName)
                && label(a.category)
                && a.category.split("/", -1).length <= 8
                && !Arrays.asList(a.category.split("/", -1)).contains(""),
            "Invalid folder or label: " + a.id);
        check(
            Arrays.asList("tile", "entity", "trigger", "collision").contains(a.kind),
            "Invalid kind: " + a.id);
        Layer l = defaults.get(a.defaultLayerId);
        check(l != null && l.accepts(a), "Wrong default layer: " + a.id);
        check(
            a.originX >= 0 && a.originX <= 1 && a.originY >= 0 && a.originY <= 1 && a.tags != null,
            "Invalid origin/tags: " + a.id);
        if (!a.marker())
          check(
              a.image != null && a.image.startsWith("assets/") && a.image.endsWith(".png"),
              "Missing PNG: " + a.id);
        if (a.connectGroup != null) {
          check(schemaVersion == 2 && a.tile(), "connectGroup requires a schema 2 tile");
          id(a.connectGroup);
        }
        if (a.marker()) check(a.image == null && a.frame == null, "Marker cannot have a sprite");
        if (!a.tile()) check(types.containsKey(a.entityTypeId), "Unknown type: " + a.id);
        if (a.corners != null) {
          check(a.tile() && a.corners.length == 4, "Expected four corners: " + a.id);
          a.nativeCorners = new int[4];
          for (int i = 0; i < 4; i++) {
            Asset center = art.get(a.corners[i]);
            check(center != null && center.center(), "Missing terrain center: " + a.id);
            a.nativeCorners[i] = center.number;
          }
          String k = Arrays.toString(a.nativeCorners);
          check(terrain.lookup(k).isEmpty(), "Duplicate terrain pattern: " + a.id);
          terrain.add(k, a.id);
        }
      }
      index(neighborTerrains, rule -> rule.id, 256);
      for (NeighborTerrain rule : neighborTerrains) rule.bind(art, warnings);
      for (Type t : entities) {
        check(t.maxInstances >= 0, "Invalid instance limit");
        index(t.fields, f -> f.id, 64);
        for (Field f : t.fields) f.validate(this);
      }
      Set<String> maps = index(starterMaps, m -> m.mapId, 64).keySet();
      for (Level m : starterMaps) m.validate(this, maps);
      // Report incomplete pairs once, without a quadratic scan of unrelated tiles.
      Set<String> seen = new HashSet<>();
      for (Asset a : assets)
        if (a.corners != null && !a.center()) {
          int lo = Arrays.stream(a.nativeCorners).min().getAsInt();
          int hi = Arrays.stream(a.nativeCorners).max().getAsInt();
          if (!seen.add(lo + "/" + hi)) continue;
          for (int mask = 1; mask < 15; mask++) {
            int[] c = new int[4];
            for (int i = 0; i < 4; i++) c[i] = (mask & (1 << i)) == 0 ? lo : hi;
            if (terrain.lookup(Arrays.toString(c)).isEmpty()) {
              warnings.add(
                  "Incomplete transitions: " + assets.get(lo).id + " / " + assets.get(hi).id);
              break;
            }
          }
        }
    }
  }

  static class Asset {
    String id, displayName, category, kind, defaultLayerId, entityTypeId, image;
    List<String> tags = new ArrayList<>();
    int[] frame;
    String[] corners;
    String connectGroup;
    transient NeighborTerrain neighborTerrain;
    float originX = .5f, originY = 1;
    transient int number;
    transient int[] nativeCorners;

    boolean tile() {
      return "tile".equals(kind);
    }

    boolean marker() {
      return "trigger".equals(kind) || "collision".equals(kind);
    }

    boolean center() {
      return corners != null && corners.length == 4 && Arrays.stream(corners).allMatch(id::equals);
    }

    void bounds(int width, int height) {
      if (frame == null) frame = new int[] {0, 0, width, height};
      check(
          frame.length == 4
              && frame[0] >= 0
              && frame[1] >= 0
              && frame[2] > 0
              && frame[3] > 0
              && (long) frame[0] + frame[2] <= width
              && (long) frame[1] + frame[3] <= height,
          "Frame outside " + image + " for " + id);
    }
  }

  static class Type {
    String typeId;
    int maxInstances;
    List<Field> fields = new ArrayList<>();
  }

  static class Field {
    String id, label, type;

    @SerializedName("default")
    JsonElement initial;

    Double min, max, step;
    Map<String, String> options;

    void validate(Pack p) {
      check(
          label(label)
              && Arrays.asList(
                      "string", "text", "integer", "decimal", "boolean", "enum", "asset", "entity",
                      "map")
                  .contains(type),
          "Invalid field " + id);
      check(
          (min == null || Double.isFinite(min))
              && (max == null || Double.isFinite(max))
              && (min == null || max == null || min <= max)
              && (step == null || (Double.isFinite(step) && step > 0)),
          "Bad range: " + id);
      if (type.equals("enum"))
        check(
            options != null
                && !options.isEmpty()
                && options.values().stream().allMatch(Model::label),
            "Bad options: " + id);
      verify(initial, p, null, null);
    }

    void verify(JsonElement v, Pack p, Set<String> instances, Set<String> maps) {
      String error = "Invalid " + label + " (" + type + ")";
      check(v != null && v.isJsonPrimitive(), error);
      JsonPrimitive j = v.getAsJsonPrimitive();
      if (type.equals("boolean")) {
        check(j.isBoolean(), error);
        return;
      }
      if (type.equals("decimal") || type.equals("integer")) {
        check(j.isNumber(), error);
        double d = j.getAsDouble();
        check(
            Double.isFinite(d)
                && (!type.equals("integer") || Math.rint(d) == d)
                && (min == null || d >= min)
                && (max == null || d <= max),
            error);
        if (step != null) {
          double k = (d - (min == null ? 0 : min)) / step;
          check(Math.abs(k - Math.rint(k)) < 1e-6, error + " step " + step);
        }
        return;
      }
      check(j.isString() && j.getAsString().length() <= 8192, error);
      String s = j.getAsString();
      if (type.equals("enum")) check(options.containsKey(s), error);
      if (s.isEmpty()) return;
      if (type.equals("entity") || type.equals("map")) id(s);
      if (type.equals("asset")) check(p.art.containsKey(s), "Missing asset " + s);
      if (type.equals("entity") && instances != null)
        check(instances.contains(s), "Missing instance " + s);
      if (type.equals("map") && maps != null) check(maps.contains(s), "Missing map " + s);
    }
  }

  static class SizePreset {
    String name;
    int width, height;

    String display() {
      return name + " · " + width + " × " + height;
    }
  }

  static class Level {
    int schemaVersion, width, height;
    String packId, packVersion, mapId, name, notes = "";
    boolean autoTile = true;
    List<Layer> layers;

    static Level blank(Pack p, String id, String name, int w, int h) {
      Level m = new Level();
      m.schemaVersion = 1;
      m.mapId = id;
      m.name = name;
      m.packId = p.packId;
      m.packVersion = p.packVersion;
      m.width = w;
      m.height = h;
      m.layers = new ArrayList<>();
      m.dimensions();
      tileBudget(p, w, h);
      for (Layer l : p.layers) {
        Layer copy = JSON.fromJson(JSON.toJson(l), Layer.class);
        copy.addOnUpgrade = null;
        if (copy.tile()) copy.tiles = new String[w * h];
        m.layers.add(copy);
      }
      m.validate(p, null);
      return m;
    }

    static void tileBudget(Pack pack, int width, int height) {
      check(
          pack.layers.stream().filter(Layer::tile).count() * width * height <= 1048576,
          "Too many tile cells across layers");
    }

    void dimensions() {
      dimensions(width, height);
    }

    static void dimensions(int width, int height) {
      check(
          width > 0
              && height > 0
              && width <= 1024
              && height <= 1024
              && (long) width * height <= 262144,
          "Map exceeds 262144 cells or 1024 per axis");
    }

    void validate(Pack p, Set<String> maps) {
      dimensions();
      id(mapId);
      check(
          schemaVersion == 1
              && label(name)
              && notes != null
              && notes.length() <= 16384
              && p.packId.equals(packId)
              && p.packVersion.equals(packVersion),
          "Map version, name or pack mismatch: " + mapId);
      index(layers, l -> l.id, 64);
      check(!layers.isEmpty(), "No layers");
      Set<String> instances = new HashSet<>();
      Map<String, Integer> counts = new HashMap<>();
      int cells = 0;
      for (Layer l : layers) {
        l.validate();
        if (l.tile()) {
          check(
              l.tiles != null
                  && l.tiles.length == width * height
                  && l.objects.isEmpty()
                  && (cells += l.tiles.length) <= 1048576,
              "Invalid grid: " + l.id);
          for (String tile : l.tiles)
            if (tile != null && !l.accepts(p.art.get(tile)))
              throw new IllegalArgumentException("Unknown or incompatible tile " + tile);
        } else {
          check(l.tiles == null, "Unexpected tiles");
          for (Entity e : l.objects) {
            check(
                instances.add(id(e.instanceId)) && instances.size() <= 4096,
                "Duplicate or excessive instances");
            Asset a = p.art.get(e.assetId);
            check(
                l.accepts(a) && a.entityTypeId.equals(e.typeId),
                "Wrong asset or type: " + e.assetId);
            Type type = p.types.get(e.typeId);
            check(e.properties != null, "Missing properties: " + e.instanceId);
            check(
                type.maxInstances == 0
                    || counts.merge(e.typeId, 1, Integer::sum) <= type.maxInstances,
                "Instance limit for " + e.typeId);
            check(
                Math.abs(e.x) <= 1e6
                    && Math.abs(e.y) <= 1e6
                    && Math.abs(e.rotationDegrees) <= 36000
                    && e.width > 0
                    && e.height > 0
                    && e.width <= 8192
                    && e.height <= 8192,
                "Invalid transform: " + e.assetId);
          }
        }
      }
      for (Layer l : layers)
        for (Entity e : l.objects)
          for (Field f : p.types.get(e.typeId).fields) {
            if (!e.properties.has(f.id)) e.properties.add(f.id, f.initial.deepCopy());
            f.verify(e.properties.get(f.id), p, instances, maps);
          }
    }
  }

  static class Layer {
    String id, name, kind;
    boolean visible = true, locked;
    Boolean addOnUpgrade;
    float opacity = 1;
    List<String> allowedKinds;
    String[] tiles;
    List<Entity> objects = new ArrayList<>();

    boolean tile() {
      return "tile".equals(kind);
    }

    boolean accepts(Asset a) {
      return a != null
          && tile() == a.tile()
          && (allowedKinds == null || allowedKinds.contains(a.kind));
    }

    void validate() {
      check(
          label(name)
              && (tile() || "object".equals(kind))
              && objects != null
              && opacity >= 0
              && opacity <= 1,
          "Invalid layer " + id);
      if (allowedKinds != null)
        for (String k : allowedKinds)
          check(
              tile()
                  ? "tile".equals(k)
                  : Arrays.asList("entity", "trigger", "collision").contains(k),
              "Invalid layer filter " + id);
    }
  }

  static class Entity {
    String instanceId, assetId, typeId;
    float x, y, rotationDegrees, width, height;
    JsonObject properties = new JsonObject();

    static Entity place(Pack p, Asset a, float x, float y) {
      Entity e = new Entity();
      e.instanceId = uid();
      e.assetId = a.id;
      e.typeId = a.entityTypeId;
      e.x = x;
      e.y = y;
      e.width = a.marker() ? p.tileWidth : a.frame[2];
      e.height = a.marker() ? p.tileHeight : a.frame[3];
      for (Field f : p.types.get(a.entityTypeId).fields)
        e.properties.add(f.id, f.initial.deepCopy());
      return e;
    }
  }
}

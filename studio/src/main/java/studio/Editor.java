package studio;

import static studio.Model.*;

import com.mirwanda.nottiled.TerrainRules;
import java.util.*;
import java.util.function.BiConsumer;

/** Transactions use copy-on-write grids. No live document mutations survive a cancelled gesture. */
final class Editor {
  enum Tool {
    Brush,
    Stamp,
    Erase,
    Box,
    Line,
    Ellipse,
    Fill,
    Pick,
    Select,
    Hand
  }

  enum Shape {
    Square,
    Circle,
    Diamond
  }

  final Pack pack;
  Level map;
  String active, selected;
  int tileSelection = -1;
  String selectedLayer;

  String selectedTile() {
    if (tileSelection < 0 || !layer().tile() || !active.equals(selectedLayer)) return null;
    return layer().tiles[tileSelection];
  }

  void moveTile(int target) {
    editable();
    String source = selectedTile();
    check(source != null, "Select a painted tile");
    check(target < 0 || layer().tiles[target] == null, "Move to an empty cell");
    layer().tiles = layer().tiles.clone();
    layer().tiles[tileSelection] = null;
    if (target >= 0) layer().tiles[target] = source;
    if (map.autoTile) {
      refreshAround(tileSelection % map.width, tileSelection / map.width, layer().tiles);
      if (target >= 0) refreshAround(target % map.width, target / map.width, layer().tiles);
    }
    tileSelection = target;
  }

  Asset asset;
  Tool tool = Tool.Brush;
  Shape shape = Shape.Square;
  int radius;
  boolean missingRule;
  private final Deque<Level> past = new ArrayDeque<>(), future = new ArrayDeque<>();
  private Level before;

  Editor(Pack p, Level m) {
    pack = p;
    map = m;
    active = m.layers.get(0).id;
    asset = p.assets.get(0);
    choose(asset);
  }

  void choose(Asset a) {
    asset = a;
    tileSelection = -1;
    Layer target = find(a.defaultLayerId);
    if (target != null) active = target.id;
    else
      for (Layer l : map.layers)
        if (l.accepts(a)) {
          active = l.id;
          break;
        }
    selected = null;
    tool = a.tile() ? Tool.Brush : Tool.Stamp;
  }

  Layer find(String id) {
    for (Layer l : map.layers) if (l.id.equals(id)) return l;
    return null;
  }

  Layer layer() {
    return find(active);
  }

  Entity selection() {
    for (Entity e : layer().objects) if (e.instanceId.equals(selected)) return e;
    return null;
  }

  void editable() {
    check(!layer().locked, "Unlock " + layer().name + " to edit");
    check(layer().visible, "Show " + layer().name + " to edit");
  }

  private void restore(Level m) {
    map = m;
    if (layer() == null) active = map.layers.get(0).id;
    if (selection() == null) selected = null;
  }

  void travel(boolean redo) {
    cancel();
    Deque<Level> stack = redo ? future : past;
    if (stack.isEmpty()) return;
    tileSelection = -1;
    (redo ? past : future).push(map);
    restore(stack.pop());
  }

  void begin() {
    check(before == null, "Finish the current gesture");
    missingRule = false;
    before = map;
    Level m = new Level();
    m.mapId = map.mapId;
    m.name = map.name;
    m.notes = map.notes;
    m.schemaVersion = map.schemaVersion;
    m.packId = map.packId;
    m.packVersion = map.packVersion;
    m.width = map.width;
    m.height = map.height;
    m.autoTile = map.autoTile;
    m.layers = new ArrayList<>();
    for (Layer l : map.layers) {
      Layer c = new Layer();
      c.id = l.id;
      c.name = l.name;
      c.kind = l.kind;
      c.visible = l.visible;
      c.opacity = l.opacity;
      c.locked = l.locked;
      c.allowedKinds = l.allowedKinds;
      c.tiles = l.tiles;
      if (!l.tile()) for (Entity e : l.objects) c.objects.add(copy(e));
      m.layers.add(c);
    }
    map = m;
  }

  static Entity copy(Entity e) {
    Entity c = new Entity();
    c.instanceId = e.instanceId;
    c.assetId = e.assetId;
    c.typeId = e.typeId;
    c.x = e.x;
    c.y = e.y;
    c.rotationDegrees = e.rotationDegrees;
    c.width = e.width;
    c.height = e.height;
    c.properties = e.properties.deepCopy();
    return c;
  }

  void cancel() {
    if (before != null) {
      restore(before);
      before = null;
    }
  }

  void commit() {
    if (before == null) return;
    try {
      map.validate(pack, null);
      past.push(before);
      before = null;
      future.clear();
      int limit =
          Math.min(
              50,
              Math.min(
                  4000000 / (map.width * map.height),
                  20000 / (1 + map.layers.stream().mapToInt(l -> l.objects.size()).sum())));
      while (past.size() > limit) past.removeLast();
    } catch (RuntimeException e) {
      cancel();
      throw e;
    }
  }

  void change(Runnable action) {
    begin();
    try {
      action.run();
      commit();
    } catch (RuntimeException e) {
      cancel();
      throw e;
    }
  }

  void deleteLayer() {
    editable();
    check(map.layers.size() > 1, "Keep at least one layer");
    map.layers.remove(layer());
    active = map.layers.get(0).id;
    selected = null;
  }

  void duplicateLayer() {
    Layer c = JSON.fromJson(JSON.toJson(layer()), Layer.class);
    c.name += " copy";
    c.id = uid();
    Map<String, String> remap = new HashMap<>();
    for (Entity e : c.objects) {
      String old = e.instanceId;
      e.instanceId = uid();
      remap.put(old, e.instanceId);
    }
    for (Entity e : c.objects)
      for (Field f : pack.types.get(e.typeId).fields)
        if (f.type.equals("entity")) {
          String newId = remap.get(e.properties.get(f.id).getAsString());
          if (newId != null) e.properties.addProperty(f.id, newId);
        }
    map.layers.add(map.layers.indexOf(layer()) + 1, c);
    active = c.id;
    selected = null;
  }

  void place(float x, float y) {
    editable();
    check(layer().accepts(asset) && !asset.tile(), "Choose a compatible object layer");
    Entity e = Entity.place(pack, asset, x, y);
    layer().objects.add(e);
    selected = e.instanceId;
  }

  Entity hit(float x, float y, boolean markers) {
    List<Entity> objects = layer().objects;
    if (!layer().visible) return null;
    for (int i = objects.size() - 1; i >= 0; i--) {
      Entity e = objects.get(i);
      Asset a = pack.art.get(e.assetId);
      if (a.marker() && !markers) continue;
      double r = Math.toRadians(-e.rotationDegrees), c = Math.cos(r), s = Math.sin(r);
      double u = (x - e.x) * c - (y - e.y) * s + e.width * a.originX;
      double v = (x - e.x) * s + (y - e.y) * c + e.height * a.originY;
      if (u >= 0 && v >= 0 && u <= e.width && v <= e.height) return e;
    }
    return null;
  }

  boolean inside(int x, int y) {
    return x >= 0 && x < map.width && y >= 0 && y < map.height;
  }

  void startTiles() {
    editable();
    check(
        layer().tile() && (tool == Tool.Erase || layer().accepts(asset)),
        "Choose a tile and a tile layer");
    begin();
    layer().tiles = layer().tiles.clone();
  }

  private void stamp(int x, int y) {
    if (!inside(x, y)) return;
    String[] tiles = layer().tiles;
    int pos = y * map.width + x;
    boolean erase = tool == Tool.Erase;
    Asset old = pack.art.get(tiles[pos]);
    tiles[pos] = erase ? null : asset.id;
    if (!map.autoTile) return;
    if (erase ? old != null && old.corners != null : asset.center()) {
      stampCorners(x, y, erase, tiles, pos);
    }
    refreshAround(x, y, tiles);
  }

  private void refreshAround(int x, int y, String[] tiles) {
    if (!pack.neighborTerrains.isEmpty()) {
      for (int dy = -1; dy <= 1; dy++)
        for (int dx = -1; dx <= 1; dx++)
          if (inside(x + dx, y + dy)) refreshNeighborTerrain(x + dx, y + dy, tiles);
    }
  }

  private void refreshNeighborTerrain(int x, int y, String[] tiles) {
    int pos = y * map.width + x;
    Asset current = pack.art.get(tiles[pos]);
    if (current == null || current.neighborTerrain == null) return;
    String variant =
        current.neighborTerrain.resolve(current, pack.art, tiles, map.width, map.height, x, y);
    if (variant == null) missingRule = true;
    else tiles[pos] = variant;
  }

  private void stampCorners(int x, int y, boolean erase, String[] tiles, int pos) {
    int[] corners = erase ? new int[] {-1, -1, -1, -1} : asset.nativeCorners;
    int direction = 0;
    for (int dy = -1; dy <= 1; dy++)
      for (int dx = -1; dx <= 1; dx++) {
        if (dx == 0 && dy == 0) continue;
        int d = direction++;
        if (!inside(x + dx, y + dy)) continue;
        int idx = pos + dy * map.width + dx;
        Asset n = pack.art.get(tiles[idx]);
        if (n == null || n.corners == null) continue;
        int[] next = TerrainRules.terrainInt(d, corners, n.nativeCorners);
        List<String> found = pack.terrain.lookup(Arrays.toString(next));
        if (!found.isEmpty()) tiles[idx] = found.get(0);
        else if (erase) {
          // No empty-corner variant. Restore the neighbor's outside corner if uniform.
          int outside = (dy > 0 ? 2 : 0) + (dx > 0 ? 1 : 0);
          int other = dx == 0 ? outside + 1 : dy == 0 ? outside + 2 : outside;
          if (n.nativeCorners[outside] == n.nativeCorners[other]) tiles[idx] = n.corners[outside];
        } else missingRule = true;
      }
  }

  void dab(int x, int y) {
    int r = tool == Tool.Brush || tool == Tool.Erase ? radius : 0;
    for (int i = -r; i <= r; i++)
      for (int j = -r; j <= r; j++) {
        if (shape == Shape.Circle && i * i + j * j > r * r) continue;
        if (shape == Shape.Diamond && Math.abs(i) + Math.abs(j) > r) continue;
        stamp(x + i, y + j);
      }
  }

  void fill(int x, int y) {
    int w = map.width, pos = y * w + x;
    String[] original = before.layers.get(map.layers.indexOf(layer())).tiles;
    int[] queue = new int[original.length];
    boolean[] seen = new boolean[original.length];
    queue[0] = pos;
    seen[pos] = true;
    int tail = 1;
    for (int head = 0; head < tail; head++) {
      int i = queue[head];
      stamp(i % w, i / w);
      for (int n : new int[] {i - 1, i + 1, i - w, i + w}) {
        if (n < 0
            || n >= seen.length
            || seen[n]
            || Math.abs(i % w - n % w) + Math.abs(i / w - n / w) != 1) continue;
        if (sameFillTerrain(original[n], original[pos])) {
          queue[tail++] = n;
          seen[n] = true;
        }
      }
    }
  }

  private boolean sameFillTerrain(String first, String second) {
    if (Objects.equals(first, second)) return true;
    if (!map.autoTile || first == null || second == null) return false;
    NeighborTerrain family = pack.art.get(first).neighborTerrain;
    return family != null && family == pack.art.get(second).neighborTerrain;
  }

  static void draw(Tool t, int x, int y, int u, int v, BiConsumer<Integer, Integer> cell) {
    if (t == Tool.Line) {
      int steps = Math.max(1, Math.max(Math.abs(u - x), Math.abs(v - y)));
      for (int i = 0; i <= steps; i++)
        cell.accept(
            x + Math.round((u - x) * i / (float) steps),
            y + Math.round((v - y) * i / (float) steps));
      return;
    }
    for (int j = Math.min(y, v); j <= Math.max(y, v); j++)
      for (int i = Math.min(x, u); i <= Math.max(x, u); i++) {
        if (t == Tool.Ellipse) {
          double a = (2 * i - x - u) / (double) (Math.abs(x - u) + 1),
              b = (2 * j - y - v) / (double) (Math.abs(y - v) + 1);
          if (a * a + b * b > 1) continue;
        }
        cell.accept(i, j);
      }
  }
}

package studio;

import static studio.Model.*;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

final class Library {
  final Path root;

  Library(Path root) throws IOException {
    this.root = Files.createDirectories(root);
  }

  static void remove(Path dir) throws IOException {
    if (!Files.exists(dir)) return;
    try (Stream<Path> paths = Files.walk(dir)) {
      for (Path f : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList()))
        Files.delete(f);
    }
  }

  static <T> T parse(Path path, Class<T> type) throws IOException {
    check(Files.isRegularFile(path), "Missing " + path.getFileName());
    try (Reader r = Files.newBufferedReader(path)) {
      new JsonGuard().scan(path);
      T obj = JSON.fromJson(r, type);
      check(obj != null, "Empty file " + path.getFileName());
      return obj;
    } catch (RuntimeException e) {
      throw new IllegalArgumentException(path.getFileName() + ": " + e.getMessage(), e);
    }
  }

  static void atomic(Path path, String data) throws IOException {
    byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
    check(bytes.length <= Archive.FILE, "Map too large to save");
    Path temp = Files.createTempFile(path.getParent(), ".save", ".tmp");
    try {
      try (FileOutputStream out = new FileOutputStream(temp.toFile())) {
        out.write(bytes);
        out.getFD().sync();
      }
      new JsonGuard().scan(temp);
      Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  List<Pack> projects() throws IOException {
    List<Pack> list = new ArrayList<>();
    try (DirectoryStream<Path> dirs = Files.newDirectoryStream(root, "*@*")) {
      for (Path dir : dirs) {
        Path summary = dir.resolve("project.json");
        list.add(parse(Files.exists(summary) ? summary : dir.resolve("pack.json"), Pack.class));
      }
    }
    list.sort(Comparator.comparing((Pack p) -> p.packId).thenComparing((a, b) -> b.compare(a)));
    return list;
  }

  Project open(Pack p) throws IOException {
    return new Project(root.resolve(p.key()));
  }

  static class Project {
    final Pack pack;
    Path dir;
    final Map<String, Bitmap> images = new HashMap<>();

    Project(Path dir) throws IOException {
      this.dir = dir;
      pack = parse(dir.resolve("pack.json"), Pack.class);
      pack.prepare();
      long pixels = 0;
      for (Asset a : pack.assets)
        if (!a.marker()) {
          Archive.path(a.image);
          Bitmap image = images.get(a.image);
          if (image == null) {
            Path path = dir.resolve(a.image);
            check(Files.isRegularFile(path), "Missing " + a.image);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path.toString(), o);
            check(
                "image/png".equals(o.outMimeType)
                    && o.outWidth > 0
                    && o.outHeight > 0
                    && o.outWidth <= 4096
                    && o.outHeight <= 4096
                    && (pixels += (long) o.outWidth * o.outHeight) <= 12000000,
                "Invalid PNG or image budget: " + a.image);
            image = BitmapFactory.decodeFile(path.toString());
            check(image != null, "Cannot decode " + a.image);
            images.put(a.image, image);
          }
          a.bounds(image.getWidth(), image.getHeight());
        }
    }

    Path maps() {
      return dir.resolve("levels");
    }

    Path path(String key) {
      return maps().resolve(id(key) + ".json");
    }

    Set<String> ids() throws IOException {
      Set<String> keys = new TreeSet<>();
      try (DirectoryStream<Path> files = Files.newDirectoryStream(maps(), "*.json")) {
        for (Path f : files) {
          String n = f.getFileName().toString();
          keys.add(n.substring(0, n.length() - 5));
        }
      }
      return keys;
    }

    Level load(String key) throws IOException {
      Level m = parse(path(key), Level.class);
      check(key.equals(m.mapId), "Map ID mismatch");
      m.validate(pack, null);
      return m;
    }

    String newMapId() {
      String key;
      do {
        key = uid();
      } while (Files.exists(path(key)));
      return key;
    }

    void addCopy(Level level, String key) throws IOException {
      renameCopy(level, key, pack);
      add(level);
    }

    void add(Level m) throws IOException {
      m.validate(pack, null);
      Path destination = path(m.mapId);
      synchronized (Library.class) {
        check(!Files.exists(destination), "Map already exists: " + m.mapId);
        atomic(destination, JSON.toJson(m));
      }
    }
  }

  private static void renameCopy(Level level, String key, Pack pack) {
    String old = level.mapId;
    level.mapId = key;
    if (old == null || old.equals(key)) return;
    for (Layer layer : level.layers)
      for (Entity entity : layer.objects)
        for (Field field : pack.types.get(entity.typeId).fields)
          if (field.type.equals("map") && entity.properties.get(field.id).getAsString().equals(old))
            entity.properties.addProperty(field.id, key);
  }

  // Preserve custom ordering and deleted layers, inserting only newly introduced defaults.
  static void addNewLayers(Level level, Pack previous, Pack next) {
    int position = 0;
    for (Layer definition : next.layers) {
      int existing = -1;
      for (int i = 0; i < level.layers.size(); i++)
        if (level.layers.get(i).id.equals(definition.id)) existing = i;
      if (existing >= 0) {
        position = existing + 1;
      } else if (Boolean.TRUE.equals(definition.addOnUpgrade)
          && !previous.defaults.containsKey(definition.id)) {
        check(level.layers.size() < 64, "New layers exceed map limit");
        Layer copy = JSON.fromJson(JSON.toJson(definition), Layer.class);
        copy.addOnUpgrade = null;
        if (copy.tile()) {
          long count = level.layers.stream().filter(Layer::tile).count();
          check(
              (count + 1) * level.width * level.height <= 1048576, "New layer exceeds cell limit");
          copy.tiles = new String[level.width * level.height];
        }
        level.layers.add(position++, copy);
      }
    }
  }

  // Upgrade only families that gained a pattern. Keep authored masks, even in manual maps.
  private static void applyNewPatterns(Level level, Pack previous, Pack next) {
    Map<String, List<String>> replacements = new HashMap<>();
    for (NeighborTerrain rule : next.neighborTerrains) {
      int size = rule.patchSize();
      if (size == 1) continue;
      for (int start = 0; start < rule.variants.size(); start += size) {
        String base = rule.variants.get(start);
        Asset old = previous.art.get(base);
        if (old != null && (old.neighborTerrain == null || old.neighborTerrain.patchSize() == 1)) {
          replacements.put(base, rule.variants.subList(start, start + size));
        }
      }
    }
    if (replacements.isEmpty()) return;
    for (Layer layer : level.layers) {
      if (!layer.tile()) continue;
      for (int i = 0; i < layer.tiles.length; i++) {
        String key = layer.tiles[i];
        List<String> patch = replacements.get(key);
        if (patch == null) continue;
        NeighborTerrain rule = next.art.get(key).neighborTerrain;
        int x = i % level.width, y = i / level.width;
        String replacement =
            patch.get((y % rule.patternHeight) * rule.patternWidth + x % rule.patternWidth);
        if (replacement != null) layer.tiles[i] = replacement;
      }
    }
  }

  static final class Manifest {
    int schemaVersion;
    String packId, packVersion, mapId;
  }

  class Import implements AutoCloseable {
    Path staging;
    Project project;
    Level incoming;
    String changes = "";
    boolean existing;
    String preferred;

    Import(InputStream input) throws IOException {
      staging = Files.createTempDirectory(root, ".import");
      try {
        Path source = Files.createDirectory(staging.resolve("source"));
        Archive.unpack(input, source);
        Path ready = Files.createDirectory(staging.resolve("ready"));
        Files.createDirectory(ready.resolve("levels"));
        Files.copy(source.resolve("pack.json"), ready.resolve("pack.json"));
        if (Files.exists(source.resolve("assets")))
          Files.move(source.resolve("assets"), ready.resolve("assets"));
        project = new Project(ready);
        Pack p = project.pack;
        if (Files.exists(source.resolve("level-package.json"))) {
          Manifest meta = parse(source.resolve("level-package.json"), Manifest.class);
          check(
              meta.schemaVersion == 1
                  && p.packId.equals(meta.packId)
                  && p.packVersion.equals(meta.packVersion),
              "Package mismatch");
          incoming = parse(source.resolve("maps/" + id(meta.mapId) + ".json"), Level.class);
          check(meta.mapId.equals(incoming.mapId), "Invalid map ID");
          incoming.validate(p, null);
          preferred = incoming.mapId;
        }
        Pack prior = null;
        for (Pack q : projects())
          if (q.packId.equals(p.packId)) {
            prior = q;
            break;
          }
        if (Files.exists(root.resolve(p.key()))) {
          check(incoming != null, "This version is installed. Open it in Projects.");
          Path installed = root.resolve(p.key());
          check(equal(installed, ready, "pack.json"), "Same version has different definitions");
          for (String image : project.images.keySet())
            check(equal(installed, ready, image), "Changed " + image);
          project.dir = installed;
          existing = true;
          if (Files.exists(project.path(preferred))) {
            preferred = project.newMapId();
            renameCopy(incoming, preferred, p);
            changes = "Map exists. Import a copy as " + preferred + ".";
          }
          return;
        }
        // Listing projects must not keep every game's assets and starter grids in memory.
        Pack summary = new Pack();
        summary.schemaVersion = 1;
        summary.packId = p.packId;
        summary.packVersion = p.packVersion;
        summary.displayName = p.displayName;
        atomic(ready.resolve("project.json"), JSON.toJson(summary));
        if (incoming != null) project.add(incoming);
        if (prior != null) {
          check(p.compare(prior) > 0, "Older pack version. Existing project unchanged.");
          Project previous = open(prior);
          check(
              previous.pack.tileWidth == p.tileWidth && previous.pack.tileHeight == p.tileHeight,
              "Incompatible grid. Use a new pack ID.");
          Set<String> added = new TreeSet<>(p.art.keySet()),
              removed = new TreeSet<>(previous.pack.art.keySet());
          added.removeAll(previous.pack.art.keySet());
          removed.removeAll(p.art.keySet());
          changes =
              "Upgrade from "
                  + prior.packVersion
                  + ". Old version stays available.\nAdded "
                  + (added.size() > 20 ? added.size() + " assets" : added)
                  + "\nRemoved "
                  + removed;
          for (String key : previous.ids()) {
            Level m = previous.load(key);
            m.packVersion = p.packVersion;
            check(
                !Files.exists(project.path(key)),
                "Map ID conflicts with update. Install the pack first.");
            try {
              addNewLayers(m, previous.pack, p);
              applyNewPatterns(m, previous.pack, p);
              project.add(m);
            } catch (IllegalArgumentException e) {
              throw new IllegalArgumentException(
                  "Cannot migrate " + key + ". Previous version kept. " + e.getMessage());
            }
          }
        }
        for (Level m : p.starterMaps) if (!Files.exists(project.path(m.mapId))) project.add(m);
        if (project.ids().isEmpty()) project.add(Level.blank(p, "room-1", "Room 1", 32, 24));
        if (preferred == null) preferred = project.ids().iterator().next();
      } catch (Exception e) {
        close();
        throw e;
      }
    }

    boolean equal(Path a, Path b, String name) throws IOException {
      return Arrays.equals(
          Files.readAllBytes(a.resolve(name)), Files.readAllBytes(b.resolve(name)));
    }

    Project commit() throws IOException {
      if (existing) project.add(incoming);
      else {
        Path dest = root.resolve(project.pack.key());
        check(!Files.exists(dest), "Already installed");
        project.dir = Files.move(project.dir, dest, StandardCopyOption.ATOMIC_MOVE);
      }
      close();
      return project;
    }

    public void close() throws IOException {
      remove(staging);
    }
  }
}

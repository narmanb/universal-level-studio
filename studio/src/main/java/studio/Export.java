package studio;

import static studio.Model.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.Xml;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.xmlpull.v1.XmlSerializer;

/** The map JSON is authoritative. TMX and previews are derived, read-only views. */
final class Export {
  static void write(OutputStream out, Library.Project project, Level level, boolean withTmx)
      throws IOException {
    Pack pack = project.pack;
    Scene scene = new Scene(project);
    level.validate(pack, project.ids());
    Library.Manifest manifest = new Library.Manifest();
    manifest.schemaVersion = 1;
    manifest.packId = pack.packId;
    manifest.packVersion = pack.packVersion;
    manifest.mapId = level.mapId;
    try (Archive.Writer zip = new Archive.Writer(out)) {
      zip.text("level-package.json", JSON.toJson(manifest));
      zip.put("pack.json", Files.readAllBytes(project.dir.resolve("pack.json")));
      for (String image : new TreeSet<>(project.images.keySet()))
        zip.put(image, Files.readAllBytes(project.dir.resolve(image)));
      zip.text("maps/" + level.mapId + ".json", JSON.toJson(level));
      zip.put("previews/" + level.mapId + ".png", scene.preview(level));
      StringBuilder readme =
          new StringBuilder("# ")
              .append(level.name)
              .append(" (")
              .append(level.mapId)
              .append(")\n\n")
              .append(level.notes)
              .append("\n\nPack ")
              .append(pack.key())
              .append(" included. ")
              .append(level.width)
              .append(" × ")
              .append(level.height)
              .append(" cells of ")
              .append(pack.tileWidth)
              .append(" × ")
              .append(pack.tileHeight)
              .append(
                  " px. Top left origin, +X right, +Y down. Object x,y locate normalized sprite"
                      + " anchors. Rotation clockwise in degrees.\n")
              .append(
                  "Use maps/ JSON with pack.json. Tile IDs in row-major order. Layers back to"
                      + " front. Map references need their target levels separately.\n");
      for (Layer l : level.layers) {
        readme
            .append("\n## ")
            .append(l.name)
            .append(" / ")
            .append(l.id)
            .append(" (")
            .append(l.kind)
            .append(")\n");
        for (Entity e : l.objects)
          readme
              .append("- ")
              .append(pack.art.get(e.assetId).kind)
              .append(" ")
              .append(JSON.toJson(e))
              .append("\n");
      }
      if (withTmx) {
        zip.text("view.tmx", new Export().tmx(zip, scene, level));
        readme.append(
            "\n"
                + "TMX is a compatibility copy. Use canonical JSON for terrain, anchors, schemas,"
                + " layer constraints and reimport.\n");
      }
      zip.text("README.md", readme.toString());
    }
  }

  private final XmlSerializer xml = Xml.newSerializer();

  private void start(String tag, Object... attrs) throws IOException {
    xml.startTag(null, tag);
    for (int i = 0; i < attrs.length; i += 2)
      xml.attribute(null, attrs[i].toString(), attrs[i + 1].toString());
  }

  private void end(String tag) throws IOException {
    xml.endTag(null, tag);
  }

  private void property(String key, String value) throws IOException {
    start("property", "name", key, "value", value);
    end("property");
  }

  private String tmx(Archive.Writer zip, Scene scene, Level m) throws IOException {
    StringWriter text = new StringWriter();
    xml.setOutput(text);
    xml.startDocument("UTF-8", null);
    Pack p = scene.pack;
    start(
        "map",
        "version",
        "1.10",
        "orientation",
        "orthogonal",
        "renderorder",
        "right-down",
        "width",
        m.width,
        "height",
        m.height,
        "tilewidth",
        p.tileWidth,
        "tileheight",
        p.tileHeight,
        "infinite",
        0);
    Set<String> used = new TreeSet<>();
    for (Layer l : m.layers) {
      if (l.tile()) {
        for (String key : l.tiles) if (key != null) used.add(key);
      } else for (Entity e : l.objects) if (!p.art.get(e.assetId).marker()) used.add(e.assetId);
    }
    Map<String, Integer> gids = new HashMap<>();
    if (!used.isEmpty()) {
      int maxW = p.tileWidth, maxH = p.tileHeight;
      for (String key : used) {
        Asset a = p.art.get(key);
        if (!a.tile()) {
          maxW = Math.max(maxW, a.frame[2]);
          maxH = Math.max(maxH, a.frame[3]);
        }
      }
      start(
          "tileset",
          "firstgid",
          1,
          "name",
          p.packId,
          "tilewidth",
          maxW,
          "tileheight",
          maxH,
          "tilecount",
          used.size(),
          "columns",
          0,
          "objectalignment",
          "bottomleft");
      long pixels = 0;
      for (String key : used) {
        Asset a = p.art.get(key);
        int w = a.tile() ? p.tileWidth : a.frame[2], h = a.tile() ? p.tileHeight : a.frame[3];
        check(
            (pixels += (long) w * h) <= 16000000, "Too many Tiled frames. Export canonical only.");
        String image = "frames/" + key + ".png";
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        scene.asset(new Canvas(b), a, 0, 0, w, h, 255);
        zip.put(image, Scene.png(b));
        start("tile", "id", gids.size(), "type", key);
        gids.put(key, gids.size() + 1);
        start("image", "width", w, "height", h, "source", image);
        end("image");
        end("tile");
      }
      end("tileset");
    }
    int lid = 1, oid = 1;
    for (Layer l : m.layers) {
      String tag = l.tile() ? "layer" : "objectgroup";
      start(
          tag,
          "name",
          l.name,
          "id",
          lid++,
          "visible",
          l.visible ? 1 : 0,
          "opacity",
          l.opacity,
          "locked",
          l.locked ? 1 : 0);
      if (l.tile()) {
        xml.attribute(null, "width", "" + m.width);
        xml.attribute(null, "height", "" + m.height);
        start("data", "encoding", "csv");
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i < l.tiles.length; i++) {
          if (i > 0) csv.append(",");
          if (i % m.width == 0) csv.append("\n");
          csv.append(gids.getOrDefault(l.tiles[i], 0));
        }
        xml.text(csv.toString());
        end("data");
      } else {
        xml.attribute(null, "draworder", "index");
        for (Entity e : l.objects) {
          Asset a = p.art.get(e.assetId);
          double r = Math.toRadians(e.rotationDegrees);
          float dx = -a.originX * e.width, dy = ((a.marker() ? 0 : 1) - a.originY) * e.height;
          start(
              "object",
              "id",
              oid++,
              "name",
              e.instanceId,
              "type",
              e.typeId,
              "x",
              e.x + dx * Math.cos(r) - dy * Math.sin(r),
              "y",
              e.y + dx * Math.sin(r) + dy * Math.cos(r),
              "width",
              e.width,
              "height",
              e.height,
              "rotation",
              e.rotationDegrees);
          if (!a.marker()) xml.attribute(null, "gid", "" + gids.get(a.id));
          start("properties");
          property("studio.asset", a.id);
          property("studio.properties", JSON.toJson(e.properties));
          end("properties");
          end("object");
        }
      }
      end(tag);
    }
    end("map");
    xml.endDocument();
    return text.toString();
  }
}

package studio;

import static org.junit.Assert.*;
import static studio.Model.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RuntimeTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  Library lib;
  Library.Project project;
  Pack p;
  Editor ed;

  @Before
  public void install() throws Exception {
    lib = new Library(temp.newFolder().toPath());
    try (Library.Import imp =
        lib.new Import(Files.newInputStream(Paths.get("src/main/assets/Reedbank.zip")))) {
      project = imp.commit();
    }
    p = project.pack;
    ed = new Editor(p, project.load("landing"));
  }

  @Test
  public void shoreline() {
    assertTrue(p.warnings.isEmpty());
    String original = JSON.toJson(ed.map);
    ed.choose(p.art.get("water"));
    ed.startTiles();
    Editor.draw(Editor.Tool.Line, 2, 2, 4, 2, ed::dab);
    ed.commit();
    assertEquals("water", ed.layer().tiles[38]);
    assertEquals("bank-10", ed.layer().tiles[37]);
    String painted = JSON.toJson(ed.map);
    ed.travel(false);
    assertEquals(original, JSON.toJson(ed.map));
    ed.travel(true);
    assertEquals(painted, JSON.toJson(ed.map));
    ed.travel(false);
    ed.map.autoTile = false;
    ed.startTiles();
    ed.dab(2, 2);
    ed.commit();
    assertEquals("grass", ed.layer().tiles[37]);
    ed.startTiles();
    ed.dab(1, 2);
    ed.cancel();
    assertEquals("grass", ed.layer().tiles[37]);
    ed.startTiles();
    Editor.draw(Editor.Tool.Box, 0, 0, 4, 4, ed::dab);
    ed.commit();
    for (int y = 0; y <= 4; y++)
      for (int x = 0; x <= 4; x++) assertEquals("water", ed.layer().tiles[x + y * 18]);
    ed.tool = Editor.Tool.Erase;
    ed.startTiles();
    ed.dab(2, 2);
    ed.commit();
    assertNull(ed.layer().tiles[38]);
    ed.layer().locked = true;
    assertThrows(IllegalArgumentException.class, ed::startTiles);
  }

  @Test
  public void roundTrip() throws Exception {
    ed.choose(p.art.get("slime"));
    ed.change(() -> ed.place(43.25f, 96.5f));
    ed.change(
        () -> {
          ed.selection().rotationDegrees = 35;
          ed.selection().properties.addProperty("health", 50);
        });
    assertThrows(
        IllegalArgumentException.class,
        () -> ed.change(() -> ed.selection().properties.addProperty("health", -1)));
    assertEquals(50, ed.selection().properties.get("health").getAsInt());
    String raw = JSON.toJson(ed.map);
    Library.atomic(project.path("landing"), raw);
    assertEquals(raw, JSON.toJson(project.load("landing")));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    Export.write(out, project, ed.map, true);
    Path dest = temp.newFolder().toPath();
    Archive.unpack(new ByteArrayInputStream(out.toByteArray()), dest);
    org.w3c.dom.Document xml =
        javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(dest.resolve("view.tmx").toFile());
    assertEquals("18", xml.getDocumentElement().getAttribute("width"));
    assertEquals(5, xml.getElementsByTagName("object").getLength());
    assertEquals(396, xml.getElementsByTagName("data").item(0).getTextContent().split(",").length);
    assertTrue(Files.size(dest.resolve("previews/landing.png")) > 1000);
    Library fresh = new Library(temp.newFolder().toPath());
    try (Library.Import imp = fresh.new Import(new ByteArrayInputStream(out.toByteArray()))) {
      assertEquals(raw, JSON.toJson(imp.commit().load("landing")));
    }
    try (Library.Import imp = lib.new Import(new ByteArrayInputStream(out.toByteArray()))) {
      assertNotEquals("landing", imp.preferred);
      imp.commit();
      assertEquals(2, project.ids().size());
    }
    if ("1".equals(System.getenv("WRITE_SAMPLE")))
      Files.write(Paths.get("../examples/landing.level.zip"), out.toByteArray());
  }

  byte[] pack(Pack q) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (Archive.Writer z = new Archive.Writer(out)) {
      z.text("pack.json", JSON.toJson(q));
      for (String image : project.images.keySet())
        z.put(image, Files.readAllBytes(project.dir.resolve(image)));
    }
    return out.toByteArray();
  }

  @Test
  public void isolationAndUpgrade() throws Exception {
    Pack q = JSON.fromJson(JSON.toJson(p), Pack.class);
    q.starterMaps.clear();
    q.packId = "second";
    try (Library.Import imp = lib.new Import(new ByteArrayInputStream(pack(q)))) {
      assertEquals("room-1", imp.commit().ids().iterator().next());
    }
    q.packId = p.packId;
    q.packVersion = "1.1.0";
    Asset a = JSON.fromJson(JSON.toJson(p.art.get("slime")), Asset.class);
    a.id = "boss";
    a.category = "Bosses";
    q.assets.add(a);
    try (Library.Import imp = lib.new Import(new ByteArrayInputStream(pack(q)))) {
      assertTrue(imp.changes.contains("boss"));
    }
    assertEquals(2, lib.projects().size());
    try (Library.Import imp = lib.new Import(new ByteArrayInputStream(pack(q)))) {
      Library.Project next = imp.commit();
      assertEquals("1.1.0", next.load("landing").packVersion);
      assertTrue(next.pack.art.containsKey("boss"));
    }
    assertEquals("1.0.0", project.load("landing").packVersion);
    q.packVersion = "2.0.0";
    q.assets.removeIf(t -> t.id.equals("slime"));
    assertThrows(
        IllegalArgumentException.class, () -> lib.new Import(new ByteArrayInputStream(pack(q))));
    assertEquals(3, lib.projects().size());
  }

  @Test
  public void rejectUnsafe() throws Exception {
    for (String s :
        Arrays.asList("../evil", "/absolute", "C:/file", "a/../b", "./foo", "bad\\evil"))
      assertThrows(IllegalArgumentException.class, () -> Archive.path(s));
    p.schemaVersion = 3;
    assertThrows(
        IllegalArgumentException.class, () -> lib.new Import(new ByteArrayInputStream(pack(p))));
    p.schemaVersion = 1;
    p.packId = "other";
    p.starterMaps.clear();
    p.assets.get(0).frame[0] = 5000;
    assertThrows(
        IllegalArgumentException.class, () -> lib.new Import(new ByteArrayInputStream(pack(p))));
    p.assets.get(0).frame[0] = 0;
    p.assets.get(0).image = "assets/gone.png";
    assertThrows(
        IllegalArgumentException.class, () -> lib.new Import(new ByteArrayInputStream(pack(p))));
    assertEquals(1, lib.projects().size());
  }

  @Test
  public void layersAndReferences() throws Exception {
    String start = JSON.toJson(ed.map);
    ed.change(ed::duplicateLayer);
    String copy = ed.active;
    ed.change(
        () -> {
          Collections.swap(ed.map.layers, 0, 1);
          ed.layer().visible = false;
          ed.layer().opacity = .5f;
        });
    assertEquals(copy, ed.map.layers.get(0).id);
    assertThrows(IllegalArgumentException.class, ed::startTiles);
    ed.travel(false);
    ed.travel(false);
    assertEquals(start, JSON.toJson(ed.map));
    ed.tool = Editor.Tool.Erase;
    ed.startTiles();
    ed.dab(2, 2);
    ed.commit();
    ed.tileSelection = 37;
    ed.selectedLayer = ed.active;
    ed.change(() -> ed.moveTile(38));
    assertNull(ed.layer().tiles[37]);
    assertEquals("grass", ed.layer().tiles[38]);
    ed.travel(false);
    assertNull(ed.layer().tiles[38]);
    ed.choose(p.art.get("exit"));
    ed.change(() -> ed.place(48, 64));
    ed.change(() -> ed.selection().properties.addProperty("target", "missing-room"));
    assertThrows(IllegalArgumentException.class, () -> ed.map.validate(p, project.ids()));
    ed.travel(false);
    ed.change(() -> ed.selection().properties.addProperty("target", "landing"));
    ed.map.validate(p, project.ids());
    ed.choose(p.art.get("scout"));
    assertThrows(IllegalArgumentException.class, () -> ed.change(() -> ed.place(1, 1)));
  }

  @Test
  public void largeMap() {
    long t = System.nanoTime();
    Editor e = new Editor(p, Level.blank(p, "wide", "Wide", 256, 256));
    e.choose(p.art.get("grass"));
    e.startTiles();
    e.fill(0, 0);
    e.commit();
    e.choose(p.art.get("slime"));
    e.change(
        () -> {
          for (int i = 0; i < 400; i++) e.place(i * 3, i * 6);
        });
    String json = JSON.toJson(e.map);
    assertEquals(400, JSON.fromJson(json, Level.class).layers.get(2).objects.size());
    System.out.println(
        "256x256 fill, 400 instances and JSON round trip ms: " + (System.nanoTime() - t) / 1000000);
  }
}

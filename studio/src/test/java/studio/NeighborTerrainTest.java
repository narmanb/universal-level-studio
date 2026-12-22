package studio;

import static org.junit.Assert.*;
import static studio.Model.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class NeighborTerrainTest {
  private static Asset tile(String id) {
    Asset asset = new Asset();
    asset.id = id;
    asset.kind = "tile";
    asset.displayName = id;
    asset.category = "Terrain";
    asset.image = "assets/grid.png";
    asset.defaultLayerId = "ground";
    return asset;
  }

  private static Pack pack() {
    Pack pack = new Pack();
    pack.schemaVersion = 2;
    pack.packId = "mine";
    pack.packVersion = "1.0.0";
    pack.displayName = "Mine";
    pack.tileWidth = pack.tileHeight = 16;
    Layer ground = new Layer();
    ground.id = "ground";
    ground.name = "Ground";
    ground.kind = "tile";
    pack.layers = List.of(ground);
    pack.assets = new ArrayList<>();
    NeighborTerrain rule = new NeighborTerrain();
    rule.id = "rock";
    rule.match = "occupied";
    rule.invert = true;
    rule.outsideMatches = true;
    rule.variants = new ArrayList<>();
    for (int mask = 0; mask < 16; mask++) {
      String id = "rock-" + mask;
      pack.assets.add(tile(id));
      rule.variants.add(id);
    }
    pack.assets.add(tile("raw"));
    pack.neighborTerrains = List.of(rule);
    pack.prepare();
    return pack;
  }

  @Test
  public void upgradeAddsNewOverlayOnceWithoutChangingExistingTerrain() {
    Pack old = pack(), next = pack();
    Layer ore = new Layer();
    ore.id = "ore";
    ore.kind = "tile";
    ore.name = "Ore";
    next.layers = List.of(old.layers.get(0), ore);
    next.prepare();
    Level level = Level.blank(old, "mine", "Mine", 3, 4);
    Library.addNewLayers(level, old, next);
    assertEquals(1, level.layers.size());
    ore.addOnUpgrade = true;
    level.layers.get(0).tiles[1] = "rock-0";
    Library.addNewLayers(level, old, next);
    Library.addNewLayers(level, old, next);
    assertEquals(2, level.layers.size());
    assertEquals("rock-0", level.layers.get(0).tiles[1]);
    assertArrayEquals(new String[12], level.layers.get(1).tiles);
    assertNull(ore.tiles);
  }

  @Test
  public void erasingAndClosingTunnelUpdatesAllFourEdgesAndSupportsUndo() {
    Pack pack = pack();
    Editor editor = new Editor(pack, Level.blank(pack, "room", "Room", 3, 3));
    Arrays.fill(editor.layer().tiles, "rock-0");
    editor.tool = Editor.Tool.Erase;
    editor.startTiles();
    editor.dab(1, 1);
    editor.commit();

    assertArrayEquals(
        new String[] {
          "rock-0", "rock-4", "rock-0", "rock-2", null, "rock-8", "rock-0", "rock-1", "rock-0"
        },
        editor.layer().tiles);
    editor.travel(false);
    for (String asset : editor.layer().tiles) assertEquals("rock-0", asset);
    editor.travel(true);
    assertNull(editor.layer().tiles[4]);
    editor.choose(pack.art.get("raw"));
    editor.startTiles();
    editor.dab(1, 1);
    editor.commit();
    assertEquals("raw", editor.layer().tiles[4]);
    assertEquals("rock-0", editor.layer().tiles[1]);

    editor.map.autoTile = false;
    editor.tool = Editor.Tool.Erase;
    editor.startTiles();
    editor.dab(1, 1);
    editor.commit();
    assertEquals("rock-0", editor.layer().tiles[1]);
  }

  @Test
  public void fillCrossesDifferentSpritesOfTheSameTerrain() {
    Pack pack = pack();
    Editor editor = new Editor(pack, Level.blank(pack, "room", "Room", 3, 1));
    editor.layer().tiles = new String[] {"rock-0", "rock-2", "raw"};
    editor.choose(pack.art.get("raw"));
    editor.tool = Editor.Tool.Fill;
    editor.startTiles();
    editor.fill(0, 0);
    editor.commit();
    assertArrayEquals(new String[] {"raw", "raw", "raw"}, editor.layer().tiles);
  }

  @Test
  public void diagonalsRequireTheirTwoSidesWhenConfigured() {
    Pack pack = pack();
    NeighborTerrain rule = pack.neighborTerrains.get(0);
    rule.neighbors = 8;
    rule.gateDiagonals = true;
    rule.match = "family";
    rule.invert = false;
    rule.variants = new ArrayList<>(java.util.Collections.nCopies(256, "rock-0"));
    rule.variants.set(19, "rock-1");
    pack.prepare();
    Asset rock = pack.art.get("rock-0");
    String[] tiles = {null, "rock-0", "rock-0", null, "rock-0", "raw", null, null, null};
    assertEquals("rock-0", rule.resolve(rock, pack.art, tiles, 3, 3, 1, 1));
    tiles[5] = "rock-0";
    assertEquals("rock-1", rule.resolve(rock, pack.art, tiles, 3, 3, 1, 1));
  }

  @Test
  public void validatesRuleSchemaAndVariantReferences() {
    Pack pack = pack();
    pack.schemaVersion = 1;
    assertThrows(IllegalArgumentException.class, pack::prepare);
    pack.schemaVersion = 2;
    pack.neighborTerrains.get(0).variants.set(3, "missing");
    assertThrows(IllegalArgumentException.class, pack::prepare);
  }

  @Test
  public void patternUsesMapCoordinatesAcrossBrushStrokesAndMasks() {
    Pack pack = pack();
    NeighborTerrain rule = pack.neighborTerrains.get(0);
    rule.patternWidth = rule.patternHeight = 4;
    assertThrows(IllegalArgumentException.class, pack::prepare);
    rule.variants.clear();
    for (int mask = 0; mask < 16; mask++) {
      for (int phase = 0; phase < 16; phase++) {
        String id = "piece-" + mask + "-" + phase;
        pack.assets.add(tile(id));
        rule.variants.add(id);
      }
    }
    pack.prepare();
    Editor editor = new Editor(pack, Level.blank(pack, "cave", "Cave", 8, 4));
    editor.choose(pack.art.get("piece-0-0"));
    for (int x = 0; x < 8; x++) {
      editor.startTiles();
      editor.dab(x, 3);
      editor.commit();
    }
    for (int x = 0; x < 8; x++)
      assertEquals("piece-1-" + (12 + x % 4), editor.layer().tiles[24 + x]);
    editor.tool = Editor.Tool.Erase;
    editor.startTiles();
    editor.dab(4, 3);
    editor.commit();
    assertEquals("piece-3-15", editor.layer().tiles[27]);
    assertEquals("piece-9-13", editor.layer().tiles[29]);
    editor.travel(false);
    assertEquals("piece-1-12", editor.layer().tiles[28]);
  }
}

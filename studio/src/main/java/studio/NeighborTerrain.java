package studio;

import static studio.Model.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A pack-defined lookup from neighboring cells to the sprite for a terrain family. */
final class NeighborTerrain {
  private static final int[] DX = {0, 1, 0, -1, 1, 1, -1, -1};
  private static final int[] DY = {-1, 0, 1, 0, -1, 1, 1, -1};
  private static final int[] DIAGONAL_SIDES = {3, 6, 12, 9};

  String id;
  String match;
  int neighbors = 4;
  boolean invert;
  boolean outsideMatches;
  boolean gateDiagonals;
  // Each neighbor mask owns a row-major patch, anchored at map cell (0, 0).
  int patternWidth = 1;
  int patternHeight = 1;
  List<String> variants;

  int patchSize() {
    return patternWidth * patternHeight;
  }

  void bind(Map<String, Asset> art, List<String> warnings) {
    check(
        "occupied".equals(match) || "family".equals(match) || "group".equals(match),
        "Invalid neighbor match mode: " + id);
    check(neighbors == 4 || neighbors == 8, "Expected four or eight neighbors: " + id);
    check(!gateDiagonals || neighbors == 8, "Diagonal gating requires eight neighbors: " + id);
    check(
        patternWidth >= 1 && patternWidth <= 64 && patternHeight >= 1 && patternHeight <= 64,
        "Invalid terrain pattern dimensions: " + id);
    check(
        variants != null && variants.size() == (1 << neighbors) * patchSize(),
        "Incorrect mask table size: " + id);
    Set<String> used = new HashSet<>();
    String group = null;
    for (String key : variants) {
      if (key == null || !used.add(key)) continue;
      Asset asset = art.get(key);
      check(
          asset != null && asset.tile() && asset.corners == null && asset.neighborTerrain == null,
          "Invalid or shared neighbor terrain variant: " + key);
      if ("group".equals(match)) {
        check(asset.connectGroup != null, "Missing connectGroup: " + key);
        if (group == null) group = asset.connectGroup;
        check(group.equals(asset.connectGroup), "Inconsistent connectGroup in " + id);
      }
      asset.neighborTerrain = this;
    }
    check(!used.isEmpty(), "No terrain variants: " + id);
    for (int index = 0; index < variants.size(); index++) {
      int mask = index / patchSize();
      if (gateDiagonals && gate(mask ^ inversionMask()) != (mask ^ inversionMask())) continue;
      if (variants.get(index) == null) {
        warnings.add("Incomplete neighbor terrain: " + id);
        break;
      }
    }
  }

  private int inversionMask() {
    return invert ? (1 << neighbors) - 1 : 0;
  }

  private static int gate(int mask) {
    for (int i = 0; i < 4; i++) {
      if ((mask & DIAGONAL_SIDES[i]) != DIAGONAL_SIDES[i]) mask &= ~(1 << (i + 4));
    }
    return mask;
  }

  String resolve(
      Asset asset, Map<String, Asset> art, String[] tiles, int width, int height, int x, int y) {
    int mask = 0;
    for (int i = 0; i < neighbors; i++) {
      int nx = x + DX[i], ny = y + DY[i];
      boolean connected = outsideMatches;
      if (nx >= 0 && ny >= 0 && nx < width && ny < height) {
        Asset neighbor = art.get(tiles[ny * width + nx]);
        connected =
            neighbor != null
                && switch (match) {
                  case "occupied" -> true;
                  case "family" -> neighbor.neighborTerrain == this;
                  case "group" -> asset.connectGroup.equals(neighbor.connectGroup);
                  default -> throw new IllegalStateException("Invalid match mode: " + match);
                };
      }
      if (connected) mask |= 1 << i;
    }
    if (gateDiagonals) mask = gate(mask);
    int phase = (y % patternHeight) * patternWidth + (x % patternWidth);
    return variants.get((mask ^ inversionMask()) * patchSize() + phase);
  }
}

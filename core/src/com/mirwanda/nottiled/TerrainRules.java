package com.mirwanda.nottiled;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Shared NotTiled Terrainify corner propagation and tileset variant index.
 * Directions 0..7 scan the eight neighbors in row order, 8 is the stamp.
 * Corners are top left, top right, bottom left, bottom right. */
public final class TerrainRules<T> {
    private final HashMap<String, List<T>> variants = new HashMap<>();

    public void add(String key, T tile) {
        List<T> list = variants.get(key);
        if (list == null) {
            list = new ArrayList<>();
            variants.put(key, list);
        }
        list.add(tile);
    }

    public List<T> lookup(String key) {
        List<T> result = variants.get(key);
        return result != null ? result : new ArrayList<T>(0);
    }

    public static int[] terrainInt(int direction, int[] aa, int[] bb) {
        if (aa == null)
            aa = new int[] { -1, -1, -1, -1 };
        if (bb == null)
            bb = new int[] { -1, -1, -1, -1 };
        int[] cc = null;
        switch (direction) {
            case 0:
                cc = new int[] { bb[0], bb[1], bb[2], aa[3] };
                break;
            case 1:
                cc = new int[] { bb[0], bb[1], aa[2], aa[3] };
                break;
            case 2:
                cc = new int[] { bb[0], bb[1], aa[2], bb[3] };
                break;
            case 3:
                cc = new int[] { bb[0], aa[1], bb[2], aa[3] };
                break;
            case 4:
                cc = new int[] { aa[0], bb[1], aa[2], bb[3] };
                break;
            case 5:
                cc = new int[] { bb[0], aa[1], bb[2], bb[3] };
                break;
            case 6:
                cc = new int[] { aa[0], aa[1], bb[2], bb[3] };
                break;
            case 7:
                cc = new int[] { aa[0], bb[1], bb[2], bb[3] };
                break;
            case 8:
                cc = new int[] { aa[0], aa[1], aa[2], aa[3] };
                break;
        }
        return cc;
    }

}

package studio;

import static studio.Controls.*;
import static studio.Model.*;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.google.gson.*;
import java.util.*;

final class Panels {
  final Workspace ui;
  final Editor ed;
  final Pack pack;
  final LinearLayout left, right;
  final Set<String> folded = new HashSet<>();
  final ListView list;
  final List<Object> rows = new ArrayList<>();
  final EditText search;
  final BaseAdapter adapter;
  final String favKey;
  final Set<String> stars;

  Panels(Workspace ui) {
    this.ui = ui;
    ed = ui.ed;
    pack = ed.pack;
    favKey = "stars/" + pack.packId;
    stars = new HashSet<>(ui.prefs.getStringSet(favKey, Collections.emptySet()));
    left = ui.box(false);
    right = ui.box(false);
    for (View v : new View[] {left, right}) {
      v.setBackgroundColor(PANEL);
      v.setClickable(true);
      v.setElevation(ui.dp(5));
      ui.canvas.addView(v);
    }
    search = new EditText(ui);
    search.setSingleLine(true);
    search.setHint("Find assets or tags");
    search.setTextSize(14);
    left.addView(search, MATCH, ui.dp(48));
    list = new ListView(ui);
    adapter =
        new BaseAdapter() {
          public int getCount() {
            return rows.size();
          }

          public Object getItem(int position) {
            return rows.get(position);
          }

          public long getItemId(int position) {
            return position;
          }

          public View getView(int position, View previous, ViewGroup parent) {
            Object item = rows.get(position);
            if (item instanceof Asset) return assetButton((Asset) item);
            String path = (String) item;
            TextView v =
                ui.button(
                    (folded.contains(path) ? "▸  " : "▾  ")
                        + path.substring(path.lastIndexOf('/') + 1),
                    false,
                    () -> {
                      if (!folded.add(path)) folded.remove(path);
                      populate();
                    });
            v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            v.setPadding(ui.dp(path.contains("/") ? 20 : 8), 0, 0, 0);
            v.setTextColor(MINT);
            v.setBackgroundColor(PANEL);
            return v;
          }
        };
    list.setAdapter(adapter);
    left.addView(list, MATCH, MATCH);
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            populate();
          }

          public void afterTextChanged(Editable s) {}
        });
    for (Asset a : pack.assets) if (a.category.contains("/")) folded.add(a.category);
  }

  Drawable icon(Asset a) {
    return new Drawable() {
      public int getIntrinsicWidth() {
        return ui.dp(34);
      }

      public int getIntrinsicHeight() {
        return ui.dp(34);
      }

      public void setAlpha(int alpha) {}

      public void setColorFilter(ColorFilter f) {}

      public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
      }

      public void draw(Canvas c) {
        Rect b = getBounds();
        float w = a.marker() ? 1 : a.frame[2], h = a.marker() ? 1 : a.frame[3];
        float z = Math.min((b.width() - 6) / w, (b.height() - 6) / h);
        ui.scene.asset(
            c, a, b.exactCenterX() - w * z / 2, b.exactCenterY() - h * z / 2, w * z, h * z, 255);
      }
    };
  }

  TextView assetButton(Asset a) {
    TextView v =
        ui.button(
            (stars.contains(a.id) ? "★ " : "") + a.displayName, ed.asset == a, () -> ui.choose(a));
    v.setCompoundDrawablesWithIntrinsicBounds(icon(a), null, null, null);
    v.setCompoundDrawablePadding(ui.dp(6));
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setTooltipText("Hold to favorite");
    v.setOnLongClickListener(
        q -> {
          if (!stars.add(a.id)) stars.remove(a.id);
          ui.prefs.edit().putStringSet(favKey, new HashSet<>(stars)).apply();
          ui.refresh();
          return true;
        });
    return v;
  }

  void populate() {
    rows.clear();
    String query = value(search).toLowerCase(Locale.ROOT).trim();
    if (query.isEmpty()) {
      if (!stars.isEmpty()) section("★ Favorites", new TreeSet<>(stars));
      if (!ui.recent.isEmpty()) section("Recent", ui.recent);
    }
    Map<String, List<Asset>> groups = new TreeMap<>();
    for (Asset a : pack.assets) {
      if (ed.map.autoTile
          && a.neighborTerrain != null
          && a.neighborTerrain.patchSize() > 1
          && !a.id.equals(a.neighborTerrain.variants.get(0))
          && a.neighborTerrain.variants.get(0) != null) continue;
      if (!query.isEmpty()
          && !(a.displayName + " " + a.id + " " + a.category + " " + a.tags)
              .toLowerCase(Locale.ROOT)
              .contains(query)) continue;
      groups.computeIfAbsent(a.category, s -> new ArrayList<>()).add(a);
    }
    Set<String> shown = new HashSet<>();
    for (String key : groups.keySet()) {
      String path = "";
      boolean hidden = false;
      for (String name : key.split("/")) {
        path = path.isEmpty() ? name : path + "/" + name;
        if (shown.add(path)) rows.add(path);
        if (folded.contains(path) && query.isEmpty()) {
          hidden = true;
          break;
        }
      }
      if (!hidden) rows.addAll(groups.get(key));
    }
    adapter.notifyDataSetChanged();
  }

  void section(String name, Collection<String> ids) {
    rows.add(name);
    if (!folded.contains(name))
      for (String id : ids) if (pack.art.containsKey(id)) rows.add(pack.art.get(id));
  }

  boolean covered(float x, float y) {
    return (left.isShown() && x < left.getRight()) || (right.isShown() && x >= right.getLeft());
  }

  void update() {
    int width = ui.getResources().getConfiguration().screenWidthDp;
    boolean narrow = width < 600;
    int size = ui.dp(Math.min(272, (int) (width * (narrow ? .57 : .32))));
    boolean showRight = ui.right && !ui.board.preview;
    boolean showLeft = ui.left && !ui.board.preview && !(narrow && showRight);
    left.setVisibility(showLeft ? View.VISIBLE : View.GONE);
    right.setVisibility(showRight ? View.VISIBLE : View.GONE);
    left.setLayoutParams(new FrameLayout.LayoutParams(size, MATCH, Gravity.LEFT));
    right.setLayoutParams(new FrameLayout.LayoutParams(size, MATCH, Gravity.RIGHT));
    if (showLeft) populate();
    if (showRight) layerPanel();
  }

  void layerPanel() {
    int scroll = right.getChildCount() == 0 ? 0 : right.getChildAt(0).getScrollY();
    right.removeAllViews();
    LinearLayout body = ui.box(false);
    ScrollView sv = ui.scroll(body);
    right.addView(sv, MATCH, MATCH);
    Layer layer = ed.layer();
    if (ed.tool == Editor.Tool.Select && ed.selectedTile() != null) {
      Asset tile = pack.art.get(ed.selectedTile());
      body.addView(
          ui.label(
              tile.displayName
                  + " · "
                  + ed.tileSelection % ed.map.width
                  + ", "
                  + ed.tileSelection / ed.map.width,
              MINT,
              14));
      LinearLayout tools = ui.box(true);
      ui.stretch(
          tools,
          ui.button(
              "Copy",
              false,
              () -> {
                ed.asset = tile;
                ed.tool = Editor.Tool.Stamp;
                ed.tileSelection = -1;
                ui.refresh();
              }));
      ui.stretch(tools, ui.button("Delete", false, () -> ui.edit(() -> ed.moveTile(-1))));
      body.addView(tools);
    }
    if (ed.selection() != null) {
      Entity e = ed.selection();
      body.addView(ui.label(pack.art.get(e.assetId).displayName, MINT, 17));
      body.addView(ui.button("Inspect sprite", false, this::entityForm));
      LinearLayout row = ui.box(true);
      ui.stretch(
          row,
          ui.button(
              "Copy",
              false,
              () ->
                  ui.edit(
                      () -> {
                        ed.editable();
                        Entity copy = Editor.copy(ed.selection());
                        copy.instanceId = uid();
                        copy.x += pack.tileWidth;
                        ed.layer().objects.add(copy);
                        ed.selected = copy.instanceId;
                      })));
      ui.stretch(
          row,
          ui.button(
              "Delete",
              false,
              () ->
                  ui.edit(
                      () -> {
                        ed.editable();
                        ed.layer().objects.remove(ed.selection());
                        ed.selected = null;
                      })));
      body.addView(row);
    }
    body.addView(ui.label("Layers · front first", MINT, 14));
    for (int i = ed.map.layers.size() - 1; i >= 0; i--) {
      Layer l = ed.map.layers.get(i);
      String name =
          (l.locked ? "Locked · " : "") + (l.visible ? "" : "Hidden · ") + l.name + "\n" + l.kind;
      TextView b =
          ui.button(
              name,
              l == layer,
              () -> {
                ed.active = l.id;
                ed.selected = null;
                ed.tileSelection = -1;
                ui.refresh();
              });
      b.setTextSize(13);
      body.addView(b, MATCH, ui.dp(52));
    }
    LinearLayout row = ui.box(true);
    ui.stretch(
        row,
        ui.button(
            layer.locked ? "Unlock" : "Lock",
            layer.locked,
            () -> ui.edit(() -> ed.layer().locked = !ed.layer().locked)));
    ui.stretch(
        row,
        ui.button(
            layer.visible ? "Hide" : "Show",
            false,
            () -> ui.edit(() -> ed.layer().visible = !ed.layer().visible)));
    body.addView(row);
    row = ui.box(true);
    for (int delta : new int[] {1, -1})
      ui.stretch(
          row,
          ui.button(
              delta > 0 ? "Raise" : "Lower",
              false,
              () ->
                  ui.edit(
                      () -> {
                        int pos = ed.map.layers.indexOf(ed.layer());
                        check(
                            pos + delta >= 0 && pos + delta < ed.map.layers.size(),
                            "Already at edge");
                        Collections.swap(ed.map.layers, pos, pos + delta);
                      })));
    body.addView(row);
    body.addView(ui.button("Layer properties", false, () -> layerForm(false)));
    body.addView(ui.button("+ Add layer", false, () -> layerForm(true)));
    body.addView(ui.button("Duplicate layer", false, () -> ui.edit(ed::duplicateLayer)));
    body.addView(
        ui.button(
            "Delete layer",
            false,
            () ->
                ui.confirm(
                    "Delete " + layer.name + "?",
                    "Remove all content on this layer.",
                    () -> ui.edit(ed::deleteLayer))));
    sv.post(() -> sv.scrollTo(0, scroll));
  }

  void layerForm(boolean add) {
    Controls.Form f = ui.new Form();
    Layer l = ed.layer();
    EditText name = f.field("Name", add ? "" : l.name, false);
    Spinner kind = add ? f.choice("Type", Arrays.asList("Tile", "Object"), 0) : null;
    EditText alpha = f.number("Opacity (0–1)", add ? 1 : l.opacity);
    f.show(
        add ? "New layer" : l.id,
        () ->
            ui.edit(
                () -> {
                  Layer target = add ? new Layer() : ed.layer();
                  if (add) {
                    target.id = uid();
                    target.kind = kind.getSelectedItemPosition() == 0 ? "tile" : "object";
                    if (target.tile()) target.tiles = new String[ed.map.width * ed.map.height];
                    ed.map.layers.add(target);
                    ed.active = target.id;
                    ed.selected = null;
                  }
                  target.name = value(name);
                  target.opacity = decimal(alpha);
                }));
  }

  void entityForm() throws Exception {
    ed.editable();
    Entity e = ed.selection();
    Asset a = pack.art.get(e.assetId);
    Controls.Form f = ui.new Form();
    f.body.addView(ui.label(e.instanceId, MUTED, 12));
    List<String> ids = new ArrayList<>(), names = new ArrayList<>();
    for (Layer l : ed.map.layers)
      if (l.accepts(a) && !l.locked && l.visible) {
        ids.add(l.id);
        names.add(l.name);
      }
    Spinner layer = f.choice("Layer", names, ids.indexOf(ed.active));
    EditText x = f.number("X", e.x),
        y = f.number("Y", e.y),
        angle = f.number("Clockwise degrees", e.rotationDegrees);
    EditText w = f.number("Width", e.width), h = f.number("Height", e.height);
    List<Runnable> updates = new ArrayList<>();
    for (Field field : pack.types.get(e.typeId).fields) {
      JsonElement value = e.properties.get(field.id);
      if (field.type.equals("boolean")) {
        CheckBox c = f.toggle(field.label, value.getAsBoolean());
        updates.add(() -> ed.selection().properties.addProperty(field.id, c.isChecked()));
      } else if (Arrays.asList("enum", "asset", "entity", "map").contains(field.type)) {
        List<String> keys = new ArrayList<>(), labels = new ArrayList<>();
        if (field.type.equals("enum")) {
          keys.addAll(field.options.keySet());
          labels.addAll(field.options.values());
        } else {
          keys.add("");
          if (field.type.equals("asset")) keys.addAll(pack.art.keySet());
          if (field.type.equals("map")) keys.addAll(ui.project.ids());
          if (field.type.equals("entity"))
            for (Layer l : ed.map.layers) for (Entity other : l.objects) keys.add(other.instanceId);
          if (!keys.contains(value.getAsString())) keys.add(value.getAsString());
          labels.addAll(keys);
          labels.set(0, "None");
        }
        Spinner choice = f.choice(field.label, labels, keys.indexOf(value.getAsString()));
        updates.add(
            () ->
                ed.selection()
                    .properties
                    .addProperty(field.id, keys.get(choice.getSelectedItemPosition())));
      } else {
        boolean numeric = field.type.equals("integer") || field.type.equals("decimal");
        EditText input =
            numeric
                ? f.number(field.label, value.getAsNumber())
                : f.field(field.label, value.getAsString(), field.type.equals("text"));
        updates.add(
            () -> {
              if (numeric)
                ed.selection().properties.addProperty(field.id, Double.parseDouble(value(input)));
              else ed.selection().properties.addProperty(field.id, value(input));
            });
      }
    }
    f.show(
        a.displayName,
        () ->
            ui.edit(
                () -> {
                  Entity target = ed.selection();
                  target.x = decimal(x);
                  target.y = decimal(y);
                  target.width = decimal(w);
                  target.height = decimal(h);
                  target.rotationDegrees = decimal(angle);
                  for (Runnable r : updates) r.run();
                  String next = ids.get(layer.getSelectedItemPosition());
                  if (!next.equals(ed.active)) {
                    ed.layer().objects.remove(target);
                    ed.active = next;
                    ed.layer().objects.add(target);
                  }
                }));
  }
}

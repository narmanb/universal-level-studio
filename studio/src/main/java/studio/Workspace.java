package studio;

import static studio.Editor.Tool;
import static studio.Model.*;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

public final class Workspace extends Controls {
  SharedPreferences prefs;
  Library library;
  Library.Project project;
  Scene scene;
  Editor ed;
  Board board;
  Panels panels;
  LinearLayout root, top, bottom;
  FrameLayout canvas;
  TextView title;
  String status = "Saved";
  int revision;
  boolean left, right, compact, full;
  final ExecutorService io = Executors.newSingleThreadExecutor();
  final List<String> recent = new ArrayList<>();
  static final int IMPORT = 1, EXPORT = 2, TMX = 3;

  boolean flag(String name, boolean fallback) {
    return prefs.getBoolean(name, fallback);
  }

  void remember(String name, boolean value) {
    prefs.edit().putBoolean(name, value).apply();
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    prefs = getSharedPreferences("workspace", MODE_PRIVATE);
    root = box(false);
    root.setBackgroundColor(DARK);
    root.setMotionEventSplittingEnabled(false);
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    root.setOnApplyWindowInsetsListener(
        (v, in) -> {
          int a = in.getSystemWindowInsetLeft(),
              b = in.getSystemWindowInsetTop(),
              c = in.getSystemWindowInsetRight(),
              d = in.getSystemWindowInsetBottom();
          if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
            a = Math.max(a, in.getDisplayCutout().getSafeInsetLeft());
            b = Math.max(b, in.getDisplayCutout().getSafeInsetTop());
            c = Math.max(c, in.getDisplayCutout().getSafeInsetRight());
            d = Math.max(d, in.getDisplayCutout().getSafeInsetBottom());
          }
          v.setPadding(a, b, c, d);
          return in;
        });
    setContentView(root);
    root.addView(label("Universal Level Studio", MINT, 21));
    root.addView(button("Projects", false, this::projects));
    root.addView(button("Import game pack or level", false, this::pick));
    safe(
        () -> {
          library = new Library(getFilesDir().toPath().resolve("projects"));
          work(
              () -> {
                List<Pack> all = library.projects();
                if (all.isEmpty()) {
                  try (Library.Import demo = library.new Import(getAssets().open("Reedbank.zip"))) {
                    Library.Project p = demo.commit();
                    return load(p, demo.preferred);
                  }
                }
                for (Pack p : all)
                  if (p.key().equals(prefs.getString("last", ""))) {
                    Library.Project saved = library.open(p);
                    String id = prefs.getString("map", "");
                    return load(
                        saved, saved.ids().contains(id) ? id : saved.ids().iterator().next());
                  }
                return this::projects;
              });
        });
  }

  void work(Callable<Action> operation) {
    AlertDialog busy =
        new AlertDialog.Builder(this).setMessage("Working offline…").setCancelable(false).show();
    io.execute(
        () -> {
          try {
            Action next = operation.call();
            runOnUiThread(
                () -> {
                  if (!isDestroyed()) {
                    busy.dismiss();
                    safe(next);
                  }
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (!isDestroyed()) {
                    busy.dismiss();
                    error(e);
                  }
                });
          }
        });
  }

  Action load(Library.Project p, String id) throws IOException {
    Level m = p.load(id);
    return () -> open(p, m);
  }

  void open(Library.Project p, Level m) {
    revision++;
    status = "Saved";
    project = p;
    scene = new Scene(p);
    ed = new Editor(p.pack, m);
    ed.radius = prefs.getInt("radius", 0);
    ed.shape = Editor.Shape.values()[prefs.getInt("shape", 0)];
    prefs.edit().putString("last", p.pack.key()).putString("map", m.mapId).apply();
    recent.clear();
    for (String key : prefs.getString("recent/" + p.pack.packId, "").split(","))
      if (p.pack.art.containsKey(key)) recent.add(key);
    left = flag("left", false);
    right = flag("right", false);
    compact = flag("compact", false);
    full = flag("full", false);
    root.removeAllViews();
    top = box(true);
    bottom = box(false);
    canvas = new FrameLayout(this);
    board = new Board(this);
    canvas.setMotionEventSplittingEnabled(false);
    canvas.addView(board, MATCH, MATCH);
    root.addView(top, MATCH, dp(50));
    root.addView(canvas, new LinearLayout.LayoutParams(MATCH, 0, 1));
    root.addView(bottom);
    panels = new Panels(this);
    setFull();
    refresh();
    if (!p.pack.warnings.isEmpty()) message(p.pack.warnings.get(0));
  }

  void setFull() {
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController c = getWindow().getInsetsController();
      if (c != null) {
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (full) c.hide(WindowInsets.Type.systemBars());
        else c.show(WindowInsets.Type.systemBars());
      }
    } else getWindow().getDecorView().setSystemUiVisibility(full ? 5894 : 0);
    remember("full", full);
  }

  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    if (board != null) {
      board.cancel();
      if (left && right && c.screenWidthDp < 600) left = false;
      refresh();
    }
  }

  void choose(Asset a) {
    ed.choose(a);
    recent.remove(a.id);
    recent.add(0, a.id);
    if (recent.size() > 8) recent.remove(8);
    prefs.edit().putString("recent/" + project.pack.packId, String.join(",", recent)).apply();
    refresh();
  }

  void updateTitle() {
    title.setText(ed.map.name + "\nFile  ·  " + status);
  }

  void save() {
    int token = ++revision;
    Level snapshot = ed.map;
    Path file = project.path(snapshot.mapId);
    status = "Saving…";
    updateTitle();
    io.execute(
        () -> {
          try {
            Library.atomic(file, JSON.toJson(snapshot));
            runOnUiThread(
                () -> {
                  if (revision == token) {
                    status = "Saved";
                    updateTitle();
                  }
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (revision == token) {
                    status = "Save failed";
                    updateTitle();
                  }
                  error(e);
                });
          }
        });
  }

  void changed() {
    if (ed.missingRule) message("Missing transition. Neighbor kept as drawn.");
    save();
    refresh();
  }

  void edit(Runnable action) {
    ed.change(action);
    changed();
  }

  boolean covered(float x, float y) {
    return panels != null && panels.covered(x, y);
  }

  void switchPanel(boolean isLeft) {
    if (isLeft) left = !left;
    else right = !right;
    if (left && right && getResources().getConfiguration().screenWidthDp < 600) {
      left = isLeft;
      right = !isLeft;
    }
    remember("left", left);
    remember("right", right);
    refresh();
  }

  void navigation(String glyph, String text, boolean on, Action a) {
    TextView b = button(glyph, on, a);
    b.setTextSize(22);
    b.setContentDescription(text);
    top.addView(b, dp(48), dp(48));
  }

  void refresh() {
    top.removeAllViews();
    bottom.removeAllViews();
    navigation("☰", "Assets", left, () -> switchPanel(true));
    title = button("", false, this::files);
    title.setTextSize(12);
    title.setContentDescription("File and project menu");
    stretch(top, title);
    updateTitle();
    navigation(
        "↶",
        "Undo",
        false,
        () -> {
          ed.travel(false);
          changed();
        });
    navigation(
        "↷",
        "Redo",
        false,
        () -> {
          ed.travel(true);
          changed();
        });
    navigation(
        "⛶",
        "Fullscreen",
        full,
        () -> {
          full = !full;
          setFull();
          refresh();
        });
    navigation("▤", "Layers and inspector", right, () -> switchPanel(false));
    LinearLayout row = box(true);
    if (board.preview) {
      row.addView(
          button(
              "Exit preview",
              true,
              () -> {
                board.preview = false;
                refresh();
              }));
      row.addView(button("Fit", false, board::fit));
      bottom.addView(row);
    } else {
      TextView brush =
          button(ed.asset.displayName + "\n" + ed.layer().name, false, () -> switchPanel(true));
      brush.setTextSize(12);
      brush.setCompoundDrawablesWithIntrinsicBounds(panels.icon(ed.asset), null, null, null);
      stretch(row, brush);
      row.addView(button(ed.tool.name() + " ▾", true, this::tools));
      row.addView(
          button(
              "Hand",
              ed.tool == Tool.Hand,
              () -> {
                ed.tool = Tool.Hand;
                refresh();
              }));
      TextView options = button("⚙", false, this::settings);
      options.setTextSize(20);
      options.setContentDescription("Brush and canvas settings");
      row.addView(options);
      row.addView(
          button(
              compact ? "＋" : "−",
              false,
              () -> {
                compact = !compact;
                remember("compact", compact);
                refresh();
              }));
      bottom.addView(row);
      if (!compact) {
        LinearLayout more = box(true);
        more.addView(
            button(
                ed.map.autoTile ? "Auto on" : "Auto off",
                ed.map.autoTile,
                () -> edit(() -> ed.map.autoTile = !ed.map.autoTile)));
        more.addView(
            button(
                board.classic ? "Classic" : "Direct",
                false,
                () -> {
                  board.classic = !board.classic;
                  remember("classic", board.classic);
                  refresh();
                }));
        for (Tool tool :
            new Tool[] {Tool.Brush, Tool.Erase, Tool.Select, Tool.Box, Tool.Fill, Tool.Pick}) {
          more.addView(
              button(
                  tool.name(),
                  ed.tool == tool,
                  () -> {
                    ed.tool = tool;
                    refresh();
                  }));
        }
        for (String key : recent) more.addView(panels.assetButton(project.pack.art.get(key)));
        bottom.addView(strip(more));
      }
    }
    panels.update();
    board.invalidate();
  }

  void tools() {
    List<String> list = new ArrayList<>();
    for (Tool t : Tool.values()) list.add(t.name());
    menu(
        "One-finger tool",
        list,
        i -> {
          ed.tool = Tool.values()[i];
          refresh();
        });
  }

  void settings() {
    Form f = new Form();
    Spinner size = f.choice("Brush diameter", Arrays.asList("1", "3", "5", "7", "9"), ed.radius);
    Spinner shape =
        f.choice("Footprint", Arrays.asList("Square", "Circle", "Diamond"), ed.shape.ordinal());
    CheckBox grid = f.toggle("Grid", board.grid),
        snap = f.toggle("Snap sprite anchors", board.snap),
        markers = f.toggle("Triggers & collisions", board.markers);
    CheckBox classic = f.toggle("Classic · hold to paint", board.classic);
    f.body.addView(button("Fit level", false, board::fit));
    f.show(
        "Canvas",
        () -> {
          ed.radius = size.getSelectedItemPosition();
          ed.shape = Editor.Shape.values()[shape.getSelectedItemPosition()];
          board.grid = grid.isChecked();
          board.snap = snap.isChecked();
          board.markers = markers.isChecked();
          board.classic = classic.isChecked();
          prefs
              .edit()
              .putInt("radius", ed.radius)
              .putInt("shape", ed.shape.ordinal())
              .putBoolean("grid", board.grid)
              .putBoolean("snap", board.snap)
              .putBoolean("markers", board.markers)
              .putBoolean("classic", board.classic)
              .apply();
          refresh();
        });
  }

  void files() {
    List<String> items =
        new ArrayList<>(
            Arrays.asList(
                "Save now",
                "Levels",
                "New level",
                "Duplicate level",
                "Name and notes",
                "Projects",
                "Import game pack or level ZIP",
                "Export level + AI handoff",
                "Export with Tiled TMX copy",
                "Clean preview",
                "Fit level",
                "About and licenses"));
    Intent classic = new Intent().setClassName(this, "com.mirwanda.nottiled.MainActivity");
    if (getPackageName().endsWith(".classic.standalone.debug"))
      items.add("Open classic NotTiled · TMX and JSON");
    menu(
        project.pack.displayName + " · " + ed.map.name,
        items,
        i -> {
          if ((i == 1 || i == 2 || i == 3 || i == 5 || i == 6 || i == 12)
              && !status.equals("Saved")) {
            message(
                status.equals("Saving…")
                    ? "Wait for the current save to finish."
                    : "Save failed. Retry Save now or export a backup before leaving.");
            return;
          }
          switch (i) {
            case 0:
              save();
              break;
            case 1:
              levels(project);
              break;
            case 2:
              newLevel(false);
              break;
            case 3:
              newLevel(true);
              break;
            case 4:
              notes();
              break;
            case 5:
              projects();
              break;
            case 6:
              pick();
              break;
            case 7:
              export(EXPORT);
              break;
            case 8:
              confirm(
                  "Include Tiled copy?",
                  "Use the JSON sidecar for Studio terrain, schemas and anchors. The TMX is a"
                      + " compatibility view.",
                  () -> export(TMX));
              break;
            case 9:
              board.preview = true;
              refresh();
              break;
            case 10:
              board.fit();
              break;
            case 12:
              startActivity(classic);
              break;
            case 11:
              safe(
                  () ->
                      new AlertDialog.Builder(this)
                          .setTitle("Universal Level Studio")
                          .setMessage(
                              new String(
                                  Archive.read(getAssets().open("NOTICE.txt"), 100000),
                                  java.nio.charset.StandardCharsets.UTF_8))
                          .setPositiveButton("Close", null)
                          .show());
          }
        });
  }

  void notes() {
    Form f = new Form();
    EditText name = f.field("Name", ed.map.name, false),
        notes = f.field("Notes for the game developer", ed.map.notes, true);
    TextView mapId = label("Level ID  " + ed.map.mapId, MINT, 13);
    mapId.setTextIsSelectable(true);
    f.body.addView(mapId);
    f.show(
        "Level details",
        () ->
            edit(
                () -> {
                  ed.map.name = value(name);
                  ed.map.notes = value(notes);
                }));
  }

  void newLevel(boolean copy) {
    Form f = new Form();
    EditText name = f.field("Name", copy ? ed.map.name + " copy" : "", false);
    List<SizePreset> presets = project.pack.sizePresets;
    Spinner size = null;
    if (!copy && !presets.isEmpty()) {
      List<String> choices = new ArrayList<>();
      for (SizePreset preset : presets) choices.add(preset.display());
      choices.add("Custom");
      size = f.choice("Size", choices, 0);
    }
    EditText w = copy ? null : f.number("Columns", ed.map.width),
        h = copy ? null : f.number("Rows", ed.map.height);
    EditText id = f.field("Level ID (optional)", "", false);
    id.setHint("Generated automatically");
    Spinner picker = size;
    if (picker != null) {
      picker.setOnItemSelectedListener(
          new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long item) {
              boolean custom = position == presets.size();
              w.setEnabled(custom);
              h.setEnabled(custom);
              if (!custom) {
                SizePreset preset = presets.get(position);
                w.setText(Integer.toString(preset.width));
                h.setText(Integer.toString(preset.height));
              }
            }

            public void onNothingSelected(AdapterView<?> parent) {}
          });
    }
    f.show(
        copy ? "Duplicate level" : "New level",
        () -> {
          String key = value(id).trim(), title = value(name).trim();
          check(Model.label(title), "Enter a level name");
          Library.Project target = project;
          if (!key.isEmpty()) check(!Files.exists(target.path(key)), "Map already exists: " + key);
          Level source = copy ? ed.map : null;
          int position = picker == null ? presets.size() : picker.getSelectedItemPosition();
          SizePreset preset =
              position >= 0 && position < presets.size() ? presets.get(position) : null;
          int width = copy ? source.width : preset == null ? integer(w) : preset.width;
          int height = copy ? source.height : preset == null ? integer(h) : preset.height;
          Level.dimensions(width, height);
          work(
              () -> {
                String mapId = key.isEmpty() ? target.newMapId() : key;
                Level map;
                if (copy) {
                  map = JSON.fromJson(JSON.toJson(source), Level.class);
                  map.name = title;
                  target.addCopy(map, mapId);
                } else {
                  map = Level.blank(target.pack, mapId, title, width, height);
                  target.add(map);
                }
                return () -> open(target, map);
              });
        });
  }

  void projects() {
    work(
        () -> {
          List<Pack> packs = library.projects();
          List<String> options = new ArrayList<>();
          options.add("Import game pack or level ZIP");
          for (Pack p : packs) options.add(p.displayName + " · " + p.key());
          return () ->
              menu(
                  "Projects",
                  options,
                  i -> {
                    if (i == 0) pick();
                    else
                      work(
                          () -> {
                            Library.Project p = library.open(packs.get(i - 1));
                            return () -> levels(p);
                          });
                  });
        });
  }

  void levels(Library.Project p) {
    work(
        () -> {
          List<String> keys = new ArrayList<>(p.ids());
          List<String> options = new ArrayList<>();
          for (String key : keys) {
            try {
              Level map = p.load(key);
              String shortId = key.length() > 12 ? key.substring(0, 8) : key;
              options.add(map.name + " · " + map.width + " × " + map.height + " · " + shortId);
            } catch (IOException | IllegalArgumentException e) {
              options.add(key);
            }
          }
          return () ->
              menu(
                  p.pack.displayName + " · levels", options, i -> work(() -> load(p, keys.get(i))));
        });
  }

  void pick() {
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*"),
        IMPORT);
  }

  void export(int code) {
    safe(
        () -> {
          ed.map.validate(project.pack, project.ids());
          prefs.edit().putString("export", project.pack.key() + "/" + ed.map.mapId).apply();
          startActivityForResult(
              new Intent(Intent.ACTION_CREATE_DOCUMENT)
                  .addCategory(Intent.CATEGORY_OPENABLE)
                  .setType("application/zip")
                  .putExtra(Intent.EXTRA_TITLE, ed.map.mapId + ".level.zip"),
              code);
        });
  }

  void imported(Library.Import request) {
    String details =
        request.project.pack.key()
            + "\n"
            + request.changes
            + "\n"
            + String.join("\n", request.project.pack.warnings);
    new AlertDialog.Builder(this)
        .setTitle("Import " + request.project.pack.displayName + "?")
        .setMessage(details)
        .setOnCancelListener(d -> safe(request::close))
        .setNegativeButton("Cancel", (d, i) -> safe(request::close))
        .setPositiveButton(
            "Import",
            (d, i) ->
                work(
                    () -> {
                      try (Library.Import close = request) {
                        return load(request.commit(), request.preferred);
                      }
                    }))
        .show();
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    if (code == IMPORT)
      work(
          () -> {
            Library.Import request =
                library.new Import(getContentResolver().openInputStream(data.getData()));
            return () -> imported(request);
          });
    else if (code == EXPORT || code == TMX)
      work(
          () -> {
            String key = prefs.getString("export", "");
            check(
                project != null && key.equals(project.pack.key() + "/" + ed.map.mapId),
                "Reopen the intended level and retry export");
            Path file = Files.createTempFile(getCacheDir().toPath(), "export", ".zip");
            try {
              Export.write(Files.newOutputStream(file), project, ed.map, code == TMX);
              check(Files.size(file) <= Archive.TOTAL, "Package too large");
              try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                Files.copy(file, out);
              }
            } finally {
              Files.deleteIfExists(file);
            }
            return () -> message("Level and AI handoff exported");
          });
  }

  @Override
  protected void onPause() {
    if (board != null) board.cancel();
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    io.shutdown();
    super.onDestroy();
  }

  @Override
  public void onBackPressed() {
    if (board != null && board.preview) {
      board.preview = false;
      refresh();
    } else if (right) switchPanel(false);
    else if (left) switchPanel(true);
    else if (full) {
      full = false;
      setFull();
      refresh();
    } else if ("Save failed".equals(status)) {
      confirm(
          "Leave without saving?",
          "Your last edits could not be written. Cancel to export a backup or retry.",
          this::finish);
    } else super.onBackPressed();
  }
}

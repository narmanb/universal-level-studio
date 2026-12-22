package studio;

import static org.junit.Assert.*;
import static studio.Model.*;

import android.graphics.*;
import android.os.Looper;
import android.view.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h780dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WorkspaceTest {
  Workspace ui;
  Board board;
  Editor ed;
  ActivityController<Workspace> controller;

  void drain() throws Exception {
    ui.io.submit(() -> {}).get(15, TimeUnit.SECONDS);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
  }

  @Before
  public void start() throws Exception {
    controller = Robolectric.buildActivity(Workspace.class).setup();
    ui = controller.get();
    drain();
    board = ui.board;
    ed = ui.ed;
    assertNotNull(board);
    assertEquals("landing", ed.map.mapId);
    layout(360, 780, "closed");
  }

  @After
  public void stop() {
    controller.pause().stop().destroy();
  }

  void layout(int w, int h, String name) throws Exception {
    ui.root.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    ui.root.layout(0, 0, w, h);
    assertTrue(ui.title.getWidth() >= 48);
    assertTrue(board.getHeight() >= 160);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    ui.root.draw(new Canvas(b));
    Files.createDirectories(Paths.get("build/screens"));
    Files.write(Paths.get("build/screens/" + name + ".png"), Scene.png(b));
  }

  void event(long t, int action, float x, float y) {
    MotionEvent e = MotionEvent.obtain(0, t, action, x, y, 0);
    board.onTouchEvent(e);
    e.recycle();
  }

  @Test
  public void panelsAndGestures() throws Exception {
    ui.choose(ed.pack.art.get("water"));
    float scale = board.zoom;
    ui.switchPanel(true);
    layout(360, 780, "assets");
    assertEquals(scale, board.zoom, 0);
    int y = 3;
    float start = board.ox + 12.5f * 16 * scale,
        end = board.ox + 16.5f * 16 * scale,
        top = board.oy + (y + .5f) * 16 * scale;
    assertFalse(ui.covered(start, top));
    String before = JSON.toJson(ed.map);
    event(0, 0, start, top);
    event(50, 2, end, top);
    event(55, 1, end, top);
    assertNotEquals(before, JSON.toJson(ed.map));
    for (int x = 12; x <= 16; x++) assertEquals("water", ed.layer().tiles[y * 18 + x]);
    ed.travel(false);
    assertEquals(before, JSON.toJson(ed.map));
    event(0, 0, start, top);
    MotionEvent.PointerProperties[] props = {
      new MotionEvent.PointerProperties(), new MotionEvent.PointerProperties()
    };
    props[1].id = 1;
    MotionEvent.PointerCoords[] points = {
      new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()
    };
    points[0].x = start;
    points[0].y = top;
    points[1].x = end;
    points[1].y = top;
    MotionEvent multi = MotionEvent.obtain(0, 10, 261, 2, props, points, 0, 0, 1, 1, 0, 0, 0, 0);
    board.onTouchEvent(multi);
    multi.recycle();
    event(40, 1, end, top);
    assertEquals(before, JSON.toJson(ed.map));
    board.classic = true;
    event(0, 0, start, top);
    event(10, 2, end, top);
    event(15, 1, end, top);
    assertEquals(before, JSON.toJson(ed.map));
    assertNotEquals(start, board.ox + 12.5f * 16 * scale, 0);
    board.fit();
    event(0, 0, start, top);
    event(650, 2, end, top);
    event(700, 1, end, top);
    assertNotEquals(before, JSON.toJson(ed.map));
    drain();
    assertEquals(JSON.toJson(ed.map), JSON.toJson(ui.project.load("landing")));
    ui.switchPanel(false);
    layout(360, 780, "layers");
    assertFalse(ui.left);
    String after = JSON.toJson(ed.map);
    RuntimeEnvironment.setQualifiers("w800dp-h360dp-land-mdpi");
    ui.onConfigurationChanged(ui.getResources().getConfiguration());
    ui.switchPanel(true);
    layout(800, 360, "both");
    assertTrue(ui.panels.left.isShown());
    assertTrue(ui.panels.right.isShown());
    assertEquals(after, JSON.toJson(ed.map));
    ui.full = true;
    ui.setFull();
    ui.full = false;
    ui.setFull();
    assertEquals(after, JSON.toJson(ed.map));
  }

  @Test
  public void restartRecoversLastSavedEdit() throws Exception {
    ui.choose(ed.pack.art.get("slime"));
    ui.edit(() -> ed.place(14, 98));
    String saved = JSON.toJson(ed.map);
    drain();
    controller.pause().stop().destroy();
    controller = Robolectric.buildActivity(Workspace.class).setup();
    ui = controller.get();
    drain();
    assertEquals(saved, JSON.toJson(ui.ed.map));
    assertEquals("Saved", ui.status);
  }

  @Test
  public void selectionAndShapes() throws Exception {
    ui.choose(ed.pack.art.get("water"));
    ed.tool = Editor.Tool.Box;
    String before = JSON.toJson(ed.map);
    float x = board.ox + 25 * board.zoom,
        y = board.oy + 25 * board.zoom,
        u = x + 50 * board.zoom,
        v = y + 60 * board.zoom;
    event(0, 0, x, y);
    event(12, 2, u, v);
    assertEquals(before, JSON.toJson(ed.map));
    event(25, 1, u, v);
    assertNotEquals(before, JSON.toJson(ed.map));
    ui.choose(ed.pack.art.get("chest"));
    event(0, 0, x, y);
    event(10, 1, x, y);
    Entity chest = ed.selection();
    assertNotNull(chest);
    assertEquals(24, chest.x, 0);
    assertEquals(32, chest.y, 0);
    ed.tool = Editor.Tool.Select;
    board.snap = false;
    String ground = JSON.toJson(ed.map.layers.get(0));
    event(0, 0, x, y);
    event(12, 2, u, v);
    event(25, 1, u, v);
    assertEquals(74, ed.selection().x, .01);
    assertEquals(ground, JSON.toJson(ed.map.layers.get(0)));
    ui.switchPanel(false);
    layout(360, 780, "inspect");
    ui.panels.entityForm();
    drain();
    assertEquals(JSON.toJson(ed.map), JSON.toJson(ui.project.load("landing")));
  }
}

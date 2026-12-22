package studio;

import static studio.Editor.Tool;
import static studio.Model.*;

import android.graphics.*;
import android.view.*;

/**
 * Overlay siblings intercept their own pointers. A second pointer always cancels a provisional
 * edit.
 */
final class Board extends View {
  final Workspace ui;
  final Scene scene;
  final Editor ed;
  final int w, h;
  float zoom, ox, oy;
  boolean preview, grid, snap, classic, markers;
  private boolean tileMove, down, navigating, pan, editing, shape, moving, placed;
  private float startX, startY, lastX, lastY, span, grabX, grabY;
  private int x0, y0, x1, y1;
  private long start;
  private final int slop;

  Board(Workspace ui) {
    super(ui);
    this.ui = ui;
    ed = ui.ed;
    scene = ui.scene;
    w = scene.pack.tileWidth;
    h = scene.pack.tileHeight;
    slop = ViewConfiguration.get(ui).getScaledTouchSlop();
    grid = ui.flag("grid", false);
    snap = ui.flag("snap", true);
    classic = ui.flag("classic", false);
    markers = ui.flag("markers", true);
    setBackgroundColor(0xff101922);
    setContentDescription("Level canvas");
  }

  void fit() {
    float width = ed.map.width * w, height = ed.map.height * h;
    zoom = .92f * Math.min(getWidth() / width, getHeight() / height);
    ox = (getWidth() - width * zoom) / 2;
    oy = (getHeight() - height * zoom) / 2;
    invalidate();
  }

  protected void onSizeChanged(int width, int height, int oldW, int oldH) {
    cancel();
    if (zoom == 0) fit();
    else {
      ox += (width - oldW) / 2f;
      oy += (height - oldH) / 2f;
    }
  }

  protected void onDraw(Canvas c) {
    super.onDraw(c);
    if (zoom <= 0) return;
    c.save();
    c.translate(ox, oy);
    c.scale(zoom, zoom);
    float mw = w * ed.map.width, mh = h * ed.map.height;
    scene.paint.setStyle(Paint.Style.FILL);
    scene.paint.setColor(0xff263647);
    c.drawRect(0, 0, mw, mh, scene.paint);
    scene.render(
        c, ed.map, !preview && markers, !preview && grid, preview ? null : ed.selected, zoom);
    if (!preview) scene.outline(c, 0, 0, mw, mh, 1 / zoom, 0xff7291a4);
    if (!preview && ed.tool == Tool.Select && ed.selectedTile() != null) {
      int cell = tileMove ? y1 * ed.map.width + x1 : ed.tileSelection;
      scene.outline(
          c, cell % ed.map.width * w, cell / ed.map.width * h, w, h, 3 / zoom, 0xffffce66);
    }
    if (shape) {
      scene.paint.setColor(0x77ffce66);
      scene.paint.setStyle(Paint.Style.FILL);
      if (ed.tool == Tool.Box)
        c.drawRect(
            Math.min(x0, x1) * w,
            Math.min(y0, y1) * h,
            (Math.max(x0, x1) + 1) * w,
            (Math.max(y0, y1) + 1) * h,
            scene.paint);
      else
        Editor.draw(
            ed.tool,
            x0,
            y0,
            x1,
            y1,
            (x, y) -> c.drawRect(x * w, y * h, (x + 1) * w, (y + 1) * h, scene.paint));
    }
    c.restore();
  }

  void cancel() {
    ed.cancel();
    tileMove = editing = shape = moving = placed = down = navigating = pan = false;
    invalidate();
  }

  private float worldX(float x) {
    return (x - ox) / zoom;
  }

  private float worldY(float y) {
    return (y - oy) / zoom;
  }

  private float anchor(float v, int unit, float origin) {
    return snap ? (float) (Math.floor(v / unit) + origin) * unit : v;
  }

  private void begin(float sx, float sy) {
    float x = worldX(sx), y = worldY(sy);
    x0 = x1 = (int) Math.floor(x / w);
    y0 = y1 = (int) Math.floor(y / h);
    if (!ed.inside(x0, y0)) return;
    if (ed.tool == Tool.Pick || ed.tool == Tool.Select) {
      Entity e = ed.hit(x, y, markers);
      if (ed.tool == Tool.Pick) {
        Asset a =
            scene.pack.art.get(
                e != null
                    ? e.assetId
                    : ed.layer().tile() ? ed.layer().tiles[y0 * ed.map.width + x0] : null);
        if (a != null) ui.choose(a);
        return;
      }
      ed.selected = e == null ? null : e.instanceId;
      if (ed.layer().tile() && ed.layer().visible) {
        ed.selectedLayer = ed.active;
        ed.tileSelection = y0 * ed.map.width + x0;
        tileMove = ed.selectedTile() != null && !ed.layer().locked;
      }
      if (e != null && !ed.layer().locked) {
        grabX = e.x - x;
        grabY = e.y - y;
        moving = true;
      }
      invalidate();
      return;
    }
    if (ed.tool == Tool.Stamp && !ed.asset.tile()) {
      ed.begin();
      editing = placed = true;
      ed.place(anchor(x, w, ed.asset.originX), anchor(y, h, ed.asset.originY));
    } else {
      ed.startTiles();
      editing = true;
      if (ed.tool == Tool.Box || ed.tool == Tool.Line || ed.tool == Tool.Ellipse) shape = true;
      else if (ed.tool == Tool.Fill) ed.fill(x0, y0);
      else ed.dab(x0, y0);
    }
    invalidate();
  }

  private void drag(float sx, float sy) {
    float x = worldX(sx), y = worldY(sy);
    int u = (int) Math.floor(x / w), v = (int) Math.floor(y / h);
    if (!ed.inside(u, v)) return;
    if (tileMove) {
      x1 = u;
      y1 = v;
    } else if (moving || placed) {
      if (!editing) {
        if (Math.hypot(sx - startX, sy - startY) < slop) return;
        ed.begin();
        editing = true;
      }
      Entity e = ed.selection();
      Asset a = scene.pack.art.get(e.assetId);
      if (moving) {
        e.x = x + grabX;
        e.y = y + grabY;
        if (snap) {
          e.x = (Math.round(e.x / w - a.originX) + a.originX) * w;
          e.y = (Math.round(e.y / h - a.originY) + a.originY) * h;
        }
      } else {
        e.x = anchor(x, w, a.originX);
        e.y = anchor(y, h, a.originY);
      }
    } else if (editing && (u != x1 || v != y1)) {
      if (ed.tool == Tool.Brush || ed.tool == Tool.Erase)
        Editor.draw(Tool.Line, x1, y1, u, v, ed::dab);
      x1 = u;
      y1 = v;
    }
    invalidate();
  }

  private void navigate(MotionEvent e) {
    float x = (e.getX(0) + e.getX(1)) / 2, y = (e.getY(0) + e.getY(1)) / 2;
    float dist = Math.max(1, (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)));
    if (navigating && span > 0 && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
      float next = Math.min(96, Math.max(.0001f, zoom * dist / span));
      ox = x - (lastX - ox) * next / zoom;
      oy = y - (lastY - oy) * next / zoom;
      zoom = next;
    } else cancel();
    navigating = true;
    lastX = x;
    lastY = y;
    span = dist;
    invalidate();
  }

  public boolean onTouchEvent(MotionEvent e) {
    try {
      int action = e.getActionMasked();
      if (action == MotionEvent.ACTION_CANCEL) {
        cancel();
        return true;
      }
      if (e.getPointerCount() > 1) {
        navigate(e);
        if (action == MotionEvent.ACTION_POINTER_UP) span = 0;
        return true;
      }
      float x = e.getX(), y = e.getY();
      if (action == MotionEvent.ACTION_DOWN) {
        cancel();
        down = true;
        startX = lastX = x;
        startY = lastY = y;
        start = e.getEventTime();
        pan = ed.tool == Tool.Hand || preview;
        if (!pan && !classic) begin(x, y);
        return true;
      }
      if (!down || navigating) return true;
      if (ui.covered(x, y)) {
        cancel();
        return true;
      }
      if (classic && !pan && !editing && !moving && !tileMove && ed.tool != Tool.Pick) {
        if (e.getEventTime() - start >= ViewConfiguration.getLongPressTimeout())
          begin(startX, startY);
        else if (Math.hypot(x - startX, y - startY) > slop) pan = true;
        else if (action == MotionEvent.ACTION_UP) begin(startX, startY);
      } else if (classic && ed.tool == Tool.Pick && action == MotionEvent.ACTION_UP)
        begin(startX, startY);
      if (pan) {
        ox += x - lastX;
        oy += y - lastY;
        invalidate();
      } else if (editing || moving || tileMove) drag(x, y);
      lastX = x;
      lastY = y;
      if (action == MotionEvent.ACTION_UP) {
        if (tileMove && (x1 != x0 || y1 != y0)) {
          ed.begin();
          editing = true;
          ed.moveTile(y1 * ed.map.width + x1);
        }
        if (shape) Editor.draw(ed.tool, x0, y0, x1, y1, ed::dab);
        if (editing) {
          ed.commit();
          ui.changed();
        } else if (ed.tool == Tool.Select) ui.refresh();
        cancel();
      }
    } catch (RuntimeException ex) {
      cancel();
      ui.error(ex);
    }
    return true;
  }
}

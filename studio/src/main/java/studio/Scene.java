package studio;

import static studio.Model.*;

import android.graphics.*;
import java.io.*;

final class Scene {
  final Library.Project project;
  final Pack pack;
  final Paint paint = new Paint();
  final Rect src = new Rect();
  final RectF dst = new RectF();

  Scene(Library.Project project) {
    this.project = project;
    pack = project.pack;
  }

  void asset(Canvas canvas, Asset a, float x, float y, float w, float h, int alpha) {
    dst.set(x, y, x + w, y + h);
    paint.setStyle(Paint.Style.FILL);
    if (a.marker()) {
      paint.setColor(a.kind.equals("collision") ? 0xffff785c : 0xffd28aff);
      paint.setAlpha(alpha / 2);
      canvas.drawRect(dst, paint);
      paint.setStyle(Paint.Style.STROKE);
      paint.setAlpha(alpha);
      paint.setStrokeWidth(1);
      canvas.drawRect(dst, paint);
    } else {
      int[] f = a.frame;
      src.set(f[0], f[1], f[0] + f[2], f[1] + f[3]);
      paint.setAlpha(alpha);
      paint.setFilterBitmap(false);
      canvas.drawBitmap(project.images.get(a.image), src, dst, paint);
    }
  }

  void outline(Canvas c, float x, float y, float w, float h, float stroke, int color) {
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(stroke);
    paint.setColor(color);
    c.drawRect(x, y, x + w, y + h, paint);
  }

  void render(Canvas canvas, Level m, boolean markers, boolean grid, String selected, float scale) {
    int w = pack.tileWidth, h = pack.tileHeight;
    Rect clip = canvas.getClipBounds();
    int left = Math.max(0, clip.left / w), top = Math.max(0, clip.top / h);
    int right = Math.min(m.width, clip.right / w + 1),
        bottom = Math.min(m.height, clip.bottom / h + 1);
    for (Layer l : m.layers)
      if (l.visible) {
        int alpha = Math.round(l.opacity * 255);
        if (l.tile()) {
          for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) {
              String key = l.tiles[y * m.width + x];
              if (key != null) asset(canvas, pack.art.get(key), x * w, y * h, w, h, alpha);
            }
        } else
          for (Entity e : l.objects) {
            Asset a = pack.art.get(e.assetId);
            if (a.marker() && !markers) continue;
            canvas.save();
            canvas.translate(e.x, e.y);
            canvas.rotate(e.rotationDegrees);
            float x = -a.originX * e.width, y = -a.originY * e.height;
            asset(canvas, a, x, y, e.width, e.height, alpha);
            if (e.instanceId.equals(selected))
              outline(canvas, x, y, e.width, e.height, 3 / scale, 0xffffd67b);
            canvas.restore();
          }
      }
    if (grid && Math.min(w, h) * scale >= 9) {
      paint.setColor(0x50092334);
      paint.setStrokeWidth(1 / scale);
      for (int x = left; x <= right; x++) canvas.drawLine(x * w, 0, x * w, m.height * h, paint);
      for (int y = top; y <= bottom; y++) canvas.drawLine(0, y * h, m.width * w, y * h, paint);
    }
  }

  static byte[] png(Bitmap b) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    check(b.compress(Bitmap.CompressFormat.PNG, 100, out), "PNG encoding failed");
    b.recycle();
    return out.toByteArray();
  }

  byte[] preview(Level m) throws IOException {
    int w = m.width * pack.tileWidth, h = m.height * pack.tileHeight;
    float scale = Math.min(1, 2048f / Math.max(w, h));
    Bitmap image =
        Bitmap.createBitmap(
            Math.max(1, Math.round(w * scale)),
            Math.max(1, Math.round(h * scale)),
            Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(image);
    c.scale(scale, scale);
    render(c, m, false, false, null, scale);
    return png(image);
  }
}

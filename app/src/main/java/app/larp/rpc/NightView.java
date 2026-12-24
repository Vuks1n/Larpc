package app.larp.rpc;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;

/** Pixel-aligned animation, drawn over a static fallback. See art/night.cjs. */
final class NightView extends View {
  static final int FRAMES = 72, INTERVAL = 80;
  private static final int WIDTH = 336, HEIGHT = 116, TILE_W = 88, TILE_H = 80, COLUMNS = 9;
  private final Bitmap sky, atlas;
  private final Rect canvasBounds = new Rect(0, 0, WIDTH, HEIGHT);
  private final Rect tile = new Rect(228, 24, 228 + TILE_W, 24 + TILE_H);
  private final Rect source = new Rect(), visible = new Rect();
  private final Paint pixel = new Paint();
  private final Path corners = new Path();
  private final int radius;
  private final long epoch = SystemClock.uptimeMillis();
  private final Runnable tick = this::invalidate;
  private final ViewTreeObserver.OnScrollChangedListener scroll = this::invalidate;

  NightView(Ui ui) {
    super(ui);
    radius = ui.dp(22);
    pixel.setFilterBitmap(false);
    sky = ui.bitmap("night");
    atlas = ui.prefs.getBoolean("cat", true) ? ui.bitmap("cat") : null;
  }

  @Override
  protected void onMeasure(int ws, int hs) {
    int w = MeasureSpec.getSize(ws);
    setMeasuredDimension(w, w * HEIGHT / WIDTH);
  }

  @Override
  protected void onSizeChanged(int x, int y, int oldX, int oldY) {
    corners.reset();
    corners.addRoundRect(0, 0, x, y + radius, radius, radius, Path.Direction.CW);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    if (atlas != null) getViewTreeObserver().addOnScrollChangedListener(scroll);
  }

  @Override
  protected void onDetachedFromWindow() {
    removeCallbacks(tick);
    getViewTreeObserver().removeOnScrollChangedListener(scroll);
    super.onDetachedFromWindow();
  }

  @Override
  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (focused) invalidate();
    else removeCallbacks(tick);
  }

  @Override
  public void onVisibilityAggregated(boolean shown) {
    super.onVisibilityAggregated(shown);
    if (shown) invalidate();
    else removeCallbacks(tick);
  }

  @Override
  protected void onDraw(Canvas c) {
    removeCallbacks(tick);
    long elapsed = SystemClock.uptimeMillis() - epoch;
    boolean motion = atlas != null && ValueAnimator.areAnimatorsEnabled();
    drawFrame(c, motion ? (int) ((elapsed / INTERVAL) % FRAMES) : 0);
    if (motion
        && hasWindowFocus()
        && isShown()
        && getWindowVisibility() == VISIBLE
        && getLocalVisibleRect(visible)) {
      postDelayed(tick, INTERVAL - elapsed % INTERVAL);
    }
  }

  void drawFrame(Canvas c, int frame) {
    c.save();
    c.clipPath(corners);
    c.scale(getWidth() / (float) WIDTH, getHeight() / (float) HEIGHT);
    c.drawBitmap(sky, null, canvasBounds, pixel);
    if (atlas != null && frame != 0) {
      int x = frame % COLUMNS * TILE_W, y = frame / COLUMNS * TILE_H;
      source.set(x, y, x + TILE_W, y + TILE_H);
      c.drawBitmap(atlas, source, tile, pixel);
    }
    c.restore();
  }
}

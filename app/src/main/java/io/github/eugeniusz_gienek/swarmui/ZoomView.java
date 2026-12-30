package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;
import android.widget.OverScroller;

/** A picture to look at closely: pinch, double tap, push around, and swipe to the next one. */
@SuppressLint("AppCompatCustomView")
final class ZoomView extends ImageView {
    interface Moves {
        void tapped();

        /** way is 1 for the next one and -1 for the one before. False if there's none. */
        boolean turn(int way);

        void down();
    }

    private static final float MOST = 12;
    private final Matrix matrix = new Matrix();
    private final RectF fit = new RectF();
    private final OverScroller scroller;
    private float zoom = 1, x, y;
    private boolean pinched, fills;
    private Moves moves;
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;

    ZoomView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        scroller = new OverScroller(c);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                pinched = true;
                zoom(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                scroller.forceFinished(true);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                performClick();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float from = zoom, to = zoom > 1.05f ? 1 : fills ? 2 : Math.max(2.5f, real());
                animate(from, to, e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent first, MotionEvent now, float dx, float dy) {
                if (zoom <= 1.01f && !fills) return false;
                x -= dx;
                y -= dy;
                put();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent first, MotionEvent now, float vx, float vy) {
                if (pinched) return false;
                if (zoom > 1.01f || fills) {
                    int wide = Math.max(0, Math.round(fit.width() * zoom - getWidth()) / 2 + 1), high = Math.max(0, Math.round(fit.height() * zoom - getHeight()) / 2 + 1);
                    scroller.fling(Math.round(x), Math.round(y), Math.round(vx), Math.round(vy), -wide, wide, -high, high);
                    postInvalidateOnAnimation();
                    return true;
                }
                if (moves == null || first == null) return false;
                if (Math.abs(vx) > Math.abs(vy) * 1.3f) return moves.turn(vx < 0 ? 1 : -1);
                if (vy > 1500 && vy > Math.abs(vx) * 2) moves.down();
                return true;
            }
        });
    }

    /** There's no black next to the picture, it always covers everything. */
    void fill() {
        fills = true;
    }

    void moves(Moves moves) {
        this.moves = moves;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (moves != null) moves.tapped();
        return true;
    }

    /** How far it is until one pixel of the picture is one on the screen. */
    private float real() {
        Drawable picture = getDrawable();
        return picture == null || fit.width() <= 0 ? 1 : Math.min(MOST, picture.getIntrinsicWidth() / fit.width());
    }

    private void animate(float from, float to, float atX, float atY) {
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(from, to);
        animator.setDuration(180);
        animator.addUpdateListener(a -> zoom((float) a.getAnimatedValue(), atX, atY));
        animator.start();
    }

    private void zoom(float to, float atX, float atY) {
        float now = Math.max(1, Math.min(MOST, to)), by = now / zoom;
        // What's under the fingers stays there
        float middleX = atX - getWidth() / 2f, middleY = atY - getHeight() / 2f;
        x = middleX - (middleX - x) * by;
        y = middleY - (middleY - y) * by;
        zoom = now;
        put();
    }

    private void put() {
        float wide = Math.max(0, (fit.width() * zoom - getWidth()) / 2), high = Math.max(0, (fit.height() * zoom - getHeight()) / 2);
        x = Math.max(-wide, Math.min(wide, x));
        y = Math.max(-high, Math.min(high, y));
        Drawable picture = getDrawable();
        if (picture == null || picture.getIntrinsicWidth() <= 0) return;
        matrix.reset();
        float scale = fit.width() / picture.getIntrinsicWidth() * zoom;
        matrix.postScale(scale, scale);
        matrix.postTranslate((getWidth() - picture.getIntrinsicWidth() * scale) / 2 + x, (getHeight() - picture.getIntrinsicHeight() * scale) / 2 + y);
        setImageMatrix(matrix);
    }

    void fresh() {
        zoom = 1;
        x = y = 0;
        measureFit();
    }

    private void measureFit() {
        Drawable picture = getDrawable();
        if (picture == null || getWidth() == 0 || picture.getIntrinsicWidth() <= 0) return;
        float wide = (float) getWidth() / picture.getIntrinsicWidth(), high = (float) getHeight() / picture.getIntrinsicHeight(), scale = fills ? Math.max(wide, high) : Math.min(wide, high);
        fit.set(0, 0, picture.getIntrinsicWidth() * scale, picture.getIntrinsicHeight() * scale);
        put();
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        if (gestures != null) measureFit();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        measureFit();
    }

    @Override
    public void computeScroll() {
        if (!scroller.computeScrollOffset()) return;
        x = scroller.getCurrX();
        y = scroller.getCurrY();
        put();
        postInvalidateOnAnimation();
    }

    @SuppressLint("ClickableViewAccessibility") // The gesture detector calls performClick
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) pinched = false;
        pinch.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }

    private Drawable nothing;

    @Override
    protected void onDraw(android.graphics.Canvas canvas) {
        Drawable now = getDrawable();
        android.graphics.Bitmap bitmap = now instanceof android.graphics.drawable.BitmapDrawable ? ((android.graphics.drawable.BitmapDrawable) now).getBitmap() : null;
        if (bitmap != null && bitmap.hasAlpha()) {
            // Black would look like a part of the picture
            if (nothing == null) nothing = Ui.checked(getContext());
            RectF where = new RectF(0, 0, now.getIntrinsicWidth(), now.getIntrinsicHeight());
            getImageMatrix().mapRect(where);
            nothing.setBounds(Math.round(where.left), Math.round(where.top), Math.round(where.right), Math.round(where.bottom));
            nothing.draw(canvas);
        }
        super.onDraw(canvas);
    }
}

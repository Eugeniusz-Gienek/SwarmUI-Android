package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.OverScroller;

/**
 * A field for a long text, on a page that scrolls itself. Android gives every swipe to the page then, and the text hardly moves. Here the text gets it
 * as long as there's more of it in that direction, otherwise the page. It also goes on for a while after a quick swipe, and a bar at
 * the edge shows that there's more.
 */
@SuppressLint({"ViewConstructor", "AppCompatCustomView"})
final class LongInput extends EditText {
    private enum Whose { OPEN, TEXT, PAGE }

    private final OverScroller fling;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop, slowest, fastest;
    private VelocityTracker speed;
    private Whose whose = Whose.PAGE;
    private float fromX, fromY;

    LongInput(Context c) {
        super(c);
        fling = new OverScroller(c);
        ViewConfiguration usual = ViewConfiguration.get(c);
        slop = usual.getScaledTouchSlop();
        slowest = usual.getScaledMinimumFlingVelocity();
        fastest = usual.getScaledMaximumFlingVelocity();
        paint.setColor(c.getColor(R.color.faint));
        paint.setAlpha(150);
    }

    private boolean more() {
        return canScrollVertically(1) || canScrollVertically(-1);
    }

    private void forget() {
        if (speed != null) speed.recycle();
        speed = null;
    }

    @SuppressLint("ClickableViewAccessibility") // A tap is still handled by Android itself
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int what = event.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            fling.forceFinished(true);
            fromX = event.getX();
            fromY = event.getY();
            whose = isEnabled() && more() ? Whose.OPEN : Whose.PAGE;
            forget();
            if (whose == Whose.OPEN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                speed = VelocityTracker.obtain();
            }
        }
        if (speed != null) speed.addMovement(event);
        if (what == MotionEvent.ACTION_MOVE && whose == Whose.OPEN) decide(event);
        if (what == MotionEvent.ACTION_UP && whose == Whose.TEXT) {
            speed.computeCurrentVelocity(1000, fastest);
            float by = speed.getYVelocity(event.getPointerId(0));
            forget();
            whose = Whose.PAGE;
            // For Android that was no tap: the keyboard stays where it is, and so does the cursor
            MotionEvent nothing = MotionEvent.obtain(event);
            nothing.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(nothing);
            nothing.recycle();
            if (Math.abs(by) > slowest) {
                fling.fling(getScrollX(), getScrollY(), 0, Math.round(-by), 0, 0, 0, most());
                postInvalidateOnAnimation();
            }
            return true;
        }
        if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) forget();
        return super.onTouchEvent(event);
    }

    private void decide(MotionEvent event) {
        float x = event.getX() - fromX, y = event.getY() - fromY;
        if (Math.abs(y) <= slop && Math.abs(x) <= slop) return;
        // Whoever has pressed for long is selecting something, and sideways it's the cursor that moves
        if (event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout() || Math.abs(x) > Math.abs(y)) {
            whose = Whose.PAGE;
            return;
        }
        if (canScrollVertically(y < 0 ? 1 : -1)) {
            whose = Whose.TEXT;
        } else {
            whose = Whose.PAGE;
            getParent().requestDisallowInterceptTouchEvent(false);
        }
    }

    private int most() {
        return Math.max(0, computeVerticalScrollRange() - computeVerticalScrollExtent());
    }

    @Override
    public void computeScroll() {
        super.computeScroll();
        if (!fling.computeScrollOffset()) return;
        scrollTo(getScrollX(), Math.min(most(), fling.getCurrY()));
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int all = computeVerticalScrollRange(), seen = computeVerticalScrollExtent();
        if (all <= seen || seen <= 0) return;
        float wide = Ui.dp(getContext(), 3), room = getHeight() - 2f * wide, tall = Math.max(Ui.dp(getContext(), 24), room * seen / all);
        float right = getScrollX() + getWidth() - wide, top = getScrollY() + wide + (room - tall) * getScrollY() / (all - seen);
        canvas.drawRoundRect(right - wide, top, right, top + tall, wide, wide, paint);
    }
}

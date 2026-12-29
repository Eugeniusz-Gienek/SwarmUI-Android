package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.SeekBar;

import java.util.function.Consumer;

/**
 * Only moves when its knob is taken and pulled sideways. Scrolling over it or touching the line changes nothing, because on a page
 * full of sliders that happens all the time.
 */
final class Slider extends SeekBar {
    private final Consumer<Integer> moved;
    private final Runnable done;
    private final int slop;
    private float fromX, fromY;
    private int start;
    private boolean pulling;

    Slider(Context c, Consumer<Integer> moved, Runnable done) {
        super(c);
        this.moved = moved;
        this.done = done;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    private int line() {
        return Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
    }

    /** Where the knob is, from the left edge. */
    float knob() {
        return getPaddingLeft() + (float) line() * getProgress() / getMax();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.abs(event.getX() - knob()) > Ui.dp(getContext(), 28)) return false;
                fromX = event.getX();
                fromY = event.getY();
                start = getProgress();
                pulling = false;
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                float far = event.getX() - fromX;
                if (!pulling) {
                    if (Math.abs(far) < slop || Math.abs(far) < Math.abs(event.getY() - fromY)) return true;
                    pulling = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // It starts from here, so the knob doesn't jump
                    fromX = event.getX();
                    return true;
                }
                int now = Math.max(0, Math.min(getMax(), start + Math.round(far * getMax() / line())));
                if (now != getProgress()) {
                    setProgress(now);
                    moved.accept(now);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                if (pulling) done.run();
                else if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                pulling = false;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}

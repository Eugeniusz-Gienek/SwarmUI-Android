package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.widget.ImageButton;

import java.util.function.IntPredicate;

/** The buttons with − and +. A tap is one step, and holding it goes on and on, faster after a while. */
@SuppressLint("ViewConstructor")
final class Stepper extends ImageButton {
    private static final int FIRST = 400, NEXT = 90;

    private final IntPredicate step;
    private final Runnable done, again = this::again;
    private int count;

    /**
     * @param step makes this many steps at once, and says whether that has changed anything
     * @param done called when the finger is gone
     */
    Stepper(Context c, int way, CharSequence name, IntPredicate step, Runnable done) {
        super(c);
        this.step = step;
        this.done = done;
        Ui.icon(this, way < 0 ? R.drawable.ic_minus : R.drawable.ic_add, c.getString(way < 0 ? R.string.less : R.string.more), 44);
        // For whoever has it read out: there's more than one + on the page
        setContentDescription(name + ", " + c.getString(way < 0 ? R.string.less : R.string.more));
        setOnClickListener(v -> {
            if (step.test(1)) Ui.tick(this);
            done.run();
        });
    }

    private void again() {
        if (count++ == 0) getParent().requestDisallowInterceptTouchEvent(true);
        if (!step.test(count < 10 ? 1 : count < 30 ? 2 : 5)) return;
        Ui.tick(this);
        postDelayed(again, NEXT);
    }

    @Override
    @SuppressLint("ClickableViewAccessibility") // It does call performClick, by way of the usual one
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                count = 0;
                postDelayed(again, FIRST);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(again);
                if (count == 0) break;
                // It was held, so letting go isn't one more tap
                setPressed(false);
                done.run();
                return true;
            default:
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(again);
        super.onDetachedFromWindow();
    }
}

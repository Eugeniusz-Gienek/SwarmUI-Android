package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Scale;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/**
 * A slider for fingers, which aren't exact and never quite still:
 * <ul>
 * <li>It only moves when its knob is grabbed and pulled sideways. Android's own one jumps to wherever it's touched, so scrolling over it
 * is enough to change something.</li>
 * <li>It goes over round values that are far enough apart, and stays on one until the finger clearly wants the next one.</li>
 * <li>A finger rolls a little when it's lifted. What happens in that moment doesn't count.</li>
 * <li>Pulled to its end, it makes more room, if there's more that the server takes.</li>
 * </ul>
 */
final class Slider extends SeekBar {
    /** The room for one value, how far a finger rolls when it's lifted (in dp), and how long that takes (in ms). */
    private static final float WIDE = 8, ROLL = 10;
    private static final int LIFT = 130, FINE = 10_000;

    final Scale scale;
    private final Consumer<Double> moved;
    private final Runnable done;
    private final int slop;
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayDeque<Moment> moments = new ArrayDeque<>();
    private double value, start;
    private float fromX, fromY;
    private boolean pulling, ends = true;

    private static final class Moment {
        final long time;
        final float x;
        final double value;

        Moment(long time, float x, double value) {
            this.time = time;
            this.x = x;
            this.value = value;
        }
    }

    /** moved gets told about every value on the way, done when the finger is gone. */
    Slider(Context c, Scale scale, double value, Consumer<Double> moved, Runnable done) {
        super(c);
        this.scale = scale;
        this.moved = moved;
        this.done = done;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setMax(FINE);
        // There's room for the numbers under the line
        setMinimumHeight(Ui.dp(c, 44));
        setPadding(getPaddingLeft(), 0, getPaddingRight(), Ui.dp(c, 6));
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setSplitTrack(false);
        setProgressTintList(ColorStateList.valueOf(c.getColor(R.color.accent)));
        setThumbTintList(ColorStateList.valueOf(c.getColor(R.color.accent)));
        setProgressBackgroundTintList(ColorStateList.valueOf(c.getColor(R.color.quiet)));
        words.setColor(c.getColor(R.color.quiet));
        words.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11, c.getResources().getDisplayMetrics()));
        to(value);
    }

    /** Without the numbers at both ends, for what has no number that means anything. */
    Slider plain() {
        ends = false;
        setMinimumHeight(Ui.dp(getContext(), 40));
        setPadding(getPaddingLeft(), 0, getPaddingRight(), 0);
        return this;
    }

    /** Shows this value, wherever it comes from. */
    void to(double now) {
        value = now;
        scale.around(now);
        show();
    }

    private void show() {
        setProgress((int) Math.round(scale.part(value) * FINE));
        if (Build.VERSION.SDK_INT >= 30) setStateDescription(Json.plain(value));
        invalidate();
    }

    /** How long the line is that the knob moves along. */
    int line() {
        return Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
    }

    /** Where the knob is, from the left edge. */
    float knob() {
        return getPaddingLeft() + (float) (line() * scale.part(value));
    }

    /** From one value to the next one, when it's pulled. */
    double by() {
        return scale.by((double) line() / Ui.dp(getContext(), WIDE));
    }

    private void move(double now) {
        if (now == value) return;
        value = now;
        show();
        moved.accept(now);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!ends) return;
        // How far it goes, as that can change
        float y = getHeight() - words.descent() - 1;
        words.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(number(scale.low()), getPaddingLeft(), y, words);
        words.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(number(scale.high()), getWidth() - getPaddingRight(), y, words);
    }

    private String number(double end) {
        java.text.NumberFormat format = java.text.NumberFormat.getInstance(Ui.locale(getContext()));
        format.setGroupingUsed(false);
        return format.format(end);
    }

    @Override
    @SuppressLint("ClickableViewAccessibility") // A tap means nothing here
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        float x = event.getX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.abs(x - knob()) > Ui.dp(getContext(), 28)) return false;
                fromX = x;
                fromY = event.getY();
                start = value;
                pulling = false;
                moments.clear();
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!pulling) {
                    if (Math.abs(x - fromX) < slop || Math.abs(x - fromX) < Math.abs(event.getY() - fromY)) return true;
                    pulling = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // Only what it took to be sure is left out, so the knob doesn't jump, and a quick finger doesn't lose it either
                    fromX += Math.copySign(slop, x - fromX);
                    moments.add(new Moment(event.getEventTime(), fromX, value));
                }
                follow(x, event.getEventTime());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                if (pulling) {
                    follow(x, event.getEventTime());
                    while (moments.size() > 1 && second().time <= event.getEventTime() - LIFT) moments.removeFirst();
                    Moment calm = moments.getFirst();
                    if (Math.abs(x - calm.x) < Ui.dp(getContext(), ROLL)) move(calm.value);
                    if (scale.around(value)) show();
                    done.run();
                }
                pulling = false;
                return true;
            default:
                return true;
        }
    }

    private void follow(float x, long time) {
        double wanted = start + (x - fromX) / line() * (scale.high() - scale.low()), by = by(), near = scale.near(wanted, by);
        // On the border between two values it would go back and forth
        if (near != value && (Math.abs(wanted - value) > by * 0.65 || near == scale.low() || near == scale.high())) {
            Ui.tick(this);
            move(near);
        }
        moments.add(new Moment(time, x, value));
        // One that's older than the lifting is enough
        while (moments.size() > 2 && second().time < time - LIFT) moments.removeFirst();
    }

    private Moment second() {
        java.util.Iterator<Moment> all = moments.iterator();
        all.next();
        return all.next();
    }

    // ---- Without fingers: a keyboard, or somebody who has the screen read out ----

    private boolean step(int way) {
        return jump(scale.next(value, way, scale.step));
    }

    private boolean jump(double now) {
        if (now == value) return false;
        move(now);
        scale.around(now);
        show();
        done.run();
        return true;
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        if (isEnabled() && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_MINUS)) return step(-1);
        if (isEnabled() && (key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_PLUS)) return step(1);
        return super.onKeyDown(key, event);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle with) {
        if (isEnabled() && action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return step(1);
        if (isEnabled() && action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return step(-1);
        if (isEnabled() && action == android.R.id.accessibilityActionSetProgress && with != null) {
            double part = with.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, getProgress()) / FINE;
            return jump(scale.near(scale.low() + part * (scale.high() - scale.low()), scale.step));
        }
        return super.performAccessibilityAction(action, with);
    }
}

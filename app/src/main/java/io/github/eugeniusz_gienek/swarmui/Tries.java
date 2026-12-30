package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.format.DateFormat;
import android.widget.TextView;

import java.util.Date;

/** One line that says when the server was tried last. It's the only thing that changes while the app keeps trying. */
@SuppressLint({"ViewConstructor", "AppCompatCustomView"})
final class Tries extends TextView implements Swarm.Watcher {
    /** Most tries are over in no time, and a word that's only there for a blink is just restless. */
    private static final int LONG = 400;
    private final Swarm swarm;
    private final Runnable late = this::fill;
    private long since;

    Tries(Context c) {
        super(c);
        swarm = Swarm.get(c);
        setTextSize(14);
        setTextColor(c.getColor(R.color.quiet));
        setSingleLine();
        fill();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        swarm.watch(this);
        fill();
    }

    @Override
    protected void onDetachedFromWindow() {
        swarm.unwatch(this);
        removeCallbacks(late);
        super.onDetachedFromWindow();
    }

    @Override
    public void news(int what) {
        if ((what & (Swarm.TRIED | Swarm.STATE)) == 0) return;
        removeCallbacks(late);
        if (swarm.trying) {
            since = android.os.SystemClock.uptimeMillis();
            postDelayed(late, LONG);
        } else {
            fill();
        }
    }

    private void fill() {
        boolean now = swarm.trying && (since == 0 || android.os.SystemClock.uptimeMillis() - since >= LONG);
        String clock = DateFormat.format(DateFormat.is24HourFormat(getContext()) ? "HH:mm:ss" : "h:mm:ss a", new Date(swarm.tried)).toString();
        setText(now || swarm.tried == 0 ? getContext().getString(R.string.trying_now) : getContext().getString(R.string.last_try, clock));
    }
}

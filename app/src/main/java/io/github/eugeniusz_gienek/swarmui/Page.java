package io.github.eugeniusz_gienek.swarmui;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One screenful. Either behind one of the buttons at the bottom, or on top of those. */
abstract class Page implements Swarm.Watcher {
    final MainActivity activity;
    final Swarm swarm;
    private View view;

    Page(MainActivity activity) {
        this.activity = activity;
        swarm = Swarm.get(activity);
    }

    abstract View make();

    final View view() {
        if (view == null) view = make();
        return view;
    }

    /** Builds everything anew the next time it's needed. */
    final void remake() {
        view = null;
    }

    /** It's on the screen, for the first time or again. */
    void shown() {
    }

    void hidden() {
    }

    @Override
    public void news(int what) {
    }

    /** Whether the page has something of its own to close first. */
    boolean back() {
        return false;
    }

    /** Whether it covers the whole screen, also behind the bars at the edges. */
    boolean whole() {
        return false;
    }

    /** Whether it's dark in any case, so that the clock and the buttons at the edges have to be light. */
    boolean dark() {
        return false;
    }

    /** The bars at the edges have changed, or the keyboard has come or gone. */
    void edged() {
    }

    /** The phone has been turned, or the window has another size. */
    void resized() {
    }

    final String text(int id, Object... with) {
        return activity.getString(id, with);
    }

    final int dp(float dp) {
        return Ui.dp(activity, dp);
    }

    /** The row at the top: back, a title, and what can be done here. */
    final LinearLayout top(CharSequence title, boolean back, View... actions) {
        LinearLayout row = Ui.row(activity);
        row.setPadding(dp(back ? 4 : 16), dp(4), dp(4), dp(4));
        row.setMinimumHeight(dp(56));
        if (back) row.addView(Ui.iconButton(activity, R.drawable.ic_back, R.string.back, activity::back));
        TextView words = Ui.oneLine(Ui.bold(activity, title, 20));
        if (android.os.Build.VERSION.SDK_INT >= 28) words.setAccessibilityHeading(true);
        words.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = Ui.rest();
        params.setMarginStart(dp(back ? 4 : 0));
        row.addView(words, params);
        for (View action : actions) row.addView(action);
        return row;
    }

    /** A page that's a column to scroll through, under its title. */
    final View scrolling(View top, LinearLayout inside) {
        LinearLayout page = Ui.column(activity);
        page.addView(top);
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipToPadding(false);
        inside.setPadding(dp(16), dp(4), dp(16), dp(24));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.min(dp(640), activity.getResources().getDisplayMetrics().widthPixels), Ui.WRAP, Gravity.CENTER_HORIZONTAL);
        scroll.addView(inside, params);
        page.addView(scroll, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        return page;
    }
}

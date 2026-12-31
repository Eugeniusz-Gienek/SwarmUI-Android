package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/**
 * A page from top to bottom that doesn't get wider than is comfortable to read. On a tablet everything in it moves to the middle. The room at the sides
 * still belongs to what's in it, so a list can be scrolled there, too. It's measured each time, so it also fits after turning.
 */
@SuppressLint("ViewConstructor")
final class Middle extends LinearLayout {
    private final int most;
    private int side;

    Middle(Context context, int most) {
        super(context);
        this.most = Ui.dp(context, most);
        setOrientation(VERTICAL);
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        move(child, side);
    }

    @Override
    public void onViewRemoved(View child) {
        super.onViewRemoved(child);
        move(child, -side);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int now = Math.max(0, (MeasureSpec.getSize(widthSpec) - most) / 2);
        if (now != side) {
            for (int i = 0; i < getChildCount(); i++) move(getChildAt(i), now - side);
            side = now;
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private static void move(View child, int by) {
        if (by != 0) child.setPadding(child.getPaddingLeft() + by, child.getPaddingTop(), child.getPaddingRight() + by, child.getPaddingBottom());
    }
}

package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Puts things next to each other like words, and goes on in the next line when there's no room left. */
final class Flow extends ViewGroup {
    private final int gap;

    Flow(Context c, float gap) {
        super(c);
        this.gap = Ui.dp(c, gap);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, place(width, true));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        place(r - l, false);
    }

    private int place(int width, boolean measure) {
        int x = 0, y = 0, line = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (measure) child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
            LayoutParams params = child.getLayoutParams();
            int after = params instanceof MarginLayoutParams ? ((MarginLayoutParams) params).getMarginEnd() : 0;
            if (x > 0 && x + child.getMeasuredWidth() > width) {
                x = 0;
                y += line + gap;
                line = 0;
            }
            if (!measure) {
                int from = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? width - x - child.getMeasuredWidth() : x;
                child.layout(from, y, from + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            }
            x += child.getMeasuredWidth() + after;
            line = Math.max(line, child.getMeasuredHeight());
        }
        return y + line;
    }
}

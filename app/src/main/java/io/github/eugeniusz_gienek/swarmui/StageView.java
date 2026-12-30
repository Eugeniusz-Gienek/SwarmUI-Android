package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;

/** Where the picture appears: first as a rough preview, then finished. Has the shape that the picture is going to have. */
final class StageView extends FrameLayout {
    private final ImageView picture, play;
    private final TextView words;
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), all = new Paint(Paint.ANTI_ALIAS_FLAG), step = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float ratio = 1, overall = -1, current;
    private String key;
    private int change = -1;

    StageView(Context c) {
        super(c);
        setBackground(Ui.shape(c, R.color.card, 18));
        Ui.rounded(this, 18);
        picture = new ImageView(c);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(picture, new LayoutParams(Ui.FULL, Ui.FULL));
        words = Ui.text(c, "", 14.5f, R.color.quiet);
        words.setGravity(Gravity.CENTER);
        words.setPadding(Ui.dp(c, 24), Ui.dp(c, 24), Ui.dp(c, 24), Ui.dp(c, 24));
        addView(words, new LayoutParams(Ui.FULL, Ui.FULL));
        play = Ui.icon(c, R.drawable.ic_play, R.color.on_accent);
        play.setBackground(Ui.shape(c, R.color.accent, 32));
        addView(play, new LayoutParams(Ui.dp(c, 64), Ui.dp(c, 64), Gravity.CENTER));
        Ui.show(play, false);
        back.setColor(c.getColor(R.color.shade));
        all.setColor(c.getColor(R.color.accent));
        step.setColor(c.getColor(R.color.accent));
        step.setAlpha(110);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int most = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f) : MeasureSpec.getSize(heightSpec);
        int height = key == null ? Math.min(Ui.dp(getContext(), 150), most) : Math.min(most, Math.round(width / ratio));
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private void ratio(float now) {
        if (now <= 0 || Math.abs(now - ratio) < 0.01f) return;
        ratio = now;
        requestLayout();
    }

    void empty(String text) {
        if (key != null) requestLayout();
        key = null;
        change = -1;
        overall = -1;
        picture.setImageBitmap(null);
        picture.setBackground(null);
        Ui.show(play, false);
        words.setText(text);
        setContentDescription(text);
        invalidate();
    }

    /** ratio is what's expected, until there's something to look at. */
    void show(Api api, Generator.Item item, float expected, String text) {
        boolean other = !item.key.equals(key);
        if (other) {
            boolean first = key == null;
            key = item.key;
            change = -1;
            ratio(expected);
            if (first) requestLayout();
            // The old picture stays until there's a new one, otherwise it would flicker
            if (item.preview == null && item.src == null) picture.setImageBitmap(null);
        }
        words.setText(item.done() || item.preview != null ? "" : text);
        overall = item.busy() ? item.overall : -1;
        current = item.current;
        invalidate();
        if (change == item.change) return;
        change = item.change;
        String mine = key;
        if (item.done()) {
            setContentDescription(getContext().getString(R.string.finished_picture));
            boolean video = !Api.sort(item.src).equals("image");
            Ui.show(play, video);
            String address = video ? Pictures.small(api, item.src) : Pictures.address(api, item.src);
            int size = Math.max(Ui.dp(getContext(), 400), getWidth());
            Work.run(() -> Pictures.decode(Pictures.get(getContext()).fetch(api, address, null, null), size), bitmap -> {
                if (!mine.equals(key)) return;
                put(bitmap);
                if (bitmap == null) words.setText(R.string.no_preview);
            }, e -> {
                if (mine.equals(key)) words.setText(TroubleWords.title(getContext(), e));
            });
            return;
        }
        Ui.show(play, false);
        setContentDescription(text);
        byte[] preview = item.preview;
        if (preview == null) return;
        int now = change;
        Work.run(() -> BitmapFactory.decodeByteArray(preview, 0, preview.length), bitmap -> {
            if (mine.equals(key) && now >= change - 3 && !item.done() && bitmap != null) put(bitmap);
        }, e -> { });
    }

    private void put(Bitmap bitmap) {
        if (bitmap == null) return;
        picture.setImageBitmap(bitmap);
        picture.setBackground(bitmap.hasAlpha() ? Ui.checked(getContext()) : null);
        ratio((float) bitmap.getWidth() / bitmap.getHeight());
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (overall < 0) return;
        float gap = Ui.dp(getContext(), 14), thick = Ui.dp(getContext(), 6), y = getHeight() - gap - thick, width = getWidth() - 2 * gap;
        bar(canvas, gap, y, width, thick, back);
        bar(canvas, gap, y, width * current, thick, step);
        bar(canvas, gap, y, width * overall, thick, all);
    }

    private void bar(Canvas canvas, float x, float y, float width, float thick, Paint paint) {
        if (width <= 0) return;
        rect.set(x, y, x + Math.max(width, thick), y + thick);
        canvas.drawRoundRect(rect, thick / 2, thick / 2, paint);
    }
}

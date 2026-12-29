package io.github.eugeniusz_gienek.swarmui;

import android.app.WallpaperManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Point;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/** Shows how a picture will look behind everything, and lets one choose which part of it that is. */
final class WallpaperPage extends Page {
    private final File file;
    private ZoomView picture;
    private Bitmap bitmap;
    private LinearLayout top, bottom;
    private TextView words;
    private boolean busy;

    WallpaperPage(MainActivity activity, File file) {
        super(activity);
        this.file = file;
    }

    @Override
    boolean whole() {
        return true;
    }

    @Override
    boolean dark() {
        return true;
    }

    @Override
    View make() {
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);
        root.setClickable(true);
        picture = new ZoomView(activity);
        picture.fill();
        picture.setContentDescription(text(R.string.wallpaper_hint));
        root.addView(picture, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL, Gravity.CENTER));
        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) root.post(() -> shape(r - l, b - t));
        });
        top = Ui.row(activity);
        top.setBackgroundColor(activity.getColor(R.color.shade));
        android.widget.ImageView back = Ui.iconButton(activity, R.drawable.ic_back, R.string.back, activity::back);
        back.setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.on_dark)));
        top.addView(back);
        TextView title = Ui.oneLine(Ui.text(activity, text(R.string.set_wallpaper), 17, R.color.on_dark));
        top.addView(title, Ui.rest());
        root.addView(top, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.TOP));
        bottom = Ui.column(activity);
        bottom.setBackgroundColor(activity.getColor(R.color.shade));
        words = Ui.text(activity, text(R.string.wallpaper_hint), 14, R.color.on_dark);
        words.setGravity(Gravity.CENTER);
        words.setPadding(dp(16), dp(12), dp(16), dp(10));
        bottom.addView(words, Ui.wide());
        LinearLayout row = Ui.row(activity);
        row.setPadding(dp(10), 0, dp(10), dp(12));
        choice(row, R.string.home_screen, WallpaperManager.FLAG_SYSTEM);
        choice(row, R.string.lock_screen, WallpaperManager.FLAG_LOCK);
        choice(row, R.string.both_screens, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
        bottom.addView(row, Ui.wide());
        root.addView(bottom, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.BOTTOM));
        Work.run(() -> Pictures.decode(file, 4096), got -> {
            bitmap = got;
            if (got == null) words.setText(R.string.no_preview);
            else picture.setImageBitmap(got);
        }, e -> words.setText(R.string.no_preview));
        return root;
    }

    /** As high as there's room, and as wide as the phone is then. */
    private void shape(int width, int height) {
        Point screen = screen();
        boolean lying = width > height && screen.x < screen.y;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) picture.getLayoutParams();
        int wide = lying ? Math.round((float) height * screen.x / screen.y) : Ui.FULL;
        if (params.width == wide) return;
        params.width = wide;
        picture.setLayoutParams(params);
    }

    private void choice(LinearLayout row, int name, int which) {
        TextView button = Ui.button(activity, text(name), which == (WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK), () -> set(which));
        button.setPadding(dp(6), dp(10), dp(6), dp(10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Ui.FULL, 1);
        params.setMargins(dp(4), 0, dp(4), 0);
        row.addView(button, params);
    }

    @Override
    void shown() {
        edged();
    }

    @Override
    void edged() {
        int[] edges = activity.edges();
        top.setPadding(edges[0], edges[1], edges[2], 0);
        bottom.setPadding(edges[0], 0, edges[2], edges[3]);
    }

    private void set(int which) {
        if (bitmap == null || busy || picture.getWidth() == 0) return;
        busy = true;
        words.setText(R.string.one_moment);
        Point screen = screen();
        Bitmap all = bitmap;
        Matrix seen = new Matrix(picture.getImageMatrix());
        // What's seen here may have another shape, for example next to another app. The middle stays the middle
        float scale = Math.max((float) screen.x / picture.getWidth(), (float) screen.y / picture.getHeight());
        seen.postTranslate(-picture.getWidth() / 2f, -picture.getHeight() / 2f);
        seen.postScale(scale, scale);
        seen.postTranslate(screen.x / 2f, screen.y / 2f);
        Work.run(() -> {
            Bitmap part = Bitmap.createBitmap(screen.x, screen.y, Bitmap.Config.ARGB_8888);
            part.eraseColor(Color.BLACK);
            new Canvas(part).drawBitmap(all, seen, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            // Other apps can get at the wallpaper, and SwarmUI may have hidden the prompt in the pixels
            Saved.flat(part);
            if (WallpaperManager.getInstance(activity).setBitmap(part, null, false, which) == 0) throw new IOException("Android said no");
            return true;
        }, done -> {
            busy = false;
            Ui.say(activity, R.string.wallpaper_set);
            activity.close(this);
        }, e -> {
            busy = false;
            words.setText(R.string.wallpaper_failed);
        });
    }

    @SuppressWarnings("deprecation") // Before Android 11 there's no other way
    private Point screen() {
        Point size = new Point();
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect all = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            size.set(all.width(), all.height());
        } else {
            activity.getWindowManager().getDefaultDisplay().getRealSize(size);
        }
        // A phone that lies on its side for a moment still has its wallpaper the other way
        boolean phone = activity.getResources().getConfiguration().smallestScreenWidthDp < 600;
        return phone && size.x > size.y ? new Point(size.y, size.x) : size;
    }
}

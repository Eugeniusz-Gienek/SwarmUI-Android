package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * The screensaver: Android shows it while the phone is charging and nobody uses it. The pictures move slowly from one end to the other. So all
 * of a picture can be seen on any screen, and nothing burns in.
 */
public final class Dream extends DreamService {
    /** How fast it moves, in dp per second, how long that takes at least and at most, and how long one picture fades into the next. */
    private static final float SPEED = 9;
    private static final int LEAST = 20_000, MOST = 60_000, FADE = 1500;

    private final Handler later = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private List<File> files;
    private int at;
    private boolean back;
    private ImageView now;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(MainActivity.speaking(base));
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        wholeScreen();
        files = Dreams.all(this);
        if (files.isEmpty()) empty();
        else root.post(this::next);
    }

    @Override
    public void onDetachedFromWindow() {
        later.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    /** Without the bars at the edges, and also around a camera hole. */
    @SuppressWarnings("deprecation")
    private void wholeScreen() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams now = window.getAttributes();
            now.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(now);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController bars = root.getWindowInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private void empty() {
        TextView words = Ui.text(this, getString(R.string.screensaver_empty), 17, R.color.on_dark);
        words.setGravity(Gravity.CENTER);
        words.setAlpha(0.6f);
        words.setPadding(Ui.dp(this, 40), 0, Ui.dp(this, 40), 0);
        root.addView(words, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.CENTER));
    }

    private void next() {
        File file = files.get(at++ % files.size());
        Work.run(() -> Pictures.decode(file, Math.max(root.getWidth(), root.getHeight())), bitmap -> {
            if (!root.isAttachedToWindow()) return;
            if (bitmap == null) {
                // Can't be shown, or was removed in the meantime
                files.remove(file);
                if (files.isEmpty() && now == null) empty();
                else if (!files.isEmpty()) later.post(this::next);
                return;
            }
            ImageView picture = new ImageView(this);
            picture.setImageBitmap(bitmap);
            picture.setScaleType(ImageView.ScaleType.FIT_XY);
            // A bit larger than needed, so that there's always something to move
            float scale = 1.08f * Math.max((float) root.getWidth() / bitmap.getWidth(), (float) root.getHeight() / bitmap.getHeight());
            int width = Math.round(bitmap.getWidth() * scale), height = Math.round(bitmap.getHeight() * scale);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height, Gravity.TOP | Gravity.LEFT);
            // The part outside of the screen has to be there, or it would be cut off
            params.rightMargin = root.getWidth() - width;
            params.bottomMargin = root.getHeight() - height;
            root.addView(picture, params);
            picture.setAlpha(0f);
            picture.animate().alpha(1).setDuration(FADE).start();
            ImageView before = now;
            now = picture;
            if (before != null) later.postDelayed(() -> root.removeView(before), FADE + 200);
            move(picture, width - root.getWidth(), height - root.getHeight());
        }, e -> later.postDelayed(this::next, 1000));
    }

    private void move(ImageView picture, int wide, int high) {
        int time = (int) Math.max(LEAST, Math.min(MOST, Math.max(wide, high) / (float) Ui.dp(this, SPEED) * 1000));
        float fromX = back ? -wide : 0, fromY = back ? -high : 0;
        back = !back;
        picture.setTranslationX(fromX);
        picture.setTranslationY(fromY);
        android.animation.ObjectAnimator x = android.animation.ObjectAnimator.ofFloat(picture, "translationX", fromX, -wide - fromX);
        android.animation.ObjectAnimator y = android.animation.ObjectAnimator.ofFloat(picture, "translationY", fromY, -high - fromY);
        for (android.animation.ObjectAnimator one : new android.animation.ObjectAnimator[]{x, y}) {
            one.setInterpolator(new LinearInterpolator());
            // It's still moving while the next one fades in
            one.setDuration(time + FADE);
            one.start();
        }
        later.postDelayed(() -> {
            // With a single picture it goes back the same way
            if (files.size() > 1) next();
            else move(picture, wide, high);
        }, time);
    }
}

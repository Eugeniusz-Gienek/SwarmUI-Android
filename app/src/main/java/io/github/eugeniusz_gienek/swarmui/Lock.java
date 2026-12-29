package io.github.eugeniusz_gienek.swarmui;

import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * If it's wanted, the app only opens with the phone's own fingerprint, face or PIN. There's no password of its own that one could
 * forget, and none that somebody could guess here more easily than on the phone's lock screen.
 */
final class Lock {
    static final int REQUEST = 7;
    /** Whoever just looks something up elsewhere doesn't have to unlock again. */
    private static final long PATIENCE = 60_000;
    /** When it was last open, for as long as the app lives. Not kept anywhere, so a new start always asks. */
    private static long lastOpen = -PATIENCE;

    private final MainActivity activity;
    private final FrameLayout over;
    private View curtain;
    private boolean asking;

    Lock(MainActivity activity, FrameLayout over) {
        this.activity = activity;
        this.over = over;
        hide();
    }

    static boolean possible(MainActivity activity) {
        return activity.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    private boolean on() {
        return Store.get(activity).is(Store.LOCK, false) && possible(activity);
    }

    /** With a lock, the app switcher shows nothing either. */
    void hide() {
        boolean hidden = on();
        if (Build.VERSION.SDK_INT >= 33) {
            activity.setRecentsScreenshotEnabled(!hidden);
        } else if (hidden) {
            // Before Android 13 that's only possible together with screenshots
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    void started() {
        if (curtain == null && (!on() || SystemClock.elapsedRealtime() - lastOpen < PATIENCE)) return;
        draw();
        if (!asking) ask();
    }

    void stopped() {
        if (curtain == null) lastOpen = SystemClock.elapsedRealtime();
    }

    private void draw() {
        if (curtain != null) return;
        LinearLayout page = Ui.column(activity);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(Store.get(activity).text(Store.THEME, "").equals("black") ? Color.BLACK : activity.getColor(R.color.ground));
        page.setClickable(true);
        page.addView(Ui.icon(activity, R.drawable.ic_lock, R.color.accent_ink), Ui.square(activity, 64));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        params.topMargin = Ui.dp(activity, 16);
        page.addView(Ui.button(activity, activity.getString(R.string.unlock), true, this::ask), params);
        over.addView(page, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        // Neither for eyes nor for screen readers
        over.getChildAt(0).setVisibility(View.INVISIBLE);
        curtain = page;
    }

    private void ask() {
        asking = true;
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity).setTitle(activity.getString(R.string.unlock_title))
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL).build();
            prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    answered(true);
                }

                @Override
                public void onAuthenticationError(int code, CharSequence says) {
                    answered(false);
                }
            });
            return;
        }
        old();
    }

    @SuppressWarnings("deprecation") // The only way up to Android 10 that also takes the PIN
    private void old() {
        Intent intent = activity.getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(activity.getString(R.string.unlock_title), null);
        if (intent == null) answered(true);
        else activity.startActivityForResult(intent, REQUEST);
    }

    void answered(boolean good) {
        asking = false;
        if (!good || curtain == null) return;
        over.removeView(curtain);
        curtain = null;
        over.getChildAt(0).setVisibility(View.VISIBLE);
        lastOpen = SystemClock.elapsedRealtime();
    }
}

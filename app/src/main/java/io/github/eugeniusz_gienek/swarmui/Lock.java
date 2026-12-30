package io.github.eugeniusz_gienek.swarmui;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * If it's wanted, the app only opens with the phone's own fingerprint, face or PIN. There's no password of its own that one could
 * forget, and none that somebody could guess here more easily than on the phone's lock screen.
 */
final class Lock {
    static final int REQUEST = 7;
    /** If the app itself sends somebody elsewhere, like to pick a picture, coming back within this time is fine. */
    static final long PATIENCE = 60_000;
    /** How soon it asks again, in seconds. */
    static final String AFTER = "lockAfter";
    static final List<String> CHOICES = Arrays.asList("0", "60", "300");
    private static final long OPEN = Long.MAX_VALUE;
    /** Until when nobody has to unlock, on Android's clock since the start. Not kept anywhere, so a new start always asks. */
    private static long until;
    /** The app has just sent somebody elsewhere. */
    private static boolean sent;
    private static boolean listening;
    /** The one that's on the screen, or was last. */
    private static WeakReference<Lock> newest = new WeakReference<>(null);

    private final MainActivity activity;
    private final FrameLayout over;
    private View curtain;
    private boolean asking, there;
    /** How often the app came to the screen, now and when it asked last. */
    private int starts, askedAt;
    /** Who wants to know if it was the right finger, while nothing is locked. */
    private Consumer<Boolean> then;

    Lock(MainActivity activity, FrameLayout over) {
        this.activity = activity;
        this.over = over;
        newest = new WeakReference<>(this);
        hide();
        if (listening) return;
        listening = true;
        activity.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                screenOff();
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    /** Whoever has the phone next may be somebody else, no matter how long it was. */
    private static void screenOff() {
        until = 0;
        Lock lock = newest.get();
        if (lock == null || !lock.on()) return;
        lock.draw();
        // Android may tell an app that sleeps only when it wakes up, and then it's on the screen already
        if (lock.there && lock.activity.getSystemService(PowerManager.class).isInteractive() && !lock.asking) lock.ask();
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
        starts++;
        there = true;
        newest = new WeakReference<>(this);
        if (curtain == null) {
            if (!on()) return;
            // Up to Android 10 the question about the PIN is a page of its own, and this is the way back from it
            if (asking && Build.VERSION.SDK_INT < 30) return;
            if (SystemClock.elapsedRealtime() < until) {
                until = OPEN;
                return;
            }
        }
        draw();
        if (!asking) ask();
    }

    void resumed() {
        sent = false;
    }

    /** Somebody goes elsewhere because the app has sent them there. */
    void sends() {
        sent = true;
    }

    void stopped() {
        there = false;
        boolean own = sent;
        sent = false;
        if (curtain != null) return;
        until = SystemClock.elapsedRealtime() + Math.max(own ? PATIENCE : 0, after(activity) * 1000L);
    }

    static int after(Context c) {
        try {
            return Integer.parseInt(Store.get(c).text(AFTER, CHOICES.get(0)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    boolean closed() {
        return curtain != null;
    }

    /** Before the lock itself is switched on or off. On, so that it's certain to work. Off, because that's not for everybody who finds the app open. */
    void confirm(Consumer<Boolean> then) {
        if (asking) return;
        this.then = then;
        ask();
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
        // Menus are windows of their own, above everything
        Sheet.cover(activity, true);
        Ui.keyboard(page, false);
    }

    private void ask() {
        asking = true;
        askedAt = starts;
        String title = activity.getString(then == null ? R.string.unlock_title : R.string.lock_confirm);
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity).setTitle(title)
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL).build();
            prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    answered(true);
                }

                @Override
                public void onAuthenticationError(int code, CharSequence says) {
                    answered(false);
                    // Android takes the question away when somebody leaves, and says so when they're back
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED && askedAt != starts && there && curtain != null && !asking) ask();
                }
            });
            return;
        }
        old(title);
    }

    @SuppressWarnings("deprecation") // The only way up to Android 10 that also takes the PIN
    private void old(String title) {
        Intent intent = activity.getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(title, null);
        if (intent == null) answered(true);
        else activity.startActivityForResult(intent, REQUEST);
    }

    void answered(boolean good) {
        asking = false;
        if (good) {
            until = OPEN;
            if (curtain != null) {
                over.removeView(curtain);
                curtain = null;
                over.getChildAt(0).setVisibility(View.VISIBLE);
                Sheet.cover(activity, false);
            }
        } else if (Build.VERSION.SDK_INT < 30 && on()) {
            // That page took the place of the app, and nobody knows who has come back from it
            draw();
        }
        Consumer<Boolean> now = then;
        then = null;
        if (now != null) now.accept(good);
    }
}

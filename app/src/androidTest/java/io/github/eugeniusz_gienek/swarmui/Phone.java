package io.github.eugeniusz_gienek.swarmui;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** What the tests do with the phone: look for words, tap on them, type, take pictures. */
final class Phone {
    static final Instrumentation TEST = InstrumentationRegistry.getInstrumentation();
    static final Context CONTEXT = TEST.getTargetContext();

    private Phone() {
    }

    static MainActivity open() {
        // Android's test runner closes everything after each test. The app would forget what the next one goes on with, so for the app it's still open
        on(() -> MainActivity.ALIVE.add(TEST));
        return (MainActivity) TEST.startActivitySync(new Intent(CONTEXT, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    static void on(Runnable what) {
        TEST.runOnMainSync(what);
        TEST.waitForIdleSync();
    }

    static <T> T get(Callable<T> what) {
        AtomicReference<T> result = new AtomicReference<>();
        TEST.runOnMainSync(() -> {
            try {
                result.set(what.call());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return result.get();
    }

    interface Until {
        boolean there();
    }

    static void wait(String what, int seconds, Until until) {
        long end = SystemClock.elapsedRealtime() + seconds * 1000L;
        while (!until.there()) {
            if (SystemClock.elapsedRealtime() > end) {
                String all = words() + "\nLast said: " + Ui.said;
                Log.e("SwarmTest", "Waited for: " + what + "\n" + all);
                picture("missing-" + what.replaceAll("[^A-Za-z0-9]+", "-").toLowerCase(java.util.Locale.ROOT), 0.4f);
                throw new AssertionError(what + " isn't there, but:\n" + all);
            }
            SystemClock.sleep(80);
        }
    }

    /** All windows, sheets included, the topmost last. */
    @SuppressWarnings("unchecked")
    private static List<View> windows() throws Exception {
        if (Build.VERSION.SDK_INT >= 29) return WindowInspector.getGlobalWindowViews();
        Class<?> global = Class.forName("android.view.WindowManagerGlobal");
        Object it = global.getMethod("getInstance").invoke(null);
        java.lang.reflect.Field views = global.getDeclaredField("mViews");
        views.setAccessible(true);
        return new ArrayList<>((List<View>) views.get(it));
    }

    private static void collect(View view, List<View> to) {
        if (view.getVisibility() != View.VISIBLE) return;
        to.add(view);
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), to);
    }

    /** What's visible in the topmost window. */
    static List<View> views() throws Exception {
        List<View> windows = windows(), all = new ArrayList<>();
        for (int i = windows.size() - 1; i >= 0 && all.isEmpty(); i--) {
            // Toasts aren't something to work with
            if (windows.get(i).getVisibility() == View.VISIBLE && windows.get(i).findViewById(android.R.id.content) != null) collect(windows.get(i), all);
        }
        return all;
    }

    /** Nothing sticks out at the sides, except in rows that are meant to be pushed. */
    static void fits(String where) {
        List<String> out = get(() -> {
            List<String> all = new ArrayList<>();
            for (View view : views()) {
                boolean strip = false;
                for (android.view.ViewParent up = view.getParent(); up instanceof View; up = up.getParent()) strip |= up instanceof android.widget.HorizontalScrollView;
                if (strip || view.getWidth() == 0 || !(view instanceof TextView || view.isClickable())) continue;
                int[] at = new int[2];
                view.getLocationInWindow(at);
                int room = view.getRootView().getWidth();
                if (at[0] < 0 || at[0] + view.getWidth() > room) all.add(view + " " + (view instanceof TextView ? ((TextView) view).getText() : view.getContentDescription()) + ": " + at[0] + " to " + (at[0] + view.getWidth()) + " of " + room);
            }
            return all;
        });
        org.junit.Assert.assertTrue(where + ": " + out, out.isEmpty());
    }

    static String words() {
        return get(() -> {
            StringBuilder all = new StringBuilder();
            for (View view : views()) if (view instanceof TextView && ((TextView) view).length() > 0) all.append(((TextView) view).getText()).append('\n');
            return all.toString();
        });
    }

    static boolean sees(String words) {
        return words().contains(words);
    }

    /** Also what only has a name for TalkBack, like a button with an icon. */
    static boolean has(String name) {
        return where(name) != null;
    }

    static void scrollTo(String name) {
        get(() -> {
            for (View view : views()) {
                if (!matches(view, name)) continue;
                view.requestRectangleOnScreen(new android.graphics.Rect(0, -view.getHeight() * 4, view.getWidth(), view.getHeight() * 6), true);
                return true;
            }
            return false;
        });
        SystemClock.sleep(400);
    }

    static void see(String words) {
        see(words, 15);
    }

    static void see(String words, int seconds) {
        wait(words, seconds, () -> sees(words));
    }

    private static boolean matches(View view, String wanted) {
        CharSequence text = view instanceof TextView && !(view instanceof EditText) ? ((TextView) view).getText() : null, says = view.getContentDescription();
        return text != null && wanted.contentEquals(text) || says != null && wanted.contentEquals(says);
    }

    /** Taps on what has these words, or is called so for TalkBack. */
    static void tap(String wanted) {
        wait(wanted, 15, () -> get(() -> {
            for (View view : views()) {
                if (!matches(view, wanted)) continue;
                for (View at = view; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
                    if (!at.isClickable() || !at.isEnabled()) continue;
                    View target = at;
                    target.requestRectangleOnScreen(new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight()), true);
                    target.performClick();
                    return true;
                }
            }
            return false;
        }));
        TEST.waitForIdleSync();
    }

    /** Taps on the first thing whose words begin like this. */
    static void tapBegins(String wanted) {
        String full = get(() -> {
            for (View view : views()) {
                if (view instanceof TextView && !(view instanceof EditText) && ((TextView) view).getText().toString().startsWith(wanted)) return ((TextView) view).getText().toString();
                if (view.getContentDescription() != null && view.getContentDescription().toString().startsWith(wanted)) return view.getContentDescription().toString();
            }
            return wanted;
        });
        tap(full);
    }

    /** Types into the field with this hint or name. */
    static void type(String field, String text) {
        wait("field " + field, 15, () -> get(() -> {
            for (View view : views()) {
                if (!(view instanceof EditText)) continue;
                EditText input = (EditText) view;
                if (!field.contentEquals(String.valueOf(input.getHint())) && !field.contentEquals(String.valueOf(input.getContentDescription()))) continue;
                input.requestFocus();
                input.setText(text);
                input.setSelection(input.length());
                return true;
            }
            return false;
        }));
        TEST.waitForIdleSync();
    }

    /** Left, top, width and height of the first visible thing with these words or this name. */
    static int[] where(String wanted) {
        return get(() -> {
            for (View view : views()) {
                if (!matches(view, wanted)) continue;
                int[] at = new int[2];
                view.getLocationOnScreen(at);
                return new int[]{at[0], at[1], view.getWidth(), view.getHeight()};
            }
            return null;
        });
    }

    /** With a finger, not by calling the view. */
    static void swipe(int fromX, int fromY, int toX, int toY) {
        shell("input swipe " + fromX + " " + fromY + " " + toX + " " + toY + " 350");
        SystemClock.sleep(900);
        TEST.waitForIdleSync();
    }

    private static long down;

    /** One finger, step by step, for what "input" is too coarse for. what is one of MotionEvent.ACTION_... */
    static void finger(int what, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (what == android.view.MotionEvent.ACTION_DOWN) down = now;
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, now, what, x, y, 0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        TEST.sendPointerSync(event);
        event.recycle();
    }

    static void touch(int x, int y) {
        shell("input tap " + x + " " + y);
        SystemClock.sleep(500);
        TEST.waitForIdleSync();
    }

    static void back() {
        TEST.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        SystemClock.sleep(300);
        TEST.waitForIdleSync();
    }

    /** Says yes to Android's own question about a permission. */
    static void allow() {
        wait("Android's question", 15, () -> {
            android.view.accessibility.AccessibilityNodeInfo root = TEST.getUiAutomation().getRootInActiveWindow();
            if (root == null) return false;
            for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText("allow")) {
                if (node.isClickable() && "allow".equalsIgnoreCase(String.valueOf(node.getText()))) return node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            }
            return false;
        });
    }

    static String shell(String command) {
        try (FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(TEST.getUiAutomation().executeShellCommand(command))) {
            StringBuilder out = new StringBuilder();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) out.append(new String(buffer, 0, n));
            return out.toString();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** What isn't comfortable, collected over all pages. */
    static final java.util.Set<String> UNCOMFORTABLE = new java.util.LinkedHashSet<>();

    /** Everything that can be tapped is big enough for a finger, and no button has its words cut off. */
    static void comfortable(Activity activity, String where) {
        on(() -> {
            try {
                for (View view : views()) {
                    if (!view.isClickable() || view.getWidth() == 0 || view instanceof EditText || view instanceof android.widget.SeekBar) continue;
                    // Words to select can be "clicked", too
                    if (view instanceof TextView && ((TextView) view).isTextSelectable()) continue;
                    int height = view.getHeight();
                    String name = view instanceof TextView ? ((TextView) view).getText().toString() : String.valueOf(view.getContentDescription());
                    if (height < Ui.dp(activity, 35.5f)) UNCOMFORTABLE.add(where + ", too small to tap: " + name + " " + height / Ui.dp(activity, 1));
                    if (view instanceof TextView && ((TextView) view).getLayout() != null) {
                        TextView text = (TextView) view;
                        int room = view.getHeight() - text.getCompoundPaddingTop() - text.getCompoundPaddingBottom();
                        if (text.getLayout().getHeight() > room + 2 && text.getMaxLines() >= 50) UNCOMFORTABLE.add(where + ", words cut off: " + name);
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /** Moves the longest scrolling part to this place, 0 is the top and 1 the end. */
    static void scroll(Activity activity, float to) {
        on(() -> {
            List<View> all = new ArrayList<>();
            collect(activity.getWindow().getDecorView(), all);
            for (View view : all) {
                if (!(view instanceof android.widget.ScrollView)) continue;
                View inside = ((ViewGroup) view).getChildAt(0);
                view.scrollTo(0, Math.round((inside.getHeight() - view.getHeight()) * to));
            }
        });
        SystemClock.sleep(1200);
    }

    static void store(String name) {
        picture("store-" + name, 0.6f);
    }

    static void picture(String name) {
        picture(name, 0.36f);
    }

    static void picture(String name, float scale) {
        // Without this Android marks what a key would press, because the tests press keys
        TEST.setInTouchMode(true);
        SystemClock.sleep(450);
        Bitmap whole = TEST.getUiAutomation().takeScreenshot();
        if (whole == null) return;
        Bitmap small = Bitmap.createScaledBitmap(whole, Math.round(whole.getWidth() * scale), Math.round(whole.getHeight() * scale), true);
        File folder = new File(CONTEXT.getExternalFilesDir(null), "pictures");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, name + ".webp"))) {
            small.compress(Bitmap.CompressFormat.WEBP, 72, out);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}

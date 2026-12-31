package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.LocaleManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;
import io.github.eugeniusz_gienek.swarmui.swarm.Source;
import io.github.eugeniusz_gienek.swarmui.swarm.Words;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The only window. Inside there are pages. */
public class MainActivity extends Activity implements Swarm.Watcher {
    static final int CREATE = 0, GALLERY = 1, MODELS = 2, SERVER = 3;
    private static final int PICK = 1, ASK = 2;

    private Swarm swarm;
    private final Page[] tabs = new Page[4];
    private final List<Page> stack = new ArrayList<>();
    private Page current;
    private int tab;
    private LinearLayout root, bar;
    private FrameLayout frame;
    private int[] edges = new int[4];
    private Consumer<Uri> picked;
    private Consumer<Boolean> asked;
    private Object backing;
    private Lock lock;

    @Override
    protected void attachBaseContext(Context base) {
        Store store = Store.get(base);
        Configuration change = new Configuration();
        String theme = store.text(Store.THEME, "");
        // 0 leaves the size of the letters as it is in the phone's settings
        change.fontScale = 0;
        if (!theme.isEmpty()) {
            change.uiMode = theme.equals("light") ? Configuration.UI_MODE_NIGHT_NO : Configuration.UI_MODE_NIGHT_YES;
        }
        LocaleList language = language(base);
        if (language != null) change.setLocales(language);
        super.attachBaseContext(base);
        applyOverrideConfiguration(change);
    }

    /** The language that's chosen in the app, where Android itself can't do that yet. Null leaves it to the phone. */
    static LocaleList language(Context context) {
        String tag = Build.VERSION.SDK_INT < 33 ? Store.get(context).text(Store.LANGUAGE, "") : "";
        return tag.isEmpty() ? null : new LocaleList(Locale.forLanguageTag(tag));
    }

    /** For everything that isn't the main window but shows words, too. */
    static Context speaking(Context base) {
        LocaleList language = language(base);
        if (language == null) return base;
        Configuration change = new Configuration(base.getResources().getConfiguration());
        change.setLocales(language);
        return base.createConfigurationContext(change);
    }

    /** SwarmUI's fields in the language of the app. For English that's nothing, as SwarmUI speaks that itself. */
    static Words fields(Context context) {
        try (java.io.InputStream in = context.getResources().openRawResource(R.raw.fields)) {
            return Words.read(in);
        } catch (java.io.IOException e) {
            return Words.NONE;
        }
    }

    void speak() {
        swarm.speak(swarm.store.is(Store.ENGLISH_FIELDS, false) ? Words.NONE : fields(this));
    }

    /** Those that are there. Android sometimes ends the old one only when the new one is there already. */
    static final java.util.Set<Object> ALIVE = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Override
    protected void onCreate(Bundle saved) {
        if (Store.get(this).text(Store.THEME, "").equals("black")) setTheme(R.style.Theme_SwarmUI_Black);
        super.onCreate(saved);
        ALIVE.add(this);
        swarm = Swarm.get(this);
        speak();
        edgeToEdge();
        root = new LinearLayout(this);
        frame = new FrameLayout(this);
        bar = new LinearLayout(this);
        bar.setBackgroundColor(Store.get(this).text(Store.THEME, "").equals("black") ? Color.BLACK : getColor(R.color.bar));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            edges = Sheet.edges(insets);
            boolean typing = Build.VERSION.SDK_INT >= 30 ? insets.isVisible(WindowInsets.Type.ime()) : edges[3] > Ui.dp(this, 120);
            pad(typing);
            if (current != null) current.edged();
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        FrameLayout all = new FrameLayout(this);
        all.addView(root, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        lock = new Lock(this, all);
        setContentView(all);
        tabs[CREATE] = new CreatePage(this);
        tabs[GALLERY] = new GalleryPage(this);
        tabs[MODELS] = new ModelsPage(this, null, null);
        tabs[SERVER] = new ServerPage(this);
        tab = saved == null ? CREATE : saved.getInt("tab", CREATE);
        if (saved != null) swarm.restore(saved.getString("server"), saved.getString("written"));
        swarm.watch(this);
        arrange();
        show();
        if (swarm.store.servers().isEmpty()) open(new ConnectPage(this, null, null));
        if (saved == null) arrived(getIntent());
    }

    /** A phone that lies on its side has no height to give away, so the buttons go to the side. A tablet has width to give away then. */
    private boolean aside() {
        Configuration screen = getResources().getConfiguration();
        return screen.screenHeightDp < 480 || screen.screenWidthDp >= 720 && screen.screenWidthDp > screen.screenHeightDp;
    }

    /** Not even that much height that the buttons could sit together. */
    private boolean low() {
        return getResources().getConfiguration().screenHeightDp < 480;
    }

    private void arrange() {
        boolean aside = aside();
        root.removeAllViews();
        root.setOrientation(aside ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        bar.setOrientation(aside ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        if (aside) {
            root.addView(bar, new LinearLayout.LayoutParams(Ui.WRAP, Ui.FULL));
            root.addView(frame, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        } else {
            root.addView(frame, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
            root.addView(bar, Ui.wide());
        }
        bar();
    }

    private void edgeToEdge() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 28) {
            // Also next to a camera hole. What's important keeps away from it, see edges
            WindowManager.LayoutParams window = getWindow().getAttributes();
            window.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(window);
        }
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        edgeColors(false);
    }

    /** Dark or light clock and buttons, to match what's behind them. */
    private void edgeColors(boolean dark) {
        boolean night = dark || (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (Build.VERSION.SDK_INT >= 30) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(night ? 0 : light, light);
        } else {
            old(night);
        }
    }

    @SuppressWarnings("deprecation") // Before Android 11 there's no other way
    private void old(boolean night) {
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!night) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        if (bare) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private boolean bare;

    /** The phone's own bars, for looking at a picture and nothing else. A swipe from the edge shows them for a moment in any case. */
    void bars(boolean show) {
        if (bare != show) return;
        bare = !show;
        if (Build.VERSION.SDK_INT < 30) {
            edgeColors(current != null && current.dark());
            return;
        }
        WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
        if (controller == null) return;
        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (show) controller.show(WindowInsets.Type.systemBars());
        else controller.hide(WindowInsets.Type.systemBars());
    }

    private void pad(boolean typing) {
        boolean whole = current != null && current.whole();
        boolean withBar = stack.isEmpty() && !typing;
        Ui.show(bar, withBar);
        boolean aside = aside();
        if (aside) bar.setPadding(edges[0], edges[1], 0, edges[3]);
        else bar.setPadding(edges[0], 0, edges[2], edges[3]);
        if (whole) frame.setPadding(0, 0, 0, 0);
        else if (aside) frame.setPadding(withBar ? 0 : edges[0], edges[1], edges[2], edges[3]);
        else frame.setPadding(edges[0], edges[1], edges[2], withBar ? 0 : edges[3]);
    }

    int[] edges() {
        return edges;
    }

    // ---- Pages ----

    private void bar() {
        bar.removeAllViews();
        int[] icons = {R.drawable.ic_create, R.drawable.ic_gallery, R.drawable.ic_models, R.drawable.ic_server};
        int[] names = {R.string.tab_create, R.string.tab_gallery, R.string.tab_models, R.string.tab_server};
        for (int i = 0; i < 4; i++) {
            int which = i;
            boolean on = tab == i;
            LinearLayout button = Ui.column(this);
            button.setGravity(Gravity.CENTER);
            button.setMinimumHeight(Ui.dp(this, 60));
            ImageView icon = Ui.icon(this, icons[i], on ? R.color.on_accent : R.color.quiet);
            if (on) icon.setBackground(Ui.shape(this, R.color.accent, 16));
            button.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 30)));
            TextView name = Ui.oneLine(Ui.text(this, getString(names[i]), 12, on ? R.color.ink : R.color.quiet));
            name.setGravity(Gravity.CENTER);
            button.addView(name, Ui.below(this, 3));
            button.setBackground(Ui.tappable(this, 0, 16));
            button.setSelected(on);
            button.setContentDescription(getString(names[i]));
            Ui.role(button);
            button.setOnClickListener(v -> go(which));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            if (low()) params = new LinearLayout.LayoutParams(Ui.dp(this, 88), 0, 1);
            else if (aside()) params = new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 84));
            bar.addView(button, params);
        }
    }

    void go(int which) {
        while (!stack.isEmpty()) drop();
        tab = which;
        bar();
        show();
    }

    CreatePage create() {
        return (CreatePage) tabs[CREATE];
    }

    void open(Page page) {
        stack.add(page);
        show();
    }

    /** Leaves the page that's on top. */
    void back() {
        if (stack.isEmpty()) return;
        drop();
        show();
    }

    void close(Page page) {
        if (stack.remove(page)) {
            if (current == page) {
                page.hidden();
                current = null;
            }
            show();
        }
    }

    private void drop() {
        Page gone = stack.remove(stack.size() - 1);
        if (gone == current) {
            gone.hidden();
            current = null;
        }
    }

    private void show() {
        Page next = stack.isEmpty() ? tabs[tab] : stack.get(stack.size() - 1);
        if (current != null && current != next) {
            Ui.keyboard(root, false);
            current.hidden();
        }
        current = next;
        View view = next.view();
        if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
        frame.removeAllViews();
        frame.addView(view, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        pad(false);
        edgeColors(next.dark());
        root.requestApplyInsets();
        backing(!stack.isEmpty() || tab != CREATE);
        next.shown();
    }

    Page current() {
        return current;
    }

    private void backing(boolean needed) {
        if (Build.VERSION.SDK_INT < 33) return;
        if (needed && backing == null) {
            OnBackInvokedCallback callback = this::pressedBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            backing = callback;
        } else if (!needed && backing != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) backing);
            backing = null;
        }
    }

    private void pressedBack() {
        if (lock.closed()) {
            // What's under the lock stays as it is
            moveTaskToBack(true);
            return;
        }
        if (current != null && current.back()) return;
        if (!stack.isEmpty()) back();
        else if (tab != CREATE) go(CREATE);
        // As newer Android versions do it by themselves. Closing it would forget the prompt, and that's for swiping it away
        else moveTaskToBack(true);
    }

    @Override
    @SuppressWarnings("deprecation")
    @SuppressLint("GestureBackNavigation") // Only for Android 12 and older, the newer ones have the callback above
    public void onBackPressed() {
        pressedBack();
    }

    // ---- Life ----

    @Override
    protected void onStart() {
        super.onStart();
        GenerateService.seen = true;
        lock.started();
        swarm.visible(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lock.resumed();
    }

    @Override
    public void onWindowFocusChanged(boolean now) {
        super.onWindowFocusChanged(now);
        if (now) lock.phoneOpen();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // When it's closed, Android can take its time until it's stopped, and somebody could open it anew before that
        if (isFinishing()) lock.stopped();
    }

    @Override
    protected void onStop() {
        super.onStop();
        GenerateService.seen = false;
        swarm.visible(false);
        swarm.save();
        // Another theme or language only makes everything anew
        if (!isChangingConfigurations()) lock.stopped();
    }

    @Override
    public void startActivityForResult(Intent intent, int request, Bundle options) {
        super.startActivityForResult(intent, request, options);
        // Not before, there may be no app for it
        if (request != Lock.REQUEST && lock != null) lock.sends();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ALIVE.remove(this);
        Sheet.forget(this);
        swarm.unwatch(this);
        if (current != null) current.hidden();
        current = null;
        // Closed for good, so nothing of what was looked at stays behind
        // A moment later, because when it's opened anew the old one can go before the new one comes
        if (isFinishing()) Work.MAIN.postDelayed(() -> {
            if (ALIVE.isEmpty()) swarm.closed();
        }, 1000);
        if (isFinishing() && !swarm.generating() && !swarm.store.is(Store.KEEP_PICTURES, false)) Work.quietly(Pictures.get(this)::closed);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        // This stays in the phone's memory, Android doesn't write it anywhere
        if (swarm.server != null && swarm.fields != null) {
            String written = swarm.choice.write(swarm.fields, true).toString();
            if (written.length() < 200_000) {
                out.putString("server", swarm.server.id);
                out.putString("written", written);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        for (Page page : tabs) page.resized();
        for (Page page : stack) page.resized();
        arrange();
        show();
    }

    @Override
    public void news(int what) {
        if (current != null) current.news(what);
        if ((what & (Swarm.STATUS | Swarm.ITEMS)) != 0) {
            boolean on = swarm.generating() && swarm.store.is(Store.KEEP_ON, false);
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    // ---- Things that come from outside ----

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        arrived(intent);
    }

    /** Another app has sent a picture or a text here. */
    @SuppressWarnings("deprecation") // The new getParcelableExtra is only there since Android 13, and has had its own troubles there
    private void arrived(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        intent.setAction(Intent.ACTION_MAIN);
        if (uri != null) {
            Work.run(() -> {
                // First, as nothing of that is left in the copy that goes to the server
                String metadata = Inputs.metadata(this, uri);
                return new Object[]{Inputs.take(this, uri), metadata};
            }, got -> received((Media) got[0], (String) got[1]), e -> {
                if (e.getCause() instanceof Inputs.Telling) received(((Inputs.Telling) e.getCause()).media, null);
                else Ui.say(this, R.string.cant_read_file);
            });
        } else if (text != null && Source.model(text) && !swarm.store.servers().isEmpty()) {
            open(new DownloadPage(this, null, text));
        } else if (text != null && !text.trim().isEmpty()) {
            go(CREATE);
            create().prompt(text.trim());
        }
    }

    private void received(Media media, String metadata) {
        if (media.width == 0) {
            // The app offers itself for pictures only, but nobody has to keep to that
            Work.quietly(() -> media.file.delete());
            new Sheet(this).title(getString(R.string.only_pictures)).words(getString(R.string.only_pictures_words)).show();
            return;
        }
        Sheet sheet = new Sheet(this).title(getString(R.string.what_with_picture));
        sheet.item(R.drawable.ic_image, R.string.use_as_init, () -> create().init(media));
        sheet.item(R.drawable.ic_attach, R.string.use_in_prompt, () -> create().attach(media));
        if (metadata != null) sheet.item(R.drawable.ic_reuse, R.string.reuse_settings, () -> create().reuse(Meta.read(metadata)));
        sheet.show();
    }

    /** Lets the user pick a file. kind is a type like "image/*". */
    void pick(String kind, Consumer<Uri> then) {
        picked = then;
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33 && kind.equals("image/*")) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES).setType(kind);
        } else {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(kind);
        }
        try {
            startActivityForResult(intent, PICK);
        } catch (ActivityNotFoundException e) {
            Ui.say(this, R.string.no_file_picker);
        }
    }

    /** Switches the app lock on or off, once the phone knows that it's its owner. */
    void lock(boolean on, Runnable then) {
        lock.confirm(good -> {
            if (good) {
                swarm.store.set(Store.LOCK, on);
                lock.hide();
            }
            then.run();
        });
    }

    boolean locked() {
        return lock != null && lock.closed();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Lock.REQUEST) {
            lock.answered(result == RESULT_OK);
            return;
        }
        Consumer<Uri> then = picked;
        picked = null;
        if (request == PICK && result == RESULT_OK && data != null && data.getData() != null && then != null) then.accept(data.getData());
    }

    void ask(String permission, Consumer<Boolean> then) {
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            then.accept(true);
            return;
        }
        asked = then;
        requestPermissions(new String[]{permission}, ASK);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        Consumer<Boolean> then = asked;
        asked = null;
        if (request == ASK && then != null) then.accept(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED);
    }

    /** Once, when it first makes sense: may it say when it's done? */
    void askForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || swarm.store.is("askedNotify", false)) return;
        swarm.store.set("askedNotify", true);
        ask(Manifest.permission.POST_NOTIFICATIONS, granted -> { });
    }

    void language(String tag) {
        swarm.store.set(Store.LANGUAGE, tag);
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(LocaleManager.class).setApplicationLocales(tag.isEmpty() ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(tag));
        } else {
            recreate();
        }
    }
}

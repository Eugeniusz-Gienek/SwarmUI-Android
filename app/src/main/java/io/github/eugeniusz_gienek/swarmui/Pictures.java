package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Gets pictures from the server and keeps them for a while, in memory and as files. */
final class Pictures {
    private static final long MOST = 500L << 20;
    @SuppressLint("StaticFieldLeak") // It's the application's own context
    private static Pictures only;

    private final Context context;
    private final File folder;
    private final LruCache<String, Bitmap> memory;
    /** Whoever comes last is served first: that's what's on the screen while somebody scrolls. */
    private final ExecutorService workers = new ThreadPoolExecutor(5, 5, 20, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>() {
        @Override
        public boolean offer(Runnable run) {
            return offerFirst(run);
        }
    }, run -> new Thread(run, "pictures"));

    static synchronized Pictures get(Context context) {
        if (only == null) only = new Pictures(context.getApplicationContext());
        return only;
    }

    private Pictures(Context context) {
        this.context = context;
        folder = new File(context.getCacheDir(), "pictures");
        memory = new LruCache<String, Bitmap>((int) Math.min(192 << 20, Runtime.getRuntime().maxMemory() / 4)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        // Whatever the last time has left behind, because Android has ended the app without asking
        if (Store.get(context).is(Store.KEEP_PICTURES, false)) Work.quietly(this::tidy);
        else forget(false);
    }

    /** The app was closed. If it's open again already, or still, it needs all of that. */
    void closed() {
        if (MainActivity.ALIVE.isEmpty()) forget(true);
    }

    /** Removes everything that was looked at, sent to other apps, or picked for a generation and isn't wanted any more. */
    private void forget(boolean all) {
        Store store = Store.get(context);
        List<Choice> kept = new ArrayList<>();
        if (store.is(Store.REMEMBER, false)) for (Server server : store.servers()) kept.add(Choice.read(store.choice(server.id)));
        clear();
        Inputs.tidy(context, kept, all);
        File[] shared = new File(context.getCacheDir(), "shared").listFiles();
        if (shared != null) for (File file : shared) if (!file.delete()) return;
    }

    /** The oldest files go when there are too many. */
    private void tidy() {
        File[] files = folder.listFiles();
        if (files == null) return;
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        long total = 0;
        for (File file : files) {
            total += file.length();
            if (total > MOST && !file.delete()) return;
        }
    }

    long size() {
        long total = 0;
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) total += file.length();
        return total;
    }

    void clear() {
        memory.evictAll();
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) if (!file.delete()) return;
    }

    private static String name(String text) {
        try {
            StringBuilder name = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8))) name.append(String.format(Locale.ROOT, "%02x", b));
            return name.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Where a file from the server ends up on the phone. */
    private File place(Api api, String address) {
        return new File(folder, name(api.site.base + "|" + api.user + "|" + address));
    }

    /**
     * Gets a file, from the phone if it's there already. Blocks.
     *
     * @param address what comes after the server's address, or a data: URL
     */
    File fetch(Api api, String address, Http.Call call, Http.Progress progress) throws IOException {
        File file = place(api, address);
        if (file.isFile() && file.length() > 0) {
            // Still wanted, so it isn't the oldest
            if (!file.setLastModified(System.currentTimeMillis())) android.util.Log.d("SwarmUI", "Can't touch a file");
            return file;
        }
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No room for pictures");
        File part = new File(folder, file.getName() + "." + Thread.currentThread().getId() + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            if (address.startsWith("data:")) {
                byte[] bytes = Generator.bytes(address);
                if (bytes == null) throw new Trouble(Trouble.Kind.NOT_FOUND, "Not a picture");
                out.write(bytes);
            } else {
                Http.Answer answer = Http.get(api.site, address, call, out, progress);
                Trouble trouble = Http.judge(api.site, answer);
                if (trouble != null) throw trouble;
            }
        } catch (IOException e) {
            Files.deleteIfExists(part.toPath());
            throw e;
        }
        if (!part.renameTo(file)) throw new IOException("Can't keep " + file);
        return file;
    }

    /** What to ask the server for. src is what a generation says, or already an address. */
    static String address(Api api, String src) {
        return src.startsWith("data:") ? src : api.address(src);
    }

    /** A small version, for lists. SwarmUI makes them itself. */
    static String small(Api api, String src) {
        if (src.startsWith("data:")) return src;
        String address = api.address(src);
        return address.contains("?") ? address : address + "?preview=true";
    }

    /** Puts a picture into a view, as soon as it's there and if the view still wants it. */
    void show(ImageView view, Api api, String address, int size, Consumer<Boolean> then) {
        String key = address == null || api == null ? null : api.site.base + address.hashCode() + "|" + address.length() + "|" + size;
        if (key != null && key.equals(view.getTag(R.id.picture)) && view.getDrawable() != null) return;
        view.setTag(R.id.picture, key);
        Bitmap there = key == null ? null : memory.get(key);
        view.setImageBitmap(there);
        if (key == null || there != null) {
            if (then != null) then.accept(there != null);
            return;
        }
        workers.execute(() -> {
            if (!key.equals(view.getTag(R.id.picture))) return;
            Bitmap bitmap = null;
            try {
                bitmap = decode(fetch(api, address, null, null), size);
            } catch (IOException e) {
                android.util.Log.d("SwarmUI", "No picture: " + e.getClass().getSimpleName());
            }
            Bitmap result = bitmap;
            if (result != null) memory.put(key, result);
            Work.MAIN.post(() -> {
                if (!key.equals(view.getTag(R.id.picture))) return;
                if (result == null) view.setTag(R.id.picture, null);
                view.setImageBitmap(result);
                if (then != null) then.accept(result != null);
            });
        });
    }

    /** Reads a picture, not larger than it has to be. Null if it isn't one. */
    static Bitmap decode(File file, int size) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        if (options.outWidth <= 0) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= size) options.inSampleSize *= 2;
        try {
            return BitmapFactory.decodeFile(file.getPath(), options);
        } catch (OutOfMemoryError e) {
            options.inSampleSize *= 4;
            return BitmapFactory.decodeFile(file.getPath(), options);
        }
    }

    /** One more is done. If wanted, it goes to the phone's gallery right away. */
    void finished(Generator.Item item) {
        Swarm swarm = Swarm.get(context);
        if (!swarm.store.is(Store.AUTO_SAVE, false) || swarm.api == null) return;
        Api api = swarm.api;
        workers.execute(() -> {
            try {
                Saved.save(context, fetch(api, address(api, item.src), null, null), Saved.name(item.src), swarm.store.is(Store.SAVE_BARE, false));
            } catch (IOException e) {
                // Names of files have a piece of the prompt in them, and Android's log isn't the place for that
                android.util.Log.w("SwarmUI", "Couldn't save by itself: " + e.getClass().getSimpleName());
                Work.MAIN.post(() -> Ui.say(context, context.getString(R.string.not_saved, e.getMessage())));
            }
        });
    }
}

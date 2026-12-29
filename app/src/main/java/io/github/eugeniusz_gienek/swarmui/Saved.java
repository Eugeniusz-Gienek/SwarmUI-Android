package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Strip;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/** Puts pictures into the phone's own gallery, and gets them ready for other apps. */
final class Saved {
    static final String FOLDER = "SwarmUI";
    /** The id of the trouble when the prompt can't be taken out. */
    static final String STAYS = "stays";

    private Saved() {
    }

    /** Up to Android 9 the phone has to be asked first. */
    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT >= 29 || context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** What a file is called on the phone. */
    static String name(String src) {
        if (src.startsWith("data:")) {
            String type = src.substring(5, Math.max(5, src.indexOf(';')));
            return new SimpleDateFormat("yyyy-MM-dd HH-mm-ss-SSS", Locale.ROOT).format(new Date()) + "." + ending(type);
        }
        String name = src.substring(src.lastIndexOf('/') + 1);
        int query = name.indexOf('?');
        return (query > 0 ? name.substring(0, query) : name).replaceAll("[\\\\:*?\"<>|]", "_");
    }

    private static String ending(String mime) {
        switch (mime) {
            case "image/jpeg":
            case "image/jpg": return "jpg";
            case "audio/mpeg":
            case "audio/mp3": return "mp3";
            default: return mime.substring(mime.indexOf('/') + 1);
        }
    }

    static String mime(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        String end = low.substring(low.lastIndexOf('.') + 1);
        switch (end) {
            case "jpg":
            case "jpeg": return "image/jpeg";
            case "mp3": return "audio/mpeg";
            case "mov": return "video/quicktime";
            case "html": return "text/html";
            case "webm":
            case "mp4": return "video/" + end;
            case "wav":
            case "ogg":
            case "aac":
            case "flac": return "audio/" + end;
            default: return "image/" + end;
        }
    }

    /**
     * Copies a file into the phone's gallery. Blocks.
     *
     * @param bare without the prompt, neither inside nor in the name
     */
    static Uri save(Context context, File file, String name, boolean bare) throws IOException {
        if (!bare) return save(context, file, name);
        File copy = bare(context, file, name, context.getCacheDir());
        try {
            return save(context, copy, new SimpleDateFormat("yyyy-MM-dd HH-mm-ss-SSS", Locale.ROOT).format(new Date()) + copy.getName().substring(copy.getName().lastIndexOf('.')));
        } finally {
            Files.deleteIfExists(copy.toPath());
        }
    }

    /** The picture and nothing but the picture, with a name that says nothing. */
    private static File bare(Context context, File file, String name, File folder) throws IOException {
        String sort = Api.sort(name), called = sort + "-" + UUID.randomUUID().toString().substring(0, 8);
        if (Strip.knows(file)) {
            File to = new File(folder, called + name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT));
            try {
                Strip.clean(file, to);
                return to;
            } catch (IOException | RuntimeException e) {
                throw stays(context);
            }
        }
        if (!sort.equals("image")) throw stays(context);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inMutable = true;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), options);
        if (bitmap == null) throw new IOException("Not a picture");
        boolean png = bitmap.hasAlpha() || name.toLowerCase(Locale.ROOT).endsWith(".png");
        if (png) flat(bitmap);
        File to = new File(folder, called + (png ? ".png" : ".jpg"));
        try (OutputStream out = new FileOutputStream(to)) {
            bitmap.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 95, out);
        }
        return to;
    }

    private static Trouble stays(Context context) {
        Trouble trouble = new Trouble(Trouble.Kind.SWARM, context.getString(R.string.cant_strip));
        trouble.id = STAYS;
        return trouble;
    }

    /**
     * SwarmUI can also hide the settings in the pixels: "stealth metadata", in the last bit of the colors or of the transparency. So the last
     * bit gets the same as the one before, which nobody can see.
     */
    private static void flat(Bitmap bitmap) {
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int[] row = new int[width];
        int least = 255;
        if (bitmap.hasAlpha()) for (int y = 0; y < height; y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int one : row) least = Math.min(least, one >>> 24);
        }
        int full = least >= 254 ? 0xff000000 : 0;
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) row[x] = row[x] & 0xfefefefe | row[x] >>> 1 & 0x01010101 | full;
            bitmap.setPixels(row, 0, width, 0, y, width, 1);
        }
        if (full != 0) bitmap.setHasAlpha(false);
    }

    private static Uri save(Context context, File file, String name) throws IOException {
        String mime = mime(name), sort = Api.sort(name);
        String place = sort.equals("video") ? Environment.DIRECTORY_MOVIES : sort.equals("audio") ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_PICTURES;
        if (Build.VERSION.SDK_INT < 29) return old(context, file, name, mime, place);
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, place + "/" + FOLDER);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri where = sort.equals("video") ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : sort.equals("audio") ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri uri = resolver.insert(where, values);
        if (uri == null) throw new IOException("The phone's gallery doesn't take it");
        try (InputStream in = new FileInputStream(file); OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("The phone's gallery doesn't take it");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        } catch (IOException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        values.clear();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return uri;
    }

    @SuppressWarnings("deprecation") // Only there up to Android 9
    private static Uri old(Context context, File file, String name, String mime, String place) throws IOException {
        File folder = new File(Environment.getExternalStoragePublicDirectory(place), FOLDER);
        // Right after somebody has allowed it, Android needs a moment until the storage is really there
        for (int n = 0; !folder.isDirectory() && !folder.mkdirs(); n++) {
            if (n == 20) throw new IOException("Can't make " + folder);
            android.os.SystemClock.sleep(150);
        }
        File to = new File(folder, name);
        int dot = name.lastIndexOf('.');
        for (int n = 2; to.exists(); n++) to = new File(folder, name.substring(0, dot) + " (" + n + ")" + name.substring(dot));
        Files.copy(file.toPath(), to.toPath());
        MediaScannerConnection.scanFile(context, new String[]{to.getPath()}, new String[]{mime}, null);
        return Uri.fromFile(to);
    }

    /**
     * A copy with a proper name, where another app may read it.
     *
     * @param bare without the prompt and all the settings that SwarmUI writes into its pictures
     */
    static Uri forOthers(Context context, File file, String name, boolean bare) throws IOException {
        File folder = new File(context.getCacheDir(), "shared");
        File[] old = folder.listFiles();
        // Whoever got one yesterday has read it by now
        if (old != null) for (File one : old) if (System.currentTimeMillis() - one.lastModified() > 86_400_000L) Files.deleteIfExists(one.toPath());
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Can't make " + folder);
        if (bare) return Shared.uri(context, bare(context, file, name, folder));
        File to = new File(folder, name);
        Files.copy(file.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return Shared.uri(context, to);
    }
}

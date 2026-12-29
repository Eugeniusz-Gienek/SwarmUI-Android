package io.github.eugeniusz_gienek.swarmui;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.OpenableColumns;

import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Strip;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.zip.InflaterInputStream;

/**
 * Pictures and other files on their way from the phone to SwarmUI. Phones write into them where and when they were taken, and with what.
 * That's nobody's business there, so it stays on the phone.
 */
final class Inputs {
    /** Longer than that only makes the way to the server longer. */
    private static final int LONGEST = 4096;

    private Inputs() {
    }

    private static File folder(Context context) throws IOException {
        File folder = new File(context.getFilesDir(), "inputs");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Can't make " + folder);
        return folder;
    }

    /** What was picked since the app was started. */
    private static final Set<String> NEW = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static File fresh(Context context, String ending) throws IOException {
        String name = UUID.randomUUID() + "." + ending;
        NEW.add(name);
        return new File(folder(context), name);
    }

    /**
     * Throws away the copies of what was picked, except for what should be there again the next time. Blocks.
     *
     * @param all false for only what the last time has left behind. Somebody may have sent a picture here already
     */
    static void tidy(Context context, Collection<Choice> kept, boolean all) {
        Set<File> used = new HashSet<>();
        for (Choice choice : kept) for (Media media : choice.allMedia()) if (media.file != null) used.add(media.file);
        File[] files = new File(context.getFilesDir(), "inputs").listFiles();
        if (files != null) for (File file : files) if (!used.contains(file) && (all || !NEW.contains(file.getName())) && !file.delete()) return;
    }

    /** The file could only go with everything that's written into it. That's for the user to decide. */
    static final class Telling extends IOException {
        final transient Media media;

        Telling(Media media, Throwable why) {
            super(why);
            this.media = media;
        }
    }

    private static File copy(Context context, Uri uri) throws IOException {
        File file = fresh(context, "in");
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Nothing there");
            Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (SecurityException e) {
            throw new IOException(e);
        }
        return file;
    }

    private static String nameOf(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (RuntimeException e) {
            // Some apps don't know the question
        }
        String last = uri.getLastPathSegment();
        return last == null ? "file" : last.substring(last.lastIndexOf('/') + 1);
    }

    /** Copies what somebody has picked. Blocks. */
    static Media take(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String name = nameOf(resolver, uri), type = resolver.getType(uri);
        if (type == null) type = Saved.mime(name);
        File file = copy(context, uri);
        // Some apps don't say that it's a picture, so it's worth a look
        BitmapFactory.Options look = new BitmapFactory.Options();
        look.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), look);
        if (type.startsWith("image/") || look.outWidth > 0) return picture(context, file, name);
        File bare = fresh(context, "bare");
        try {
            if (!Strip.knows(file)) throw new IOException("Another kind of file");
            Strip.clean(file, bare);
        } catch (IOException | RuntimeException e) {
            throw new Telling(new Media(file, null, type, name, 0, 0), e);
        }
        Files.deleteIfExists(file.toPath());
        return new Media(bare, null, type, name, 0, 0);
    }

    /** Makes a picture fit for sending: the right way up, not huge, and in a format that SwarmUI can read. */
    static Media picture(Context context, File file, String name) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        String mime = options.outMimeType;
        int width = options.outWidth, height = options.outHeight;
        Matrix matrix = new Matrix();
        if (width <= 0) throw new IOException("Not a picture");
        try {
            upright(matrix, new ExifInterface(file.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL));
        } catch (IOException e) {
            // No such information, so it's the right way up
        }
        boolean known = "image/png".equals(mime) || "image/jpeg".equals(mime) || "image/webp".equals(mime);
        if (known && matrix.isIdentity() && Math.max(width, height) <= LONGEST) {
            try {
                File bare = fresh(context, mime.substring(6));
                Files.write(bare.toPath(), Strip.photo(Files.readAllBytes(file.toPath())));
                BitmapFactory.decodeFile(bare.getPath(), options);
                if (options.outWidth == width && options.outHeight == height) {
                    Files.deleteIfExists(file.toPath());
                    return new Media(bare, null, mime, name, width, height);
                }
            } catch (IOException e) {
                // Something odd is in there, but painting it anew always works
            }
        }
        Bitmap bitmap = Pictures.decode(file, LONGEST);
        if (bitmap == null) throw new IOException("Not a picture");
        float by = Math.min(1f, (float) LONGEST / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        matrix.postScale(by, by);
        if (!matrix.isIdentity()) {
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        }
        Media media = write(context, bitmap, name);
        Files.deleteIfExists(file.toPath());
        return media;
    }

    static Media write(Context context, Bitmap bitmap, String name) throws IOException {
        boolean clear = bitmap.hasAlpha();
        File file = fresh(context, clear ? "png" : "jpg");
        try (OutputStream out = new FileOutputStream(file)) {
            bitmap.compress(clear ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 95, out);
        }
        return new Media(file, null, clear ? "image/png" : "image/jpeg", name, bitmap.getWidth(), bitmap.getHeight());
    }

    /** Phones turn pictures only on paper. Some cameras for selfies also mirror them like that. */
    private static void upright(Matrix matrix, int orientation) {
        switch (orientation) {
            case ExifInterface.ORIENTATION_TRANSPOSE:
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270);
                break;
            default:
        }
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
            case ExifInterface.ORIENTATION_TRANSPOSE:
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.postScale(-1, 1);
                break;
            default:
        }
    }

    /** The same for a picture that's just been picked. */
    static String metadata(Context context, Uri uri) throws IOException {
        File file = copy(context, uri);
        try {
            return metadata(file);
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    /** What SwarmUI has written into a picture about how it was made. Null if there's nothing. */
    static String metadata(File file) {
        try {
            String text = png(file);
            if (text != null) return text;
            String comment = new ExifInterface(file.getPath()).getAttribute(ExifInterface.TAG_USER_COMMENT);
            if (comment == null) return null;
            int at = comment.indexOf('{');
            if (at >= 0 && comment.contains("sui_image_params")) return comment.substring(at);
            // "UNICODE" and then two bytes for each letter
            byte[] raw = comment.getBytes(StandardCharsets.ISO_8859_1);
            for (Charset charset : new Charset[]{StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE}) {
                for (int skip : new int[]{0, 8}) {
                    if (raw.length <= skip) continue;
                    String read = new String(raw, skip, raw.length - skip, charset);
                    if (read.contains("sui_image_params") && read.indexOf('{') >= 0) return read.substring(read.indexOf('{'));
                }
            }
            return null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** PNGs have it in a piece of text called "parameters". */
    private static String png(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new FileInputStream(file)))) {
            if (in.readLong() != 0x89504E470D0A1A0AL) return null;
            while (true) {
                int length = in.readInt();
                byte[] type = new byte[4];
                in.readFully(type);
                String name = new String(type, StandardCharsets.ISO_8859_1);
                if (name.equals("IEND") || length < 0) return null;
                if (!name.endsWith("EXt") && !name.equals("tEXt") || length > 16 << 20) {
                    for (long left = length + 4L; left > 0; ) {
                        long skipped = in.skip(left);
                        if (skipped <= 0) return null;
                        left -= skipped;
                    }
                    continue;
                }
                byte[] data = new byte[length];
                in.readFully(data);
                in.readInt();
                String text = text(name, data);
                if (text != null) return text;
            }
        } catch (EOFException e) {
            return null;
        }
    }

    private static String text(String chunk, byte[] data) throws IOException {
        int zero = 0;
        while (zero < data.length && data[zero] != 0) zero++;
        if (!new String(data, 0, zero, StandardCharsets.ISO_8859_1).equalsIgnoreCase("parameters")) return null;
        int at = zero + 1;
        if (chunk.equals("tEXt")) return new String(data, at, data.length - at, StandardCharsets.UTF_8);
        if (chunk.equals("zTXt")) return unpack(data, at + 1);
        boolean packed = data[at] == 1;
        at += 2;
        // Two more names that nobody fills in
        for (int n = 0; n < 2; n++) {
            while (at < data.length && data[at] != 0) at++;
            at++;
        }
        return packed ? unpack(data, at) : new String(data, at, data.length - at, StandardCharsets.UTF_8);
    }

    private static String unpack(byte[] data, int from) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (InputStream in = new InflaterInputStream(new java.io.ByteArrayInputStream(data, from, data.length - from))) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0 && out.size() < 16 << 20; ) out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }
}

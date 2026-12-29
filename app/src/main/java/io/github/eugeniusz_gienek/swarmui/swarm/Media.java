package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;

/** A picture, sound or video that goes into a generation. It's either a file on the phone or one that the server has already. */
public final class Media {
    /** On the phone, or null. */
    public final File file;
    /** The server's own path ("raw/2026-12-29/1.png"), or null. */
    public final String path;
    public final String mime, name;
    public final int width, height;

    public Media(File file, String path, String mime, String name, int width, int height) {
        this.file = file;
        this.path = path;
        this.mime = mime;
        this.name = name;
        this.width = width;
        this.height = height;
    }

    /** The server takes only paths that start like this. */
    public static boolean usable(String path) {
        return path.startsWith("inputs/") || path.startsWith("raw/") || path.startsWith("Starred/");
    }

    public boolean there() {
        return path != null || file != null && file.isFile();
    }

    /** What's sent: the path, or the whole file. */
    String value() throws IOException {
        if (path != null) return path;
        byte[] all = Files.readAllBytes(file.toPath());
        // It's done when it's picked already. But this is the only way out, so whatever comes here goes without the place where it was taken
        if (mime.equals("image/jpeg") || mime.equals("image/png") || mime.equals("image/webp")) all = Strip.photo(all);
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(all);
    }

    JSONObject write() {
        return Json.of("file", file == null ? null : file.getPath(), "path", path, "mime", mime, "name", name, "width", width, "height", height);
    }

    static Media read(JSONObject o) {
        if (o == null) return null;
        String file = Json.text(o, "file");
        return new Media(file == null ? null : new File(file), Json.text(o, "path"), Json.text(o, "mime", ""), Json.text(o, "name", ""),
                o.optInt("width"), o.optInt("height"));
    }
}

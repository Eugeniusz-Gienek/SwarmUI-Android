package io.github.eugeniusz_gienek.swarmui;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The pictures for the screensaver. They're copies without the prompt, in the app's own storage, until somebody removes them. */
final class Dreams {
    private Dreams() {
    }

    private static File folder(Context context) {
        return new File(context.getNoBackupFilesDir(), "screensaver");
    }

    /** In the order in which they were added. */
    static List<File> all(Context context) {
        File[] files = folder(context).listFiles();
        if (files == null) return new ArrayList<>();
        Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        return new ArrayList<>(Arrays.asList(files));
    }

    /**
     * Blocks.
     *
     * @param alone the ones before go
     */
    static void add(Context context, File file, String name, boolean alone) throws IOException {
        File folder = folder(context);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No room for pictures");
        List<File> before = all(context);
        // First somewhere else, as the screensaver may be looking
        File bare = Saved.bare(context, file, name, context.getCacheDir());
        Files.move(bare.toPath(), new File(folder, System.currentTimeMillis() + "-" + bare.getName()).toPath());
        if (alone) for (File one : before) Files.deleteIfExists(one.toPath());
    }

    static void clear(Context context) {
        for (File file : all(context)) if (!file.delete()) return;
    }

    /** Whether this is the screensaver that's chosen in Android. False if Android doesn't tell. */
    static boolean chosen(Context context) {
        try {
            String chosen = Settings.Secure.getString(context.getContentResolver(), "screensaver_components");
            boolean on = Settings.Secure.getInt(context.getContentResolver(), "screensaver_enabled", 1) == 1;
            if (!on || chosen == null) return false;
            for (String one : chosen.split(",")) if (new ComponentName(context, Dream.class).equals(ComponentName.unflattenFromString(one))) return true;
            return false;
        } catch (SecurityException e) {
            return false;
        }
    }

    /** Only the user may choose the screensaver, so this is as far as the app can go. */
    static void settings(MainActivity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException e) {
            new Sheet(activity).title(activity.getString(R.string.no_screensaver)).words(activity.getString(R.string.no_screensaver_words))
                    .buttons(activity.getString(R.string.cancel), activity.getString(R.string.open_phone_settings), () -> activity.startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS))).show();
        }
    }
}

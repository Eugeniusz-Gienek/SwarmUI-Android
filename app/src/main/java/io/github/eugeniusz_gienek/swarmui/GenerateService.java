package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.LocaleList;
import android.os.PowerManager;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;

import java.io.IOException;

/** Keeps the connection alive while SwarmUI generates, also when the app isn't on the screen. Shows how far it is. */
public class GenerateService extends Service implements Swarm.Watcher {
    private static final String PROGRESS = "progress", DONE = "done", STOP = "stop";
    private static final int ONGOING = 1, FINISHED = 2;
    /** Whether the app is on the screen. Then nobody needs to be told that it's done. */
    static boolean seen;

    private Swarm swarm;
    private PowerManager.WakeLock awake;
    private WifiManager.WifiLock wifi;
    private long last;
    private int done;
    private Generator.Item newest;
    private int lastStart;

    static void start(Context context) {
        try {
            context.startForegroundService(new Intent(context, GenerateService.class));
        } catch (IllegalStateException e) {
            // Only from the background, where nobody can press a button. It works without, too, as long as the app is open
            android.util.Log.w("SwarmUI", "No service", e);
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        LocaleList language = MainActivity.language(base);
        if (language == null) {
            super.attachBaseContext(base);
            return;
        }
        Configuration change = new Configuration(base.getResources().getConfiguration());
        change.setLocales(language);
        super.attachBaseContext(base.createConfigurationContext(change));
    }

    @Override
    public void onCreate() {
        swarm = Swarm.get(this);
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel progress = new NotificationChannel(PROGRESS, getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW);
        progress.setShowBadge(false);
        manager.createNotificationChannel(progress);
        manager.createNotificationChannel(new NotificationChannel(DONE, getString(R.string.channel_done), NotificationManager.IMPORTANCE_DEFAULT));
        swarm.watch(this);
        // For the case that somebody forgets about it. After two hours the phone may sleep
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SwarmUI:generating");
        awake.acquire(2 * 3_600_000L);
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SwarmUI:generating");
        wifi.acquire();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        lastStart = id;
        if (intent != null && STOP.equals(intent.getAction())) {
            swarm.interrupt();
            return START_NOT_STICKY;
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ONGOING, progress(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(ONGOING, progress());
        } catch (IllegalStateException e) {
            android.util.Log.w("SwarmUI", "Not in the foreground", e);
        }
        getSystemService(NotificationManager.class).cancel(FINISHED);
        if (!swarm.generating()) Work.MAIN.postDelayed(this::maybeStop, 5000);
        return START_NOT_STICKY;
    }

    private Notification progress() {
        float all = 0;
        int busy = 0;
        Generator.Item current = null;
        for (Generator.Item item : swarm.items) {
            if (!item.busy()) continue;
            busy++;
            if (current == null || item.overall > current.overall) current = item;
        }
        if (current != null) all = current.overall;
        int left = Math.max(swarm.left(), busy);
        String text = swarm.recovering ? getString(R.string.recovering)
                : swarm.loading > 0 && current == null ? getString(R.string.loading_model)
                : left > 1 ? getResources().getQuantityString(R.plurals.still_to_come, left, left) : null;
        Notification.Builder builder = new Notification.Builder(this, PROGRESS).setSmallIcon(R.drawable.ic_note).setColor(getColor(R.color.accent))
                .setContentTitle(getString(R.string.generating)).setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS).setContentIntent(open())
                .setProgress(100, Math.round(all * 100), current == null || all == 0)
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stop), getString(R.string.stop),
                        PendingIntent.getService(this, 1, new Intent(this, GenerateService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build());
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }

    private PendingIntent open() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    private boolean allowed() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void news(int what) {
        if ((what & (Swarm.ITEMS | Swarm.STATUS | Swarm.PROBLEM)) == 0) return;
        done = 0;
        for (Generator.Item item : swarm.items) if (item.done() && item.since >= startedAt()) done++;
        for (Generator.Item item : swarm.items) {
            if (!item.done()) continue;
            newest = item;
            break;
        }
        if (!swarm.generating()) {
            // A second wish often comes right after the first
            Work.MAIN.postDelayed(this::maybeStop, 1500);
            return;
        }
        long now = System.currentTimeMillis();
        // Android drops notifications that change too often
        if (now - last < 700) return;
        last = now;
        if (allowed()) getSystemService(NotificationManager.class).notify(ONGOING, progress());
    }

    private final long created = System.currentTimeMillis();

    private long startedAt() {
        return created - 2000;
    }

    private void maybeStop() {
        if (swarm.generating()) return;
        // Not if there's a newer wish that hasn't arrived here yet
        if (stopSelfResult(lastStart)) stopForeground(true);
    }

    @Override
    public void onDestroy() {
        swarm.unwatch(this);
        if (awake.isHeld()) awake.release();
        if (wifi.isHeld()) wifi.release();
        getSystemService(NotificationManager.class).cancel(ONGOING);
        Trouble problem = swarm.problem;
        if (seen || !allowed() || !swarm.store.is(Store.NOTIFY, true) || done == 0 && problem == null) return;
        Notification.Builder builder = new Notification.Builder(this, DONE).setVisibility(Notification.VISIBILITY_PRIVATE).setSmallIcon(R.drawable.ic_note).setColor(getColor(R.color.accent)).setAutoCancel(true)
                .setContentTitle(problem != null && done == 0 ? getString(R.string.didnt_work) : getResources().getQuantityString(R.plurals.finished, done, done)).setContentIntent(open());
        if (problem != null) builder.setContentText(TroubleWords.title(this, problem));
        Api api = swarm.api;
        Generator.Item show = newest;
        NotificationManager manager = getSystemService(NotificationManager.class);
        Context context = getApplicationContext();
        // On the lock screen others can see it, too
        if (api == null || show == null || done == 0 || !swarm.store.is(Store.NOTIFY_PICTURE, false)) {
            manager.notify(FINISHED, builder.build());
            return;
        }
        Work.quietly(() -> {
            try {
                Bitmap bitmap = Pictures.decode(Pictures.get(context).fetch(api, Pictures.small(api, show.src), null, null), 512);
                if (bitmap != null) builder.setLargeIcon(bitmap).setStyle(new Notification.BigPictureStyle().bigPicture(bitmap).bigLargeIcon((Bitmap) null));
            } catch (IOException e) {
                // Then without the picture
            }
            manager.notify(FINISHED, builder.build());
        });
    }

    /** Android 15 lets this kind of service run for six hours a day. */
    @Override
    public void onTimeout(int id, int type) {
        stopSelf();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

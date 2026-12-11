package com.chargesurfer.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

public class ChargeSurferService extends Service {
    private static final String TAG = "ChargeSurfer";
    public static final String CHANNEL_ID = "charge_surfer";
    public static final int NOTIF_ID = 1;

    public static final String ACTION_REFRESH = "com.chargesurfer.app.REFRESH";
    public static final String ACTION_STOP = "com.chargesurfer.app.STOP";

    private ShellBridge shell;
    private ChargeController controller;
    private boolean registered = false;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            handleUpdate();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        shell = new ShellBridge();
        controller = new ChargeController(shell);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            // Disable and restore normal charging
            Prefs.setEnabled(this, false);
            Prefs.setSurfingHold(this, false);
            if (controller.isAvailable()) {
                controller.allowCharging();
            }
            stopForegroundCompat();
            stopSelf();
            updateTile();
            return START_NOT_STICKY;
        }

        if (!Prefs.isEnabled(this)) {
            // If not enabled, make sure we don't hold charging paused.
            Prefs.setSurfingHold(this, false);
            if (controller.isAvailable() && controller.isChargingPaused()) {
                controller.allowCharging();
            }
            stopForegroundCompat();
            stopSelf();
            updateTile();
            return START_NOT_STICKY;
        }

        startForeground(NOTIF_ID, buildNotification("Charge Surfer active", "Waiting for battery info…", R.drawable.ic_stat_idle, colorFor(ChargeController.State.IDLE)));
        registerBatteryReceiver();
        handleUpdate();
        updateTile();
        return START_STICKY;
    }

    private void handleUpdate() {
        if (!Prefs.isEnabled(this)) return;

        if (!controller.isAvailable()) {
            updateNotification("Charge Surfer · Unavailable", "PServer unavailable on this device. Can't control charging (AYN Odin firmware required).", R.drawable.ic_stat_idle, colorFor(ChargeController.State.IDLE));
            return;
        }

        int level = ChargeController.readBatteryPercent(this);
        if (level < 0) {
            updateNotification("Charge Surfer · Waiting", "Waiting for battery info…", R.drawable.ic_stat_idle, colorFor(ChargeController.State.IDLE));
            return;
        }

        boolean plugged = ChargeController.isPlugged(this);
        ChargeController.Status status = controller.applyForLevel(this, level, plugged);
        updateNotification(titleFor(status.state), status.message, iconFor(status.state), colorFor(status.state));
        Log.i(TAG, "Battery " + level + "% plugged=" + plugged + " -> " + status.message);
    }

    private String titleFor(ChargeController.State state) {
        switch (state) {
            case CHARGING: return "Charge Surfer · Charging";
            case SURFING: return "Charge Surfer · Surfing";
            case IDLE:
            default: return "Charge Surfer · On battery";
        }
    }

    private int iconFor(ChargeController.State state) {
        switch (state) {
            case CHARGING: return R.drawable.ic_stat_charging;
            case SURFING: return R.drawable.ic_stat_surfing;
            case IDLE:
            default: return R.drawable.ic_stat_idle;
        }
    }

    private int colorFor(ChargeController.State state) {
        switch (state) {
            case CHARGING: return 0xFFE8892B; // orange (active charging)
            case SURFING: return 0xFF2FA66A;  // green (surfing/holding)
            case IDLE:
            default: return 0xFF6B7C87;       // neutral
        }
    }

    private void registerBatteryReceiver() {
        if (registered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(batteryReceiver, f);
        registered = true;
    }

    private void unregisterBatteryReceiver() {
        if (!registered) return;
        try {
            unregisterReceiver(batteryReceiver);
        } catch (Exception ignored) {
        }
        registered = false;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Charge Surfer",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("Shows Charge Surfer status (charging/surfing)");
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String title, String text, int iconRes, int color) {
        Intent settingsIntent = new Intent(this, SettingsActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, ChargeSurferService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(iconRes)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(color)
                .addAction(new Notification.Action.Builder(0, "Settings", pi).build())
                .addAction(new Notification.Action.Builder(0, "Turn off", stopPi).build());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private void updateNotification(String title, String text, int iconRes, int color) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(title, text, iconRes, color));
    }

    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
    }

    private void updateTile() {
        try {
            ChargeSurferTileService.requestListeningState(this,
                    new android.content.ComponentName(this, ChargeSurferTileService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        // Keep the service/notification alive when the user swipes the app away from Recents.
        // (This is NOT the same as Force stop from Android Settings.)
        if (!Prefs.isEnabled(this)) return;

        // Immediate restart attempt (works if we're still allowed to start).
        try {
            start(getApplicationContext());
        } catch (Exception ignored) {
        }

        // Alarm backup in case the process is killed after task removal.
        try {
            Intent restart = new Intent(getApplicationContext(), ChargeSurferService.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                pi = PendingIntent.getForegroundService(getApplicationContext(), 2, restart, flags);
            } else {
                pi = PendingIntent.getService(getApplicationContext(), 2, restart, flags);
            }
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                long when = SystemClock.elapsedRealtime() + 1000;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, when, pi);
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, when, pi);
                }
            }
        } catch (Exception ignored) {
            // Best-effort; START_STICKY may still restart the service.
        }
    }

    @Override
    public void onDestroy() {
        unregisterBatteryReceiver();
        // If enabled, STOP action/disable path already handled in onStartCommand.
        // Avoid aggressive restart loops here; onTaskRemoved() + START_STICKY handle swipe-away.
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void start(Context context) {
        Intent i = new Intent(context, ChargeSurferService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(i);
        } else {
            context.startService(i);
        }
    }

    public static void stop(Context context) {
        Intent i = new Intent(context, ChargeSurferService.class).setAction(ACTION_STOP);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(i);
        } else {
            context.startService(i);
        }
    }
}

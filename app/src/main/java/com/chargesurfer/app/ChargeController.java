package com.chargesurfer.app;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.util.Log;

/**
 * Controls AYN/Odin "charging separation" using the same system knobs as OdinTools.
 * All operations go through PServerBinder (no root, no ADB).
 */
public class ChargeController {
    private static final String TAG = "ChargeSurfer";

    // System setting / sysfs keys (AYN Odin firmware)
    private static final String KEY_CHARGING_SEPARATION = "is_charging_separation";
    private static final String PATH_RESTRICT_CHARGE = "/sys/class/qcom-battery/restrict_chg";
    private static final String PATH_RESTRICT_CURRENT = "/sys/class/qcom-battery/restrict_cur";
    // Value used by OdinTools to effectively pause charging. 1000000 = unrestricted.
    private static final int CURRENT_PAUSE_MA = 1000;
    private static final int CURRENT_UNRESTRICTED_MA = 1000000;

    public enum State {
        CHARGING,   // plugged in and actively charging toward limit
        SURFING,    // at/above limit (or within buffer) while plugged in - charge separated
        IDLE        // on battery / not actively managed as charging
    }

    public static class Status {
        public final State state;
        public final String message;
        public final int level;
        public final boolean plugged;

        public Status(State state, String message, int level, boolean plugged) {
            this.state = state;
            this.message = message;
            this.level = level;
            this.plugged = plugged;
        }
    }

    private final ShellBridge shell;

    public ChargeController(ShellBridge shell) {
        this.shell = shell;
    }

    public boolean isAvailable() {
        return shell.isAvailable();
    }

    public boolean isChargingPaused() {
        boolean sep = shell.getBooleanSystemSetting(KEY_CHARGING_SEPARATION, false);
        boolean restrict = shell.getBooleanFile(PATH_RESTRICT_CHARGE, false);
        int cur = shell.getIntFile(PATH_RESTRICT_CURRENT, -1);
        // Consider paused if separation+restrict are on, or current is clamped low.
        return (sep && restrict) || (cur > 0 && cur <= CURRENT_PAUSE_MA);
    }

    public void pauseCharging() {
        Log.i(TAG, "Pausing charging (surfing / limit reached)");
        shell.putSystemSetting(KEY_CHARGING_SEPARATION, true);
        shell.writeFile(PATH_RESTRICT_CURRENT, CURRENT_PAUSE_MA);
        shell.writeFile(PATH_RESTRICT_CHARGE, true);
    }

    /**
     * Allow charging at the device's normal rate.
     */
    public void allowCharging() {
        Log.i(TAG, "Allowing charging (normal rate)");
        shell.putSystemSetting(KEY_CHARGING_SEPARATION, false);
        shell.writeFile(PATH_RESTRICT_CHARGE, false);
        shell.writeFile(PATH_RESTRICT_CURRENT, CURRENT_UNRESTRICTED_MA);
    }

    /**
     * Apply the correct state for the current battery level (may toggle charging).
     *
     * Rules:
     * - Reach max while plugged in => start SURFING (pause charging).
     * - While plugged in, stay SURFING through the hidden buffer (no micro-charging).
     * - Resume charging only if plugged in and dropped below (max-buffer).
     * - Replug always allows charging up to max.
     * - On battery: never force charging, but clear surfing hold.
     */
    public Status applyForLevel(Context context, int levelPercent, boolean plugged) {
        int max = Prefs.maxPercent(context);
        int resumeAt = Prefs.resumeThreshold(context);
        boolean paused = isChargingPaused();
        boolean surfingHold = Prefs.isSurfingHold(context);

        if (!plugged) {
            // Unplugged: clear hold so a future replug can top up to max.
            if (surfingHold) Prefs.setSurfingHold(context, false);
            if (paused) {
                // Don't leave device in restricted state while on battery.
                allowCharging();
                paused = false;
            }
            String msg = "On battery: " + levelPercent + "% — will charge to " + max + "% when plugged in.";
            return new Status(State.IDLE, msg, levelPercent, plugged);
        }

        // Plugged in.
        if (levelPercent >= max) {
            surfingHold = true;
            Prefs.setSurfingHold(context, true);
            if (!paused) {
                pauseCharging();
                paused = true;
            }
            return buildPluggedStatus(levelPercent, max, resumeAt, true);
        }

        if (surfingHold && levelPercent >= resumeAt) {
            // Within buffer: keep surfing (no micro-charging).
            if (!paused) {
                pauseCharging();
                paused = true;
            }
            return buildPluggedStatus(levelPercent, max, resumeAt, true);
        }

        // Below buffer, or not in a surfing hold (e.g. fresh replug below max): charge to max.
        if (surfingHold) Prefs.setSurfingHold(context, false);
        if (paused) {
            allowCharging();
            paused = false;
        }
        return buildPluggedStatus(levelPercent, max, resumeAt, false);
    }

    /**
     * Compute status without changing device charging state.
     */
    public Status describeForLevel(Context context, int levelPercent, boolean plugged) {
        int max = Prefs.maxPercent(context);
        int resumeAt = Prefs.resumeThreshold(context);
        boolean paused = isChargingPaused();
        boolean surfingHold = Prefs.isSurfingHold(context);

        if (!plugged) {
            String msg = "On battery: " + levelPercent + "% — will charge to " + max + "% when plugged in.";
            return new Status(State.IDLE, msg, levelPercent, plugged);
        }

        boolean surfing = paused || surfingHold;
        if (levelPercent >= max) surfing = true;
        if (surfingHold && levelPercent >= resumeAt) surfing = true;
        if (!surfingHold && levelPercent < max) surfing = false;
        if (levelPercent < resumeAt) surfing = false;
        return buildPluggedStatus(levelPercent, max, resumeAt, surfing);
    }

    private Status buildPluggedStatus(int levelPercent, int max, int resumeAt, boolean surfing) {
        if (surfing) {
            String msg = "Surfing — holding at " + levelPercent + "% (limit " + max + "%, running on external power). Resumes if it drops below " + resumeAt + "% or when replugged.";
            return new Status(State.SURFING, msg, levelPercent, true);
        }
        String msg = "Charging to " + max + "% — now " + levelPercent + "%.";
        return new Status(State.CHARGING, msg, levelPercent, true);
    }

    public static int readBatteryPercent(Context context) {
        BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        if (bm != null) {
            int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (cap >= 0 && cap <= 100) return cap;
        }
        Intent status = getBatteryStatusIntent(context);
        if (status == null) return -1;
        int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0) {
            return Math.round((level * 100f) / scale);
        }
        return -1;
    }

    public static boolean isPlugged(Context context) {
        Intent status = getBatteryStatusIntent(context);
        if (status == null) return false;
        int plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
        return plugged == BatteryManager.BATTERY_PLUGGED_AC
                || plugged == BatteryManager.BATTERY_PLUGGED_USB
                || plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS;
    }

    public static Intent getBatteryStatusIntent(Context context) {
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        return context.registerReceiver(null, f);
    }
}

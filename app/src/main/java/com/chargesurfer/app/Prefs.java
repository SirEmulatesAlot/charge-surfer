package com.chargesurfer.app;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String NAME = "charge_surfer_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_MAX = "max_percent";
    private static final String KEY_MIN = "min_percent"; // legacy (unused)
    private static final String KEY_STAY_ALIVE = "stay_alive_accessibility";
    private static final String KEY_SURFING_HOLD = "surfing_hold";

    public static final int DEFAULT_MAX = 85;
    public static final int ABS_MIN = 20;
    public static final int ABS_MAX = 100;
    // Hidden anti-micro-charge buffer. While plugged in, we only resume charging if
    // battery drops below (max - BUFFER). Replug always allows charging up to max.
    public static final int BUFFER = 2;

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return sp(c).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(KEY_ENABLED, v).commit();
    }

    public static int maxPercent(Context c) {
        return clamp(sp(c).getInt(KEY_MAX, DEFAULT_MAX), ABS_MIN, ABS_MAX);
    }

    public static void setMaxPercent(Context c, int v) {
        v = clamp(v, ABS_MIN, ABS_MAX);
        sp(c).edit().putInt(KEY_MAX, v).commit();
    }

    public static int resumeThreshold(Context c) {
        int t = maxPercent(c) - BUFFER;
        if (t < 0) t = 0;
        return t;
    }

    public static boolean stayAliveEnabled(Context c) {
        return sp(c).getBoolean(KEY_STAY_ALIVE, false);
    }

    public static void setStayAliveEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(KEY_STAY_ALIVE, v).commit();
    }

    public static boolean isSurfingHold(Context c) {
        return sp(c).getBoolean(KEY_SURFING_HOLD, false);
    }

    public static void setSurfingHold(Context c, boolean v) {
        sp(c).edit().putBoolean(KEY_SURFING_HOLD, v).commit();
    }

    private static int clamp(int v, int lo, int hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }
}

package com.chargesurfer.app;

import android.annotation.SuppressLint;
import android.os.IBinder;
import android.os.Parcel;

import java.nio.charset.StandardCharsets;

/**
 * Executes commands through AYN's PServerBinder (same mechanism used by OdinTools).
 * This is a privileged system service on AYN Odin firmware; no root or ADB required.
 */
@SuppressLint({"DiscouragedPrivateApi", "PrivateApi"})
public class ShellBridge {

    private final IBinder binder;
    private final boolean available;

    public ShellBridge() {
        IBinder b = null;
        boolean ok = false;
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            java.lang.reflect.Method getService = sm.getDeclaredMethod("getService", String.class);
            Object result = getService.invoke(sm, "PServerBinder");
            if (result instanceof IBinder) {
                b = (IBinder) result;
                ok = true;
            }
        } catch (Throwable ignored) {
            // PServerBinder not available on this device
        }
        binder = b;
        available = ok;
    }

    public boolean isAvailable() {
        return available;
    }

    public synchronized String execute(String cmd) {
        if (binder == null) return null;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeStringArray(new String[]{cmd, "1"});
            binder.transact(0, data, reply, 0);
            byte[] bytes = reply.createByteArray();
            if (bytes == null) return null;
            String out = new String(bytes, StandardCharsets.UTF_8).trim();
            if (out.isEmpty() || "null".equals(out)) return null;
            return out;
        } catch (Throwable ignored) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public String getSystemSetting(String key) {
        return execute("settings get system " + key);
    }

    public void putSystemSetting(String key, String value) {
        execute("settings put system " + key + " " + value);
    }

    public void putSystemSetting(String key, int value) {
        putSystemSetting(key, String.valueOf(value));
    }

    public void putSystemSetting(String key, boolean value) {
        putSystemSetting(key, value ? "1" : "0");
    }

    public boolean getBooleanSystemSetting(String key, boolean def) {
        String v = getSystemSetting(key);
        if (v == null) return def;
        return "1".equals(v) || "true".equalsIgnoreCase(v);
    }

    public String readFile(String path) {
        return execute("cat " + path);
    }

    public void writeFile(String path, String value) {
        execute("echo " + value + " > " + path);
    }

    public void writeFile(String path, int value) {
        writeFile(path, String.valueOf(value));
    }

    public void writeFile(String path, boolean value) {
        writeFile(path, value ? "1" : "0");
    }

    public int getIntFile(String path, int def) {
        String v = readFile(path);
        if (v == null) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public boolean getBooleanFile(String path, boolean def) {
        String v = readFile(path);
        if (v == null) return def;
        v = v.trim();
        return "1".equals(v) || "true".equalsIgnoreCase(v);
    }
}

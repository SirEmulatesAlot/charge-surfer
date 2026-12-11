package com.chargesurfer.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {

    private Switch switchEnabled;
    private SeekBar seekMax;
    private TextView textMaxValue;
    private TextView textStatus;
    private TextView textDevice;
    private TextView textEnableState;
    private TextView textStayAliveStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        switchEnabled = findViewById(R.id.switchEnabled);
        seekMax = findViewById(R.id.seekMax);
        textMaxValue = findViewById(R.id.textMaxValue);
        textStatus = findViewById(R.id.textStatus);
        textDevice = findViewById(R.id.textDevice);
        textEnableState = findViewById(R.id.textEnableState);
        textStayAliveStatus = findViewById(R.id.textStayAliveStatus);
        Button btnApply = findViewById(R.id.btnApply);
        Button btnStayAlive = findViewById(R.id.btnStayAlive);

        bindState();

        switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateEnableLabel(isChecked);
            if (isChecked) {
                ensureNotificationPermission();
                Prefs.setEnabled(this, true);
                ChargeSurferService.start(this);
                Toast.makeText(this, "Charge Surfer enabled", Toast.LENGTH_SHORT).show();
            } else {
                Prefs.setEnabled(this, false);
                Prefs.setSurfingHold(this, false);
                ChargeSurferService.stop(this);
                Toast.makeText(this, "Charge Surfer disabled (normal charging restored)", Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        });

        seekMax.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int max = clampMax(progress);
                textMaxValue.setText(max + "%");
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int max = clampMax(seekBar.getProgress());
                Prefs.setMaxPercent(SettingsActivity.this, max);
                seekMax.setProgress(max);
                textMaxValue.setText(max + "%");
                if (Prefs.isEnabled(SettingsActivity.this)) ChargeSurferService.start(SettingsActivity.this);
                refreshStatus();
            }
        });

        textMaxValue.setOnClickListener(v -> showManualLimitDialog());

        btnApply.setOnClickListener(v -> {
            int max = clampMax(seekMax.getProgress());
            Prefs.setMaxPercent(this, max);
            seekMax.setProgress(max);
            textMaxValue.setText(max + "%");
            if (Prefs.isEnabled(this)) {
                ChargeSurferService.start(this);
                Toast.makeText(this, "Changes applied", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Limit saved. Turn Charge Surfer on to start.", Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        });

        btnStayAlive.setOnClickListener(v -> openAccessibilitySettings());

        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindState();
        refreshStatus();
    }

    private void bindState() {
        boolean enabled = Prefs.isEnabled(this);
        switchEnabled.setChecked(enabled);
        updateEnableLabel(enabled);
        int max = Prefs.maxPercent(this);
        seekMax.setMax(Prefs.ABS_MAX);
        seekMax.setProgress(max);
        textMaxValue.setText(max + "%");
        updateStayAliveStatus();
    }

    private void updateEnableLabel(boolean enabled) {
        textEnableState.setText(enabled ? "ON" : "OFF");
        textEnableState.setTextColor(getResources().getColor(enabled ? R.color.state_surfing : R.color.muted));
    }

    private void updateStayAliveStatus() {
        boolean on = isAccessibilityServiceEnabled();
        textStayAliveStatus.setText(on ? R.string.stay_alive_status_on : R.string.stay_alive_status_off);
        textStayAliveStatus.setTextColor(getResources().getColor(on ? R.color.state_surfing : R.color.muted));
    }

    private void refreshStatus() {
        ShellBridge shell = new ShellBridge();
        int level = ChargeController.readBatteryPercent(this);
        boolean plugged = ChargeController.isPlugged(this);
        boolean enabled = Prefs.isEnabled(this);
        StringBuilder sb = new StringBuilder();
        if (level >= 0) sb.append("Battery: ").append(level).append("%").append(plugged ? " (plugged in)" : " (on battery)").append("\n");
        sb.append("Charge limit: ").append(Prefs.maxPercent(this)).append("%\n");
        sb.append("Service: ").append(enabled ? "Enabled" : "Disabled");

        if (enabled) {
            if (!notificationsAllowed()) {
                sb.append("\n\nNotification permission is OFF. Allow Notifications so the status notification stays visible.");
            }
            if (!shell.isAvailable()) {
                sb.append("\n\nPServer unavailable. On unsupported devices, charge control may not work.");
            } else if (level >= 0) {
                ChargeController c = new ChargeController(shell);
                ChargeController.Status status = c.describeForLevel(this, level, plugged);
                sb.append("\n\n").append(status.message);
            } else {
                sb.append("\n\nWaiting for battery info…");
            }
        } else {
            sb.append("\n\nTurn on to surf at ").append(Prefs.maxPercent(this)).append("% (pause at limit, resume after a small drop or when replugged).");
        }
        textStatus.setText(sb.toString());

        String device = "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")";
        textDevice.setText(device);
        updateStayAliveStatus();
    }

    private void showManualLimitDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setText(String.valueOf(Prefs.maxPercent(this)));
        input.setSelection(input.getText().length());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new AlertDialog.Builder(this)
                .setTitle("Charge limit")
                .setMessage("Enter a value from " + Prefs.ABS_MIN + " to " + Prefs.ABS_MAX + ".")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String raw = input.getText() != null ? input.getText().toString().trim() : "";
                    if (TextUtils.isEmpty(raw)) return;
                    try {
                        int v = clampMax(Integer.parseInt(raw));
                        Prefs.setMaxPercent(SettingsActivity.this, v);
                        seekMax.setProgress(v);
                        textMaxValue.setText(v + "%");
                        if (Prefs.isEnabled(SettingsActivity.this)) ChargeSurferService.start(SettingsActivity.this);
                        refreshStatus();
                    } catch (NumberFormatException ignored) {
                        Toast.makeText(SettingsActivity.this, "Enter a number", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean isAccessibilityServiceEnabled() {
        try {
            ComponentName expected = new ComponentName(this, StayAliveService.class);
            String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null || enabled.isEmpty()) return false;
            String[] parts = enabled.split(":");
            for (String p : parts) {
                ComponentName cn = ComponentName.unflattenFromString(p);
                if (cn != null && cn.equals(expected)) return true;
                if (p != null && p.contains(expected.flattenToString())) return true;
            }
            // Also check the enabled flag
            int enabledFlag = Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            return enabledFlag == 1 && enabled.contains(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private void openAccessibilitySettings() {
        try {
            Toast.makeText(this, "Find \"Charge Surfer\" and turn it on (optional keep-alive).", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Could not open Accessibility settings", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            }
        }
    }

    private int clampMax(int v) {
        if (v < Prefs.ABS_MIN) v = Prefs.ABS_MIN;
        if (v > Prefs.ABS_MAX) v = Prefs.ABS_MAX;
        return v;
    }

    private abstract static class SimpleSeekBarListener implements SeekBar.OnSeekBarChangeListener {
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
    }
}

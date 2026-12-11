package com.chargesurfer.app;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional keep-alive anchor. It does NOT read screen content or intercept input.
 * It exists only so Android treats Charge Surfer as a system-managed accessibility
 * service (more resilient on ROMs that kill normal background services).
 */
public class StayAliveService extends AccessibilityService {

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // Minimal: if enabled, make sure the monitor service is running.
        if (Prefs.isEnabled(this)) {
            try { ChargeSurferService.start(this); } catch (Exception ignored) {}
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally empty. No screen reading / no actions.
    }

    @Override
    public void onInterrupt() {
        // Intentionally empty.
    }
}

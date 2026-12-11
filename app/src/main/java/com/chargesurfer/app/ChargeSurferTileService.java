package com.chargesurfer.app;

import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class ChargeSurferTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        boolean newState = !Prefs.isEnabled(this);
        Prefs.setEnabled(this, newState);
        if (newState) {
            ChargeSurferService.start(this);
        } else {
            ChargeSurferService.stop(this);
        }
        refresh();
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean enabled = Prefs.isEnabled(this);
        ChargeController.State state = enabled ? currentState() : ChargeController.State.IDLE;
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("Charge Surfer");
        tile.setIcon(Icon.createWithResource(this, iconFor(state)));
        String subtitle = enabled ? labelFor(state) : "Off";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(subtitle);
        }
        tile.setContentDescription("Charge Surfer " + (enabled ? subtitle.toLowerCase() : "disabled"));
        tile.updateTile();
    }

    private ChargeController.State currentState() {
        int level = ChargeController.readBatteryPercent(this);
        boolean plugged = ChargeController.isPlugged(this);
        if (!plugged) return ChargeController.State.IDLE;

        ShellBridge shell = new ShellBridge();
        if (shell.isAvailable() && level >= 0) {
            try {
                ChargeController c = new ChargeController(shell);
                ChargeController.Status s = c.describeForLevel(this, level, plugged);
                return s.state;
            } catch (Exception ignored) {
                // fall through to lightweight fallback
            }
        }

        if (level >= Prefs.maxPercent(this)) return ChargeController.State.SURFING;
        if (Prefs.isSurfingHold(this) && level >= Prefs.resumeThreshold(this)) return ChargeController.State.SURFING;
        return ChargeController.State.CHARGING;
    }

    private String labelFor(ChargeController.State state) {
        switch (state) {
            case CHARGING: return "Charging";
            case SURFING: return "Surfing";
            case IDLE:
            default: return "On battery";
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
}

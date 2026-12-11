package com.chargesurfer.app;

import android.content.Intent;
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
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("Charge Surfer");
        String subtitle = enabled ? stateWord() : "Off";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(subtitle);
        }
        tile.setContentDescription("Charge Surfer " + (enabled ? subtitle.toLowerCase() : "disabled"));
        tile.updateTile();
    }

    private String stateWord() {
        int level = ChargeController.readBatteryPercent(this);
        boolean plugged = ChargeController.isPlugged(this);
        if (!plugged) return "On battery";

        ShellBridge shell = new ShellBridge();
        if (shell.isAvailable() && level >= 0) {
            try {
                ChargeController c = new ChargeController(shell);
                ChargeController.Status s = c.describeForLevel(this, level, plugged);
                switch (s.state) {
                    case CHARGING: return "Charging";
                    case SURFING: return "Surfing";
                    case IDLE:
                    default: return "On battery";
                }
            } catch (Exception ignored) {
                // fall through to lightweight fallback
            }
        }

        if (level >= Prefs.maxPercent(this)) return "Surfing";
        if (Prefs.isSurfingHold(this) && level >= Prefs.resumeThreshold(this)) return "Surfing";
        return "Charging";
    }
}

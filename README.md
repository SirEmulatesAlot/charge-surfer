<p align="center">
  <img src="assets/icon-circle.png" alt="Charge Surfer icon" width="128" />
</p>

# Charge Surfer

Android app for the **AYN Odin 2 Portal** that automatically stops charging at a set limit, so the battery doesn't sit at 100% while plugged in.

- **Function:** Pauses charging at a set limit (default 85%) and holds there ("surfs") on external power. Resumes charging if the battery drops 2% below the limit while still plugged in, or if unplugged and plugged back in below the limit.
- **Setup:** APK install, no root/ADB/PC. Quick Settings tile + background service + notification.
- **Keep-alive:** Optional Accessibility mode for ROMs that kill on swipe-clear (does not read screen or control input).
- **Notes:** Uses AYN PServerBinder (OdinTools-style). O2P target; other AYN Odins may work. Reversible (turn off = normal charging).

## Install (no root, no ADB, no PC)

1. Download the latest APK from the [GitHub Releases](../../releases/latest) page (v1.1.1) and install it (allow "Install unknown apps" if prompted).
2. Open it once, allow Notifications (Android 13+), set the limit, and enable Charge Surfer.
3. (Optional) Add the "Charge Surfer" Quick Settings tile for one-tap control.

## Permissions

- **Notifications:** for the persistent status notification/service (Android 13+).
- **Boot/foreground service:** declared at install; used to auto-start when enabled.
- **Accessibility (optional, OFF by default):** only for the "Stay alive" keep-alive mode on ROMs that kill the service on task clear. It does not read screen content or control input.

## Compatibility

- Targeted at AYN Odin firmware (Odin 2 Portal). Other AYN Odin devices may work if they expose the same PServerBinder/charge-separation controls. Non-AYN devices likely need a different method.
- No charge-speed control (pause/resume only).
- "Force stop" from Android App Info stops any app until reopened (normal Android behavior).

## Reversible

Turn Charge Surfer OFF (tile / notification "Turn off" / in-app switch) to restore normal charging, then uninstall. If you uninstall while charging is paused, charge separation may remain on until you toggle it back off (Odin Settings/OdinTools) or reinstall and turn it off.

## Releases

Latest: **[v1.1.1](../../releases/latest)** (APK + notes on the GitHub Releases page). Signing keystore is kept private (not in this repo).

## License

MIT — use it, modify it, share it however you want. If you republish a modified version, please change the name/icon so it’s not confused with the original. See [LICENSE](LICENSE).

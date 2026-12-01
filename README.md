# vpn-roam-icon

An Xposed / LSPosed module that replaces the Android status-bar VPN icon with a roaming (`R`) icon, supporting both **AOSP** (PixelOS / LineageOS) and **Xiaomi HyperOS** (`MiuiSystemUI`).

## Features
- Replaces `stat_sys_vpn_ic` (AOSP & HyperOS)
- Replaces HyperOS `MiuiSystemUI` variants: `stat_sys_vpn`, `stat_sys_vpn_darkmode`, `stat_sys_vpn_tint`, `stat_sys_branded_vpn`
- Hooks `Icon.loadDrawable(Context)` in `com.android.systemui` to catch `Icon.TYPE_RESOURCE` VPN icons
- Uses the system's own roaming drawable (`stat_sys_roaming_updated`, `stat_sys_roaming`, `stat_sys_data_connected_roam*`) with a crisp drawn `R` fallback

## Usage
1. Install the APK.
2. Enable **VPN Roam Icon** in **LSPosed** and check **System UI (`com.android.systemui`)** in scope.
3. Reboot (or restart System UI).

## License
MIT

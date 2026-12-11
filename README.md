# TurqTunnel

TurqTunnel automates an existing WireGuard Android tunnel based on which apps are currently in the foreground.

## Requirements
- Android 8.0 (API 26) or newer.
- The official WireGuard Android app installed and configured with a tunnel.
- Android Usage Access enabled for TurqTunnel.
- In WireGuard: Settings → **Allow remote control apps** enabled.
- Grant `com.wireguard.android.permission.CONTROL_TUNNELS` to TurqTunnel when Android asks.

## Setup
1. Install and configure a tunnel in WireGuard first.
2. Open TurqTunnel and enter the tunnel name exactly as it appears in WireGuard.
3. Grant Usage Access and notification permission.
4. Select the apps that should keep the tunnel connected.
5. Set the grace period and enable automation.

When one of the selected apps is in the foreground, TurqTunnel requests that WireGuard bring the selected tunnel up. When none of them is active for the configured grace period, it requests that the tunnel go down.

TurqTunnel does not create, import, or store VPN configurations. It only sends WireGuard's documented external-control broadcasts. WireGuard must have remote control enabled.

## Build
The GitHub Actions workflow builds a debug APK on every push to `main`. Download it from the workflow run's **Artifacts** section.

## Privacy
The app uses Android Usage Access locally to identify the foreground package. It does not upload app usage data. The foreground service displays a persistent notification while automation is enabled.

## Limitations
Android may delay background work due to battery restrictions. For reliable operation, allow background activity for both TurqTunnel and WireGuard. Android may also stop the service; reopen TurqTunnel to resume automation.

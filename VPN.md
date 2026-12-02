# PlainPlayer private VPN

PlainPlayer 3.2.7 can run a standard WireGuard tunnel inside the app. It does not create a VPN
account or ask for a provider password. The user obtains a `.conf` file from a WireGuard provider
or their own server, imports it once, and approves Android's normal VPN prompt.

## Free setup with Proton VPN

1. Create a Proton VPN Free account at <https://protonvpn.com/free-vpn>.
2. Follow Proton's official WireGuard download guide:
   <https://protonvpn.com/support/wireguard-configurations>.
3. Download a standard Android/Linux WireGuard `.conf` for a free server.
4. In PlainPlayer, open **More → Settings and backups → Private VPN**.
5. Choose **Import WireGuard .conf**, select the downloaded file, then tap
   **Connect private VPN**.
6. Approve Android's one-time VPN connection prompt. Future PlainPlayer launches can reconnect
   automatically before refreshing Home or opening TorBox.

Free-server countries, device limits and availability are controlled by Proton and may change.
PlainPlayer also accepts compatible WireGuard files from another provider or a self-hosted server.

## Controls

| Setting | Behaviour |
| --- | --- |
| PlainPlayer only | Mandatory. Android routes only `com.plainplayer.app` through WireGuard |
| Auto-connect for TorBox | Connects before protected catalogue or TorBox work begins |
| Block & pause if VPN drops | Blocks new TorBox transport requests and closes an active TorBox stream at its saved position |
| Check PlainPlayer IP | On demand, displays the public IPv4/IPv6 used by this app and compares it with a saved direct baseline |

## Verify the VPN exit IP

1. Disconnect the private VPN and tap **Check PlainPlayer IP** once. PlainPlayer displays the
   direct public address and stores only a one-way local comparison fingerprint.
2. Connect the private VPN and tap the check again.
3. **VPN verified** means PlainPlayer's current public exit differs from the saved direct
   connection. **IP unchanged** means the tunnel reports connected but the public address did not
   change, so reconnect or import a fresh provider configuration before relying on it.

The check contacts ipify only when the button is tapped. It sends no TorBox token, AI key, profile,
library, torrent or playback information. A changed IP verifies a different public exit for the
app connection; it does not identify the VPN provider or test for every possible traffic leak.

If auto-connect fails, PlainPlayer shows explicit **Retry**, **Open VPN settings**, and
**Continue without VPN this session** actions. The last action is a deliberate temporary bypass;
reconnecting the tunnel removes it.

## Security and storage

- `VpnConfigStore` validates the file with WireGuard's parser before saving it.
- The whole `.conf`, including its private key, is encrypted with AES-GCM using a non-exportable
  Android Keystore key. Plaintext is not written to preferences, logs or backups.
- Imported `IncludedApplications` and `ExcludedApplications` entries are replaced by one verified
  PlainPlayer allow-list, preventing a provider file or an old preference from widening the scope.
- Removing the VPN configuration deletes both ciphertext and its Keystore entry.
- PlainPlayer's encrypted `.ppbackup` intentionally excludes VPN configuration and private keys.
- Android app backup is disabled.

## Drop protection

The embedded backend reports tunnel state changes to `PlainVpnManager`. Protected `TorBoxClient`
requests fail closed while the configured tunnel is unavailable. If a local TorBox stream is
playing when the VPN drops, `PlaybackService` records its queue item and position, stops the
Media3 connection, and prepares/resumes that item after WireGuard reconnects.

This is application-level protection, not Android's system Always-on VPN lockdown feature.

## Limitations

- Android allows only one active VPN service for a user/profile. Connecting PlainPlayer may
  replace another active VPN, and another VPN app can replace PlainPlayer's tunnel.
- Android displays its normal VPN key icon whenever the service is active, even though only
  PlainPlayer is on the allowed-app list.
- PlainPlayer-only routing cannot protect a separate Google Cast receiver; the receiver fetches
  an HTTPS stream using its own network connection.
- VPN encryption does not make an incompatible codec playable and does not change TorBox account
  permissions, torrent availability or provider speed.
- The first connection always requires Android's system approval. PlainPlayer cannot approve it
  automatically.
- A provider may rotate or retire servers. Import a newly downloaded `.conf` if a saved endpoint
  stops working.

## Implementation

The app embeds the official Apache-2.0 licensed
`com.wireguard.android:tunnel:1.0.20250531` library. It predates the tunnel module's Android 7
minimum-level increase; PlainPlayer therefore retains minimum SDK 23
(Android 6). Core library desugaring is enabled for older devices. The APK includes native
WireGuard builds for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64` and is 16 KiB page aligned.

Relevant classes:

- `WireGuardConfigPolicy`: validates and enforces the exclusive PlainPlayer allow-list
- `VpnConfigStore`: encrypted configuration and connection choices
- `PlainVpnManager`: tunnel state, listeners and protected-network gate
- `SettingsActivity`: import, permission, connect and removal UI
- `PlaybackService`: stop/resume behaviour on tunnel loss

WireGuard project and Android embedding documentation:
<https://www.wireguard.com/embedding/>.

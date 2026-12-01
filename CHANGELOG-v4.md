# Abulix v4 – Stability, latency, routing and filtering

## Reliability and lifecycle
- Replaced the custom nested `Looper.loop()` crash recovery with a crash logger that delegates to Android's default uncaught-exception handler.
- QR scan launch is guarded against repeated launches and delayed until the camera-permission lifecycle callback has completed. The launch guard clears for ZXing's result code.
- VPN connect workers now have a generation token; a rapid STOP invalidates the in-flight connect before it can recreate TUN or overwrite the stopped state.
- Automatic DNS probing no longer blocks VPN startup. Cached/default resolver is used immediately, and the measured best resolver is saved for the next connection.

## Measurements
- `TCP server` is the average of up to two short direct TCP connect handshakes to the selected node's resolved IP.
- `HTTP tunnel delay` is the average of up to two uncached HTTPS 204 response times through the local SOCKS tunnel.
- The UI deliberately does not clamp latency into a fabricated range. A real 33 ms TCP connect can be valid. UDP-only transports show TCP server latency as not applicable rather than re-labeling an HTTP test as node ping.

## Filtering and Iranian direct routing
- DNS-level feeds: HaGeZi Pro++ mini, HaGeZi TIF mini, AdGuard DNS filter, and PersianBlocker hosts.
- Parser accepts hosts, dnsmasq and anchored ABP domain rules, filters invalid/wildcard/path entries, and skips exception rules. Local bundled/cache loading now runs off the main thread; VPN startup waits at most 700 ms for the local snapshot and never waits for a remote list download.
- PersianBlocker adds Iranian ad/tracker hostnames; it does not block the `.ir` namespace wholesale.
- sing-box uses locally cached Iran `geoip-ir.srs` and `geosite-ir.srs` route-sets when present; Xray retains `geoip.dat`/`geosite.dat`. Explicit ad-block rules are inserted before Iranian direct-routing rules so a known ad host is still rejected.
- Home screen displays filter-bank domain count, not a fabricated network-hit counter. Engine-level blocked-query counters are not currently available through the app's TUN statistics API.

## ABI coverage
- APK includes arm64-v8a and armeabi-v7a.
- Xray is arm64-only in the official Android release. ARMv7 uses sing-box and can run transports supported by sing-box; xhttp/splithttp/kcp-only configurations remain unavailable on ARMv7.
- x86/x86_64 devices are not included, so this is not a universal APK for every Android CPU architecture.

## External list sources
- HaGeZi DNS blocklists: https://github.com/hagezi/dns-blocklists (check upstream license before redistributing list data).
- AdGuard DNS filter: https://github.com/AdguardTeam/AdGuardSDNSFilter and HostlistsRegistry; list is simplified for DNS-level ad blocking.
- PersianBlocker: https://github.com/MasterKia/PersianBlocker (AGPL-3.0; keep attribution and comply with its license when distributing derived list data).
- Iran sing-box rules: https://github.com/Chocolate4U/Iran-sing-box-rules (rule-set `.srs` assets).

## Startup responsiveness
- Smart selection uses only fresh cached test results; it no longer spawns an eight-core/ two-minute scan before the user can connect.
- Home/notification labels distinguish direct TCP handshake from HTTPS response delay through the active tunnel.
- QR guard declaration duplication from the previous source snapshot was removed; Java source parsing and manifest/workflow syntax checks pass.

## Build hotfix 4.1
- Declared the shared DNS cache as a `ConcurrentHashMap` through the `Map` interface. DNS lookups used by TCP latency probes can now compile and safely share cached values between worker threads.

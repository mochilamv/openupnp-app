# OpenUPnP

Lightweight local UPnP AV and DLNA Digital Media Server for Android.
Streams user-selected Storage Access Framework folders over Wi-Fi to Smart TVs and LAN players without transcoding, internet streaming, or screen mirroring.

## Architecture

The repository uses a two-module Gradle layout:

- `:dlna-core` - pure Kotlin JVM protocol engine with zero Android dependencies
  - `ByteRangeParser` - RFC 9110 single-range parser with EOF clamping and overflow saturation
  - `MimeAndDlnaProfile` - MIME mapping, DLNA profiles, protocolInfo CSV, and transfer mode defaults
  - `SoapRequestParser` - SOAP action parser for ContentDirectory and ConnectionManager with XXE guards
  - `UpnpXmlBuilder` - device description, SCPD XMLs, DIDL-Lite responses, dynamic root containers, and sort support
  - `XmlEscaper` - XML 1.0 escaping with control-character and unpaired UTF-16 surrogate stripping
  - `DlnaHttpServer` - HTTP/1.1 server supporting GET, HEAD, POST, OPTIONS, SUBSCRIBE, UNSUBSCRIBE, chunked SOAP bodies, Expect 100-continue, and HTTP 206 streaming
  - `SsdpEngine` - multicast responder on `239.255.255.250:1900` with alive and byebye bursts and per-peer rate limiting
  - `PortProber` - TCP bind availability probe and fallback port selection
- `:app` - Android Jetpack Compose Material 3 client and service host
  - `SafMediaIndexer` - background folder indexer using `ContentResolver.query` with persisted read grants
  - `SafMediaContentSource` - seekable `FileChannel` media stream reader
  - `NetworkInfoProvider` - Wi-Fi IPv4 lookup via `ConnectivityManager.getLinkProperties`
  - `DlnaForegroundService` - `specialUse` foreground service with persistent notification and stop action
  - `DlnaServerController` - lifecycle coordinator managing sockets, `WifiLock`, and `MulticastLock`
  - `SettingsRepository` - DataStore persistence for theme, port, friendly name, subfolder scan, and accent mode
  - `ColorMath` - tonal palette generator for Monet, Mono, and custom HEX accents with contrast enforcement

## Requirements

- Android 13 or newer, `minSdk 33`
- Target SDK `36`, compile SDK `37.1`
- ABI filter: `arm64-v8a`
- JDK 21 for Gradle builds, bytecode target Java 17
- Gradle wrapper `9.5.1`, AGP `9.2.1`, Kotlin `2.2.21`

## Build and Test

Run JVM and Android unit tests:

```sh
./gradlew :dlna-core:test :app:testDebugUnitTest
```

Run Android lint:

```sh
./gradlew :app:lintDebug
```

Build the unsigned release APK with R8 shrinking:

```sh
./gradlew :app:assembleRelease
```

Align and sign the release APK with your own keystore:

```sh
zipalign -f -P 16 4 \
  app/build/outputs/apk/release/app-release-unsigned.apk \
  app/build/outputs/apk/release/app-release-aligned.apk

apksigner sign \
  --ks path/to/release.jks \
  --ks-key-alias your-alias \
  --out app/build/outputs/apk/release/OpenUPnP-release-arm64-v8a.apk \
  app/build/outputs/apk/release/app-release-aligned.apk
```

Never commit keystores, passwords, or `local.properties`.

## CI and Releases

- `.github/workflows/ci.yml` - runs `:dlna-core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, and builds debug plus aligned unsigned release APKs on pushes and pull requests to `main`
- `.github/workflows/release.yml` - builds and attaches the release APK and `SHA256SUMS.txt` on `v*.*.*` tags matching `versionName`
- Optional repository secrets for signed release builds: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`

## Runtime Specifications

- Version: `1.0.4`, `versionCode 5`
- Package ID: `com.openupnp.app`
- Default DLNA friendly name: `OpenUPnP`
- Default HTTP port: `8080`, valid range `1024..65535`
- SSDP group and port: `239.255.255.250:1900`, TTL `4`, max-age `1800`
- Stream buffer size: `65536` bytes per chunk
- Max HTTP header size: `16384` bytes
- Max SOAP request body: `65536` bytes
- Max concurrent HTTP clients: `32`
- Max concurrent SSDP replies: `16`
- Foreground service type: `specialUse` with `START_NOT_STICKY`
- Auto backup: disabled via `android:allowBackup="false"`
- Cleartext HTTP: enabled globally via `network_security_config.xml` and manifest for local UPnP compatibility

## HTTP and UPnP Endpoints

- `GET /device.xml`, `GET /description.xml`, `GET /` - UPnP device description
- `GET /scpd/ContentDirectory.xml` - ContentDirectory SCPD
- `GET /scpd/ConnectionManager.xml` - ConnectionManager SCPD
- `POST /ctl/ContentDirectory` - `Browse`, `GetSearchCapabilities`, `GetSortCapabilities`, `GetSystemUpdateID`
- `POST /ctl/ConnectionManager` - `GetProtocolInfo`, `GetCurrentConnectionIDs`, `GetCurrentConnectionInfo`
- `GET /media/<id>/<name>`, `HEAD /media/<id>/<name>` - byte-range media streaming
- `SUBSCRIBE /evt/*`, `UNSUBSCRIBE /evt/*` - event subscription acknowledgement

## Supported Media

- Video: `mp4`, `m4v`, `mkv`, `avi`, `mov`, `webm`, `ts`, `m2ts`, `3gp`, plus `video/*` MIME fallback
- Audio: `mp3`, `flac`, `aac`, `m4a`, `wav`, `ogg`, `opus`, plus `audio/*` MIME fallback
- Image: `jpg`, `jpeg`, `png`, `webp`, `heic`, `heif`, `avif`, `tif`, `tiff`, `ico`, `svg`, `gif`, `bmp`, plus `image/*` MIME fallback

## Security Controls

- Rejects external `Host` headers with `403 Forbidden` to mitigate DNS rebinding
- Derives base URLs from the local accepted socket address instead of client headers
- Rejects duplicate `Host`, duplicate `Transfer-Encoding`, conflicting `Content-Length`, and combined `Transfer-Encoding` plus `Content-Length` headers
- Enforces wall-clock read deadlines, bounded concurrency permits, and immediate socket closure on stop
- Drops SSDP `M-SEARCH` packets from port `1900`, multicast, wildcard, or broadcast addresses and rate-limits replies per peer
- Blocks XML `DOCTYPE` and `ENTITY` declarations, uses a fail-closed `EntityResolver`, and rejects mismatched SOAP actions
- Truncates media IDs to 128-bit SHA-256 hex digests and clears cached snapshots on revoked SAF grants

## License

MIT License. Authors: Mochilamv & IA. See LICENSE.

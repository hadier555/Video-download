# ClipFetch

A modern **Kotlin + Jetpack Compose** Android media link inspector, hardened in-app browser with live media detection, real `DownloadManager` queue, offline media vault, and built-in video/audio/image player.

## Features

- **Instant Link Inspector** — Paste any direct HTTPS video, audio, image, or webpage URL (or share a link from another app via `ACTION_SEND`) to inspect headers, file size, and available streams.
- **Built-in Media Browser** — Hardened `WebView` with HTTPS lock status, bookmark management, quick open-media hub shortcuts, and automatic HTML5 media detection (`Scan Media` + floating download badge).
- **Real Download Manager Queue** — Backed by Android's `DownloadManager` and Room persistence, showing live progress, stats (`Active`, `Saved`, `Total Size`), filter tabs, batch `Save All`, retry, and completion notifications.
- **Offline Media Vault** — Organize downloaded and locally imported media (via Android's zero-permission Photo Picker) with storage breakdown bars, search, sort (`Newest`, `Name`, `Size`), category filters, and **Grid / List** view toggle.
- **Built-in Media Player** — Full-screen player with dynamic video aspect ratio, animated audio vinyl visualizer, playback speed (`0.75x`–`2.0x`), loop, mute, ±10s seek, and pinch-to-zoom for images.
- **Adaptive Obsidian Design** — Dark & light Material 3 themes with bundled `Plus Jakarta Sans`, `Inter`, and `JetBrains Mono` typography, edge-to-edge layout, and tablet `NavigationRail`.

## Building an APK Locally

Requirements: **Android Studio** (or **JDK 17+** & Android SDK with API 37).

```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug
```

The compiled APK will be generated at:
```
app/build/outputs/apk/debug/app-debug.apk
```

## GitHub Actions CI

Every push to `main` / `master` (or manual dispatch from the **Actions** tab) runs `.github/workflows/android.yml`, which:
1. Generates a temporary debug keystore if one isn't present.
2. Runs `./gradlew :app:testDebugUnitTest`.
3. Builds `./gradlew :app:assembleDebug`.
4. Uploads **`ClipFetch-debug-apk`** as a downloadable build artifact.

## Usage & Policy Notice

ClipFetch only supports direct public or user-authorized HTTPS media links and open media libraries. It does not bypass DRM, encryption, or platform download restrictions.

<p align="center">
  <img src="docs/screenshots/banner.svg" alt="Crimson Browser — Fast, Safe &amp; Private Dual-Engine Browser for Android Phone &amp; Tablet" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/nandandas2407-web/crimson-browser/actions/workflows/android-apk.yml"><img alt="Build Android APK" src="https://github.com/nandandas2407-web/crimson-browser/actions/workflows/android-apk.yml/badge.svg" /></a>
  <img alt="Android 9+ (API 28–35)" src="https://img.shields.io/badge/Android-9%2B%20(API%2028--35)-34D399?style=flat-square&logo=android&logoColor=white" />
  <img alt="ABI arm64-v8a" src="https://img.shields.io/badge/ABI-arm64--v8a%20(16KB%20ready)-C81E3A?style=flat-square" />
  <img alt="HTTPS-First" src="https://img.shields.io/badge/Security-HTTPS--First%20%2B%20Safe%20Browsing-15803D?style=flat-square" />
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" /></a>
</p>

<p align="center">
  <b>Crimson Browser</b> is a distinct, privacy-hardened Android browser built for <b>both phones and tablets</b>.<br/>
  It bundles the pure <b>Blood Browser engine</b> (cross-compiled to native <code>arm64-v8a</code>) in a single self-contained monorepo,<br/>
  paired with a one-tap hardened <b>System WebView</b> engine toggle for video, DRM, and heavy web apps.
</p>

<p align="center">
  <a href="https://crimson-browser.netlify.app/"><b>🌐 Official Website</b></a> ·
  <a href="https://github.com/nandandas2407-web/crimson-browser/releases/download/v1.0.0/crimson-browser-arm64-debug.apk"><b>⬇ Download v1.0.0 APK</b></a> ·
  <a href="https://crimson-browser.netlify.app/#film">Watch 55s Film</a> ·
  <a href="https://github.com/nandandas2407-web/crimson-browser/issues/new?template=review.yml">Leave a Review</a> ·
  <a href="#visual-showcase">Screenshots</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#security--privacy-hardening">Security</a>
</p>

---

## Visual Showcase

> *Note: The visuals below are UI design previews illustrating the phone, tablet, 404/error page, balanced menu sheet, Reader Mode, and Privacy Shield layouts implemented in this repository.*

### Tablet Workspace (`sw600dp+`) — Edge-to-Edge Tab Strip & Split Panel
<p align="center">
  <img src="docs/screenshots/tablet-workspace.jpg" alt="Crimson Browser Tablet UI Preview with Tab Strip cleanly below status bar and Reader Side Panel" width="96%" />
</p>

### Phone Experience — Start Page, Reader Mode, Privacy Shield, Menu & Default 404
<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-home.jpg" alt="Crimson Browser Phone Start Page Preview" width="100%" /><br/>
      <b>Start Page &amp; Bottom Omnibox</b><br/>
      <sub>Ruby prism branding · HTTPS-First · Burn button</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-menu.jpg" alt="Crimson Browser Balanced 6x3 Menu Sheet Preview" width="100%" /><br/>
      <b>Balanced 6×3 Menu Sheet</b><br/>
      <sub>High-contrast nav · Crimson tools · Privacy shield</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-404.jpg" alt="Crimson Browser Default 404 Error Page Preview" width="100%" /><br/>
      <b>Default 404 &amp; Error Page</b><br/>
      <sub><code>blood://404</code> · Retry · Open in WebView · Diagnostics</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone-reader.jpg" alt="Crimson Browser Reader Mode Preview" width="100%" /><br/>
      <b>Editorial Reader Mode</b><br/>
      <sub>Reading time · Word count · Light / Sepia / Midnight / OLED</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone-privacy.jpg" alt="Crimson Browser Privacy Shield Preview" width="100%" /><br/>
      <b>Crimson Shield &amp; Burn</b><br/>
      <sub>Trackers blocked · HTTPS upgrades · FLAG_SECURE · Panic Burn</sub>
    </td>
  </tr>
</table>

---

## Performance & Responsiveness

Crimson Browser is tuned to feel instantaneous on both phones and high-DPI tablets:

- **Pre-warmed Blood worker process:** Spawns `libblood_browser.so`, loads Android CA roots, and indexes system fonts on `Dispatchers.IO` before you finish typing your first URL.
- **Single-round-trip IPC (`goto_render`, `reload_render`, `back_render`, `forward_render`, `tap_render`):** Navigation, layout, and frame rasterization complete in one binary exchange (skipping bitmap rendering entirely on HTTP 4xx/5xx so the default error page appears immediately).
- **Fast load cadence:** Lowered `settle_ms` from `4000 ms` to `750 ms` and defaults navigation waits to `load` so styled pages paint without stalling on background beacons.
- **Zero-churn frame transport:** `256 KB` buffered stdout pipe (`64 KB` stdin), cached `block_hosts` JSON, reusable `ARGB_8888` `Bitmap`, debounced scroll renders (ignores jitter `< 18 CSS px`), and a crisp `renderScale` cap (`≤ 2.0×`, `≤ 2.2M` px per frame).
- **Edge-to-edge inset safety:** Status bar, display cutout, keyboard IME, and phone gesture/active bar insets are applied cleanly across phone (`bottomToolbarSlot`), tablet (`tabletTabBar`), and all 9 bottom sheets via `BrowserUiKit.applySheetInsets`.

---

## Architecture

<p align="center">
  <img src="docs/screenshots/architecture.svg" alt="Crimson Browser Dual-Engine Process-Isolated Architecture" width="100%" />
</p>

Every Blood-engine tab launches its own isolated OS worker process (`libblood_browser.so`, pure Blood compiled for `aarch64-unknown-linux-android28`) communicating over length-prefixed stdin/stdout binary frames (JSON metadata, raw PDF bytes, raw premultiplied RGBA8 pixels):

- **Crash & memory isolation:** A runaway script, trap, or OOM inside a tab ends only that tab's worker — never the browser UI.
- **Zero C/JNI glue:** Pure Kotlin `ProcessBuilder` framing to a pure Blood `main()` executable (links only Android Bionic `libc.so`, `libm.so`, and `libdl.so`; `0x4000` 16 KB page-aligned).
- **Live Android DNS & diagnostics:** Queries `ConnectivityManager` `LinkProperties.dnsServers` (with `1.1.1.1` / `8.8.8.8` fallback when `/etc/resolv.conf` is absent), drains worker `stderr`, and surfaces expandable diagnostics on the built-in error page.
- **Self-contained monorepo:** The full Blood browser engine source (`engine/pkg/*`) and the Android app (`android/`) live together in one repo.

---

## Phone & Tablet Features

| Area | Phone (`< 600dp`) | Tablet & Foldable (`sw600dp+`) |
|---|---|---|
| **Address bar & navigation** | Movable Top/Bottom pill omnibox (gesture-bar safe), pull-to-refresh | Full desktop toolbar (`←`, `→`, `↻`, `⌂`, wide omnibox) |
| **Tab management** | Tab count badge + grid switcher + tab groups + undo close | **Live horizontal Tab Strip** with `+`, `Private`, and close `×` |
| **Reader Mode & Tools** | Full-height BottomSheet (`A-`/`A+`, 4 themes) | **Side-by-side Split Panel** alongside the live webpage |
| **Dual Engine** | 1-tap `BLOOD` / `WV` toggle in omnibox & menu | 1-tap `BLOOD` / `WV` toggle + auto-fallback on non-arm64 ABIs |
| **Error & 404 Handling** | Built-in `404` / `5xx` / `DNS` / `TLS` / `TIMEOUT` / `ENGINE` page (`blood://404`) | Same, with 1-tap **Open in WebView** & expandable diagnostics |
| **Crimson Tools** | Markdown · HTML · Links · Meta · Tables · CSS Extract · JS Eval · PDF · PNG | Same tools right from the desktop toolbar |
| **Productivity** | Bookmarks & Reading List (JSON import/export), date-grouped History, Find in Page, Downloads Manager, Speed Dial, pinned shortcuts | Same, with generous widescreen layout |
| **Android Integration** | Default browser (`ACTION_VIEW` http/https), Share target (`ACTION_SEND`), `FileProvider` exports, fullscreen video | Multi-window & orientation aware |

### Distinct Crimson Browser Touches
- **One-Tap Burn Button:** Flame icon in the toolbar closes all tabs and wipes history, cookies, cache, and site storage with haptic feedback.
- **Crimson Shield Dashboard:** Dedicated privacy sheet with tracker counts, HTTPS upgrade stats, live toggles, and a shareable **Privacy Report**.
- **Enhanced Reader Mode:** Word count, estimated reading time (`~3 min read`), and 4 editorial palettes (**Light**, **Sepia**, **Midnight**, **OLED Black**).
- **Tablet Productivity:** Desktop-style tab strip and split side panel designed for 7"–13" tablets and unfolded foldables.

---

## Security & Privacy Hardening

| Protection | Status | Details |
|---|---|---|
| **HTTPS-First Mode** | **ON by default** | Auto-upgrades remote `http://` links to `https://` and tracks upgrades |
| **On-device Safe Browsing Guard** | **ON by default** | Warns on credential-in-URL phishing (`user@host`), punycode homographs (`xn--`), risky schemes (`javascript:`, `file:`, `content:`), raw public HTTP IPs, and direct executable downloads |
| **Ad, Tracker & Miner Blocker** | **ON by default** | Curated domain blocklist shared by both engines (ads, analytics, fingerprinters, cryptominers) with per-site pause |
| **Cleartext Traffic Policy** | **Blocked remotely** | `usesCleartextTraffic="false"` + `network_security_config.xml` (loopback dev hosts exempted) |
| **Hardened WebView Sandbox** | **Enforced** | `allowFileAccess=false`, `allowContentAccess=false`, `allowFileAccessFromFileURLs=false`, `allowUniversalAccessFromFileURLs=false`, `safeBrowsingEnabled=true`, popup blocker ON |
| **Cloud Backup Exclusion** | **Enforced** | `allowBackup="false"` with explicit `data_extraction_rules.xml` & `backup_rules.xml` |
| **External Intent Guard** | **ON by default** | Prompts user before launching `tel:`, `mailto:`, `intent://`, or other external apps |
| **Private Tab Hardening** | **Enforced** | Ephemeral cookies/cache/history + optional `FLAG_SECURE` screenshot & recents blocking |

> **Security Disclosure:** The bundled Blood Browser engine is **pre-alpha and its custom TLS code has not yet had a third-party security audit**. Use the 1-tap **WebView** engine toggle for sensitive banking, authentication, or high-risk browsing sessions.

---

## Download APK (GitHub Actions)

Every push to `main` and every `v*` tag automatically runs [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml) to:
1. Run Android unit tests (`AdBlockerTest`, `SafeBrowsingGuardTest`, `ErrorPageModelTest`).
2. Install the pinned Blood `0.0.21` toolchain & Android NDK `r28c`.
3. Cross-compile `engine/pkg/android` → `libblood_browser.so` (`arm64-v8a`, `BLOOD_CPU=generic`, 16 KB page-aligned).
4. Verify ELF dependencies (`libc.so`, `libm.so`, `libdl.so` only).
5. Build and upload **`crimson-browser-arm64-debug.apk`** and **`crimson-browser-arm64-release-unsigned.apk`** as downloadable workflow artifacts (and attach them to GitHub Releases on `v*` tags).

To install:
1. Open the **Actions** tab → latest green **Build Crimson Browser APK** run.
2. Download the `crimson-browser-arm64-debug` artifact ZIP and extract the `.apk`.
3. Install on any Android 9+ (`arm64-v8a`) phone or tablet:
   ```sh
   adb install -r crimson-browser-arm64-debug.apk
   ```

---

## Repository Structure

```text
crimson-browser/
├── .github/workflows/android-apk.yml   # Automated Blood engine + APK build & release CI
├── docs/screenshots/                   # SVG banner, architecture diagram & UI previews
├── engine/                             # Folded Blood Browser engine source (pure Blood)
│   ├── workspace.blood                 # Pinned Blood 0.0.21 workspace
│   ├── package.lock                    # Verified dependency lockfile
│   └── pkg/                            # Core engine packages + pkg/android worker & build script
├── android/                            # Crimson Browser Android app (Kotlin · Material 3)
│   ├── app/src/main/res/layout/        # Phone UI (bottom/top movable omnibox)
│   ├── app/src/main/res/layout-sw600dp/# Tablet & foldable UI (tab strip + split side panel)
│   └── app/src/test/                   # JUnit tests (AdBlocker, SafeBrowsingGuard)
├── LICENSE                             # MIT License
└── THIRD-PARTY.md                      # Preserved upstream & font notices
```

---

## Build Locally

Prerequisites: **Linux x86-64** (20 GB RAM + swap), **JDK 21**, **Gradle 8.8**, **Clang 18**, **Android SDK 35**, **Android NDK r28c** (`28.2.13676358`), and **Blood `0.0.21`**.

```sh
# 1. Cross-compile the native Blood engine worker (arm64-v8a)
./engine/pkg/android/build-android.sh

# 2. Run unit tests & build the APK
cd android
ANDROID_HOME=/opt/android-sdk gradle testDebugUnitTest assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```

---

## Credits, License & Attribution

- **Created & maintained by [@nandandas2407-web](https://github.com/nandandas2407-web)** — Crimson Browser Android app, elevated Material 3 phone & tablet UI, Extension System + AI Agent Guide, DevTools/Inspect Element, security hardening, CI workflow, and branding (released under the [MIT License](LICENSE)).
- Powered by the **[Blood Browser](https://github.com/context-dot-dev/blood-browser)** engine by Context.dev (MIT) and the **[Blood Language](https://github.com/anomalyco/blood)** (MIT). Third-party notices and font licenses are preserved in [THIRD-PARTY.md](THIRD-PARTY.md) and [UNICODE-LICENSE.txt](UNICODE-LICENSE.txt).

<p align="center">
  <img src="docs/screenshots/banner.svg" alt="Crimson Browser — Open-Source Dual-Engine Android Browser with uBlock Origin, Video Downloader & Local MCP" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/nandandas2407-web/crimson-browser/releases/latest"><img alt="Latest Release" src="https://img.shields.io/github/v/release/nandandas2407-web/crimson-browser?color=C81E3A&style=flat-square" /></a>
  <a href="https://github.com/nandandas2407-web/crimson-browser/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/nandandas2407-web/crimson-browser/total?color=15803D&style=flat-square" /></a>
  <a href="https://github.com/nandandas2407-web/crimson-browser/stargazers"><img alt="GitHub Stars" src="https://img.shields.io/github/stars/nandandas2407-web/crimson-browser?color=E5A00D&style=flat-square" /></a>
  <a href="https://github.com/nandandas2407-web/crimson-browser/actions/workflows/android-apk.yml"><img alt="Build Android APK" src="https://github.com/nandandas2407-web/crimson-browser/actions/workflows/android-apk.yml/badge.svg" /></a>
  <img alt="Android 9+ (arm64-v8a)" src="https://img.shields.io/badge/Android-9%2B%20(arm64--v8a)-34D399?style=flat-square&logo=android&logoColor=white" />
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" /></a>
</p>

<p align="center">
  <b>Crimson Browser</b> is a free, open-source, privacy-hardened browser for <b>Android phones &amp; tablets</b>.<br/>
  Built-in <b>uBlock Origin filter lists (30,000+ rules)</b> · <b>Video &amp; file downloader</b> · <b>Dual-engine tabs</b> (native worker + hardened WebView) · <b>Tablet split view</b> · <b>Opt-in local MCP server</b> for AI agents.
</p>

<p align="center">
  <a href="https://crimson-browser.netlify.app/"><b>Official Website &amp; 55s Film</b></a> ·
  <a href="https://github.com/nandandas2407-web/crimson-browser/releases/download/v1.0.1/crimson-browser-arm64-debug.apk"><b>Download v1.0.1 APK</b></a> ·
  <a href="https://github.com/nandandas2407-web/crimson-browser/issues/new?template=review.yml"><b>Leave a Review</b></a> ·
  <a href="https://github.com/nandandas2407-web/crimson-browser/discussions">Discussions</a> ·
  <a href="#visual-showcase">Screenshots</a> ·
  <a href="#control-from-your-computer-mcp">MCP Setup</a>
</p>

---

## Why People Star Crimson Browser

| Feature | What You Actually Get |
|---|---|
| **uBlock Origin Filters (Built-in)** | Bundles **30,000+ rules** from `gorhill/uBlock` (`uAssetsCDN` — Ads, Privacy, Badware, Quick Fixes, EasyList, EasyPrivacy & Peter Lowe) + `@@||` exceptions, `$3p` rules & cosmetic CSS hiding. Works offline on first launch and auto-updates daily. |
| **Video & File Downloader** | Direct MP4/MKV/WEBM/MP3/PDF/ZIP/APK downloads in **both** Blood & WebView, `blob:`/`data:` support, `Cookie` + `Referer` headers, live progress polling, `MediaStore` streaming fallback, long-press save, and **Grab video / media on this page**. |
| **Dual Engine Per Tab** | Process-isolated native worker (`libblood_browser.so`, zero C/JNI glue, 16 KB ready) + 1-tap hardened **System WebView** switch for DRM video, banking & logins. |
| **Real Tablet & Phone UX** | Bottom/top pill omnibox on phones (gesture-bar safe) · live horizontal **tab strip** & side-by-side **Reader split panel** on tablets (`sw600dp+`) · tab groups, search & hardware keyboard shortcuts. |
| **Privacy & Burn Button** | HTTPS-First, on-device Safe Browsing guard, isolated private tabs (`FLAG_SECURE`, cookies work locally without leaking into Downloads), `allowBackup="false"`, and 1-tap **Burn** nuke button. |
| **Extensions & Reader Mode** | `.zip` extensions (`manifest.json` + permission prompt + copyable AI build guide) · editorial Reader Mode (Light / Sepia / Midnight / OLED, TTS, offline `.md`, translate). |
| **Local MCP Server (AI Agents)** | Opt-in Streamable HTTP server at `http://127.0.0.1:9222/mcp` over `adb forward`. Off by default, bearer token, `Origin` blocked, private tabs hidden, confirmation prompt before submits/buys/deletes, and live **Stop** banner. |

> **Honest Security Note:** The bundled native Blood engine is **pre-alpha and its custom TLS stack has not yet undergone a third-party audit**. Tap the **WV (WebView)** badge in the omnibox for banking, logins, or sensitive sessions.

---

## Visual Showcase

### Tablet Workspace (`sw600dp+`) — Edge-to-Edge Tab Strip & Quick Shortcuts
<p align="center">
  <img src="docs/screenshots/tablet-workspace.jpg" alt="Crimson Browser Tablet UI with live tab strip and shortcut grid" width="96%" />
</p>

### Phone Experience — Start Page, Menu, Default 404, Reader Mode & Privacy Shield
<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-home.jpg" alt="Crimson Browser Phone Start Page" width="100%" /><br/>
      <b>Start Page &amp; Bottom Omnibox</b><br/>
      <sub>Ruby prism · HTTPS-First · Burn button</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-menu.jpg" alt="Crimson Browser Balanced 6x3 Menu Sheet" width="100%" /><br/>
      <b>Balanced 6×3 Menu Sheet</b><br/>
      <sub>Navigation · Tools · Extensions · Shield</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone-404.jpg" alt="Crimson Browser Default 404 Error Page" width="100%" /><br/>
      <b>Default 404 &amp; Diagnostics</b><br/>
      <sub><code>blood://404</code> · Retry · Open in WebView</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone-reader.jpg" alt="Crimson Browser Reader Mode" width="100%" /><br/>
      <b>Editorial Reader Mode</b><br/>
      <sub>Reading time · TTS · Light / Sepia / Midnight / OLED</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone-privacy.jpg" alt="Crimson Shield Privacy Dashboard" width="100%" /><br/>
      <b>Crimson Shield (uBlock)</b><br/>
      <sub>30,000+ rules · HTTPS upgrades · FLAG_SECURE · Burn</sub>
    </td>
  </tr>
</table>

---

## Install in 10 Seconds (`v1.0.1`)

1. Download **[`crimson-browser-arm64-debug.apk`](https://github.com/nandandas2407-web/crimson-browser/releases/download/v1.0.1/crimson-browser-arm64-debug.apk)** (Android 9+, `arm64-v8a`, 16 KB page-size ready).
2. Open the APK on your phone/tablet (or install over USB):
   ```sh
   adb install -r crimson-browser-arm64-debug.apk
   ```
3. All releases & checksums: **[GitHub Releases](https://github.com/nandandas2407-web/crimson-browser/releases)** · Website: **[crimson-browser.netlify.app](https://crimson-browser.netlify.app/)**

*(v1.0.1 is CI debug-signed for easy sideloading; a release-signed build for IzzyOnDroid / F-Droid is planned next.)*

---

## Control From Your Computer (MCP)

Enable **Settings → Enable local MCP server**, copy your random bearer token, then forward port `9222` over USB:

```sh
adb forward tcp:9222 tcp:9222
curl -X POST http://127.0.0.1:9222/mcp \
  -H "Authorization: Bearer <YOUR_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
```

Drop it into any Streamable HTTP MCP client:

```json
{
  "mcpServers": {
    "crimson-browser": {
      "url": "http://127.0.0.1:9222/mcp",
      "headers": {
        "Authorization": "Bearer <YOUR_TOKEN>"
      }
    }
  }
}
```

Tools: `goto`, `back`, `forward`, `markdown`, `links`, `click`, `fill`, `press`, `scroll`, `screenshot`, `tabs` (`list` / `open` / `switch` / `close`).

---

## Architecture

<p align="center">
  <img src="docs/screenshots/architecture.svg" alt="Crimson Browser Dual-Engine Process-Isolated Architecture" width="100%" />
</p>

Every Blood-engine tab launches its own isolated OS worker process (`libblood_browser.so`, pure Blood compiled for `aarch64-unknown-linux-android28`, zero C/JNI glue) communicating over length-prefixed stdin/stdout binary frames. If a page crashes or stalls, only that tab's worker restarts.

- **`android/`** — Kotlin Material 3 app (phone + `sw600dp+` tablet), uBlock filter engine, `DownloadHelper`, MCP server, 27 JVM unit tests
- **`engine/`** — Complete Blood browser engine source (`pkg/android`, `pkg/netio`, `pkg/engine`)
- **`website/`** — Official editorial landing page deployed live to [crimson-browser.netlify.app](https://crimson-browser.netlify.app/)

---

## Build & Test Locally

```sh
cd android
gradle testDebugUnitTest --no-daemon
gradle assembleDebug --no-daemon
```

See [CONTRIBUTING.md](CONTRIBUTING.md) if you want to help test devices, fix bugs, or ship features!

---

## Support the Project

If Crimson Browser saved you from a tracker-packed page or worked cleanly on your tablet:
- **[Star this repository](https://github.com/nandandas2407-web/crimson-browser)** — genuinely helps more Android users find it
- **[Leave an honest device review](https://github.com/nandandas2407-web/crimson-browser/issues/new?template=review.yml)** — consented reviews appear automatically on the website

<p align="center">
  <a href="https://star-history.com/#nandandas2407-web/crimson-browser&Date">
    <img src="https://api.star-history.com/svg?repos=nandandas2407-web/crimson-browser&type=Date" alt="Crimson Browser Star History" width="76%" />
  </a>
</p>

---

## Credits & License

- Created & maintained by **Nandan Das ([@nandandas2407-web](https://github.com/nandandas2407-web))**
- Bundled ad/tracker filter lists derived from **[gorhill/uBlock](https://github.com/gorhill/uBlock)**, **[uBlockOrigin/uAssets](https://github.com/uBlockOrigin/uAssets)** (GPL-3.0), EasyList, EasyPrivacy & Peter Lowe's list (`android/app/src/main/assets/ublock/NOTICE.txt`)
- Engine derived from [context-dot-dev/blood-browser](https://github.com/context-dot-dev/blood-browser) / [anomalyco/blood](https://github.com/anomalyco/blood)
- Licensed under the **[MIT License](LICENSE)**

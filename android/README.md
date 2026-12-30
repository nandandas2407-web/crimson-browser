# Blood Browser for Android

A full-featured Android mobile browser powered by the real **[Blood Browser](https://github.com/context-dot-dev/blood-browser)** engine cross-compiled to `arm64-v8a` (`libblood_browser.so`, Android API 28+), with a per-tab System WebView compatibility toggle for video, DRM, and heavy web apps.

## Features

- **Dual Engine Architecture**
  - **Blood Native Engine (default):** Real `blood-browser` HTML, CSS, JavaScript, DOM, layout, paint, raster, fonts, SVG, WebCrypto, WebGL, HTTP/1.1+2, TLS, Brotli, cookies, and cache compiled directly from Blood to `libblood_browser.so` (`arm64-v8a`).
  - **Android System WebView (per-tab toggle):** Tap the `BLOOD` / `WV` pill in the address bar or menu to switch any tab seamlessly to System WebView for audio/video playback, WebRTC, DRM, or anti-bot sites.
- **Mobile Browser Features**
  - Movable **top or bottom omnibox** with smart URL/search detection, instant bookmark & history autocomplete, HTTPS security padlock dialog, pull-to-refresh, and loading progress bar.
  - **Multi-tab management:** Grid switcher, new tab, **Incognito / Private tabs** (ephemeral session + optional `FLAG_SECURE`), duplicate tab, tab groups, undo close tab, close all, session restore.
  - **New Tab / Start Page:** Search bar, customizable Speed Dial shortcuts, tracker/page counters, engine status badge.
  - **Bookmarks & Reading List:** Folders, search, JSON export/import, star toggle.
  - **Browsing History:** Grouped by date, search, delete entry, clear browsing data by time range (history, cookies, cache, storage).
  - **Find in Page:** Match counter + prev/next controls (Blood engine text search & WebView highlight).
  - **Downloads Manager:** Track downloads, exported PDFs, and screenshots; open/share/delete via `FileProvider`.
  - **Privacy & Security:** Built-in ad & tracker domain blocker (shared by both engines) with per-site allowlist, HTTPS-only upgrade, Do Not Track, block 3rd-party cookies, JavaScript toggle, Data Saver, HTTP/HTTPS/SOCKS5 proxy, custom User-Agent.
  - **Appearance & Accessibility:** Light / Dark / System Material 3 theme, Force Dark web pages, text zoom (`50%`–`200%`), desktop site toggle per tab, fullscreen video support, `ACTION_VIEW` default browser intent filter, `ACTION_SEND` share receiver, pinned home screen shortcuts.
- **Blood Engine Built-in Tools**
  - **Reader Mode:** Distraction-free reading powered by Blood's `extract.markdown(main_only: true)` with Light/Sepia/Dark themes and font scaling.
  - **Blood Tools Sheet:** Live **Markdown**, **HTML source**, **Links**, **Metadata**, **Tables (JSON)**, **Structured CSS Selector Extract**, **JS Eval Console**, **Save PDF**, and **Save Screenshot (PNG)**.

## Building

1. **Cross-compile the Blood native engine (`libblood_browser.so`)**:
   ```sh
   cd ../blood-browser
   ANDROID_NDK_HOME=/path/to/android-ndk-r28c \
     BLOOD_CC=/path/to/blood-android-cc-wrapper \
     blood build android.session_run --target android-arm64 --emit cdylib \
       -o ../blood-browser-android/app/src/main/jniLibs/arm64-v8a/libblood_browser.so
   ```
2. **Build the Android APK**:
   ```sh
   ANDROID_HOME=/path/to/android-sdk gradle testDebugUnitTest assembleDebug
   ```

## Notes & Limitations

- The Blood native engine targets `arm64-v8a` (Android 9 / API 28+). On unsupported ABIs (such as x86_64 emulators), tabs automatically fall back to System WebView.
- Blood Browser's native engine is pre-alpha and unaudited; do not use it for sensitive production secrets.

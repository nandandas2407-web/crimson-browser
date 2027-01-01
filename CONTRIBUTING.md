# Contributing to Crimson Browser

Thanks for checking out Crimson Browser! Real-device testing, bug reports, honest reviews, and clean pull requests are the best ways to help this project grow.

## Quick Ways to Help

1. **Star the repo** — helps more Android and open-source developers discover it.
2. **Test on your phone or tablet** — especially Android 9–15 devices, foldables, and tablets (`sw600dp+`).
3. **Leave an honest review** — use the [Review Form](https://github.com/nandandas2407-web/crimson-browser/issues/new?template=review.yml). Reviews that opt in appear on [crimson-browser.netlify.app](https://crimson-browser.netlify.app/#reviews).
4. **Report bugs with details** — use the [Bug Report Form](https://github.com/nandandas2407-web/crimson-browser/issues/new?template=bug_report.yml) and include device model, Android version, and engine (`Native` vs `WebView`).

## Building & Testing Locally

```bash
# Android JVM unit tests
cd android
gradle testDebugUnitTest --no-daemon

# Debug APK (uses arm64-v8a libblood_browser.so when built in CI or via NDK)
gradle assembleDebug --no-daemon
```

## Pull Request Guidelines

- Keep changes focused and small (one bug or feature per PR).
- Run `gradle testDebugUnitTest --no-daemon` before opening a PR.
- Add unit tests for logic changes in `engine/`, `data/`, or `mcp/`.
- Preserve the honest pre-alpha TLS note when describing the native engine.
- Never commit `.apk`, `.so`, `.kotlin/`, or personal keystores/tokens.

## Security Issues

Please see [`website/.well-known/security.txt`](website/.well-known/security.txt) or open a report describing non-sensitive reproduction steps. Never paste passwords, cookies, or private tokens into public issues.

# Wasl

An unofficial Kotlin library that puts [TensorPass AI Connect](https://www.npmjs.com/package/@tensorpass/aiconnect) in Jetpack Compose apps. It is not made or endorsed by TensorPass. The names are provisional.

The app keeps the tools, the approvals and the data. The web page only talks to the model.

| Mode | What the user sees | Accounts |
| --- | --- | --- |
| Full screen | A Compose chat, with the SDK in a covered WebView | OpenRouter, TensorPass plan |
| Browser sheet | Compose on top, the SDK's own chat in a Partial Custom Tab | All of those, free answers and the wallet |

## Status

| Part | State |
| --- | --- |
| `:wasl-core` | Built and tested on the JVM |
| `web/` | Built, tested with vitest and tried in desktop Chromium |
| `:wasl-android` | Covered WebView engine, sign-in, chat, approval card, account screen and sealed storage. No browser sheet yet |
| Azma, LGTM | Not started |
| 16 checks on a real phone | None run. 6 passed on an emulator, see [SPIKE.md](docs/SPIKE.md) |

Nothing here has run on a real phone yet.

## Layout

- `wasl-core`: the protocol, grants, tool host, approval desk, chat controller, and the engine and sheet logic. Pure Kotlin.
- `wasl-android`: the locked WebView, the bridge, sign-in, the Compose chat, approval card and account screen, their Arabic and English text, and the Keystore storage.
- `spike`: a debug app for the checks in SPIKE.md, and a demo of the screens that needs no account.
- `web/src/engine.ts`: runs the SDK inside the WebView.
- `web/src/sheet.tsx`, `web/src/home.tsx`: the pages hosted on your domain.
- `web/contract`: tests of the SDK behaviour Wasl relies on. Run them before moving to another SDK version.

## Build and test

JDK 21 and Node 22.18 or newer.

```bash
./gradlew :wasl-core:test
cd web
npm ci --ignore-scripts
npm test
npm run check
npm run build:engine
```

The Android modules need SDK platform 37.1, its path in `local.properties`, and `npm ci` done in `web`:

```bash
./gradlew :wasl-android:testDebugUnitTest lintDebug assembleDebug
```

The storage test needs an emulator or a phone:

```bash
./gradlew :wasl-android:connectedDebugAndroidTest
```

The hosted pages need your own settings:

```bash
WASL_SITE_KEY=... \
WASL_ANDROID_PACKAGES=com.example.app \
WASL_CERT_FINGERPRINTS=AB:CD:... \
npm run build:site
```

`web/dist/site` then holds the pages, `assetlinks.json` and a `_headers` file in the format Netlify reads. Another host needs the same headers in its own format.

## Rules for the code

Tests come first, and code has no comments. `tools/no-comments.sh` checks the second rule in CI. Reasons live in [DECISIONS.md](docs/DECISIONS.md), and the threat model in [SECURITY.md](docs/SECURITY.md).

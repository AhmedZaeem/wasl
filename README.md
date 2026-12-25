# Wasl

An unofficial Kotlin library that puts [TensorPass AI Connect](https://www.npmjs.com/package/@tensorpass/aiconnect) in Jetpack Compose apps. It is not made or endorsed by TensorPass. The names are provisional.

```kotlin
val wasl = rememberWasl {
    instructions = "You help people plan trips. Keep answers short."
}
WaslScreen(wasl, title = "Trip helper")
```

This is a whole chat screen. Each user answers with the AI account in their TensorPass app, so your app needs no API key and no server. You can give the AI [tools](docs/guides/tools.md) written in Kotlin. A tool that changes something runs only after the user approves it on a card drawn by your app.

<img src="docs/images/expenses-card.png" width="270" alt="A card that asks to add an expense"> <img src="docs/images/expenses-added.png" width="270" alt="The expense in the list, with the chat under it"> <img src="docs/images/expenses-delete.png" width="270" alt="A card that asks to hold before a deletion">

## Documentation

The documentation is at [ahmedzaeem.github.io/wasl](https://ahmedzaeem.github.io/wasl/). The same pages are in this repository:

- [Installation](docs/installation.md) and [quickstart](docs/quickstart.md)
- [Tutorial: an expense list](docs/tutorial.md)
- Guides: [chat screens](docs/guides/chat.md), [tools](docs/guides/tools.md), [approvals](docs/guides/approvals.md), [connection](docs/guides/connection.md), [demo mode and tests](docs/guides/demo-and-testing.md), [XML layouts and Java](docs/guides/views.md), [other ways to answer](docs/guides/engines.md)
- [Reference](docs/reference/index.md) and [error codes](docs/errors.md)
- [Troubleshooting](docs/troubleshooting.md)

To read it as a website on your computer:

```bash
pip install -r tools/docs-requirements.txt
mkdocs serve
```

## Status

| Part | State |
| --- | --- |
| `:wasl-core` | Built and tested on the JVM |
| `web/` | Built, tested with vitest and tried in desktop Chromium |
| `:wasl-android` | Covered WebView engine, sign-in, chat, approval card, account screen, sealed storage and the browser sheet. The wallet page answered with a real account on a phone. The sheet and the hosted page exchanged messages there without one |
| `:samples` | The apps of the documentation, with an expense list in demo mode |
| `:lgtm-core` | Challenges, grading, week plan, code review and the tools the model can call. Tested on the JVM |
| `:lgtm` | App with 12 challenges, a coach and code review, on the TensorPass wallet. Tried with the real wallet on one phone |
| Azma | On hold |
| 16 checks on a real phone | 6 passed on one phone and on an emulator. 10 not run, see [SPIKE.md](docs/SPIKE.md) |

An earlier demo of LGTM, the storage, the locked WebView and the browser sheet ran on one phone, a realme 12 Pro 5G. The wallet page also ran there with TensorPass 0.2.5 and an OpenRouter account: approval, question, tool and answer. [TESTED.md](docs/TESTED.md) lists what was tried.

## Layout

- `wasl-core`: the `Wasl` object, the tool builder, demo mode, the protocol, grants, tool host, approval desk, chat controller, and the engine and sheet logic. Pure Kotlin.
- `wasl-android`: the locked WebView, the bridge, sign-in, the Compose chat, approval card and account screen, the browser sheet, their Arabic and English text, and the Keystore storage.
- `samples`: the code in the documentation, as an app you can run. `tools/check-docs.py` compares the two in CI.
- `lgtm-core`: the rules of LGTM, a daily code challenge. Pure Kotlin.
- `lgtm`: the LGTM app, in English and Arabic.
- `spike`: a debug app for the checks in SPIKE.md, and a demo of the screens that needs no account.
- `web/src/engine.ts`: runs the SDK inside the WebView.
- `web/src/bridge.tsx`: runs the same engine in a browser tab, so the answers can come from the wallet.
- `web/src/local.tsx`: the same page served by the app itself on the phone, with no website. `BrowserTabEngine.local` opens it.
- `web/src/sheet.tsx`, `web/src/home.tsx`: the pages hosted on your domain.
- `web/contract`: tests of the SDK behaviour Wasl relies on. Run them before moving to another SDK version.

## Build and test

JDK 21 and Node 22.18 or newer.

```bash
./gradlew :wasl-core:test :lgtm-core:test
cd web
npm ci --ignore-scripts
npm test
npm run check
npm run build:engine
```

The Android modules need SDK platform 37.1, its path in `local.properties`, and `npm ci` done in `web`:

```bash
./gradlew :wasl-android:testDebugUnitTest :samples:testDebugUnitTest :lgtm:testDebugUnitTest lintDebug assembleDebug
```

The storage test needs an emulator or a phone:

```bash
./gradlew :wasl-android:connectedDebugAndroidTest
```

The hosted pages need your own settings. `WASL_SITE_KEY` is optional: without it there are no free answers and no TensorPass plan, but the wallet still works.

```bash
WASL_SITE_KEY=... \
WASL_ANDROID_PACKAGES=com.example.app \
WASL_CERT_FINGERPRINTS=AB:CD:... \
npm run build:site
```

`web/dist/site` then holds the pages, `assetlinks.json`, a `_headers` file for Netlify and `.htaccess` files for Apache and LiteSpeed. Another host needs the same headers in its own format. Check them with `curl -I` after the upload.

## LGTM

A daily code challenge. The app shows a short piece of code, you tap the lines with the problem, and the score comes at once. Two challenges are design questions that you answer in the talk.

- **Challenges:** 12 are built in. The coach can write more, and each one is added only after you approve it.
- **Coach:** a chat that knows your results. It can change your week, also with your approval.
- **My code:** paste your own code. The review puts its notes on the lines.

<img src="docs/images/lgtm-code-en.png" width="270" alt="Kotlin code with two lines picked"> <img src="docs/images/lgtm-coach-ar-dark.png" width="270" alt="The coach in Arabic, in the dark theme"> <img src="docs/images/lgtm-today-en.png" width="270" alt="Today's challenge and the week plan">

The challenges, hints and scores work offline. The talk, the coach and the review need the TensorPass app. LGTM opens its page there and you approve it once for each start of the app. The wallet picks the account and the model.

What you write, your results and the open code then go to the AI provider you chose in the wallet. Everything else stays in one file on the phone, and Settings can delete it.

To run it, connect a phone or an emulator with Android 10 or newer:

```bash
./gradlew :lgtm:installDebug
```

Then open LGTM from the launcher. `:lgtm:assembleRelease` makes the small build to pass around. It is signed with the debug key of the computer that built it, so it is not for a store. It follows the language and theme of the phone.

### The answer key

The app grades lines without a network. The model does not get the answer key until `reveal_issue` runs, but it does see the code and may find the problem on its own. Its instructions tell it to keep quiet, which is a request and not a guarantee. In a design challenge the model has the rubric from the start, because it has to match it against what the user wrote.

## Rules for the code

Tests come first, and code has no comments. `tools/no-comments.sh` checks the second rule in CI. Reasons live in [DECISIONS.md](docs/DECISIONS.md), and the threat model in [SECURITY.md](docs/SECURITY.md).

## License

[Apache License 2.0](LICENSE), the same as AI Connect. The LGTM app also carries the JetBrains Mono font, which is under the [SIL Open Font License](lgtm/src/main/assets/fonts/JetBrainsMono-OFL.txt). The documentation site uses it too, with [Readex Pro](docs/assets/fonts/ReadexPro-OFL.txt).

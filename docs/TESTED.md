# What was tested

24 and 25 December 2026, on Linux.

- **`:wasl-core`:** 198 JUnit tests.
- **`:lgtm-core`:** 99 JUnit tests. The five bug challenges are compiled or run in their broken and fixed forms, one of them in `:lgtm` with Compose. The five review challenges were only read.
- **`:wasl-android`:** 225 JUnit tests, on Robolectric at API 36 where they need Android.
- **`:lgtm`:** 54 JUnit tests on Robolectric, with a scripted stand-in for the wallet: the code view, solving, giving up, hints, design, the talk, the coach writing a challenge, the review of pasted code, connecting and disconnecting, deleting everything, and coming back after the process dies.
- **`:lgtm` 0.2 on an emulator**, without the wallet: every tab, a challenge and its talk in English light, Arabic dark and Arabic light at 200% font, and the coach in landscape. A wrong and a right pick, giving up, a hint, a saved design answer, pasting and deleting code, and deleting everything.
- **The earlier demo of `:lgtm` on an emulator**, Android 17, in airplane mode: every challenge opened in Arabic and English, light and dark, and at 200% font in Arabic light and English dark. A wrong and a right pick, a hint, giving up, finishing a design, a declined and an approved plan change, a card kept open through a rotation, landscape, and the process killed with a line picked.
- **The same demo on a realme 12 Pro 5G**, Android 16, in English, dark, at 100% font: a wrong and a right pick, a hint, finishing a design with one point, a declined and an approved plan change, a card kept open through a rotation, landscape, and the process killed with lines picked. The phone showed code in its own font, which is not fixed width, so LGTM now has JetBrains Mono inside.
- **`:lgtm` 0.2, release build, on the same phone with TensorPass 0.2.5**, 25 December 2026: linking, a hint, the coach, a review of typed code with its note on the right line, an answer of 28 s that woke the wallet's page and went on, a challenge written by the coach and approved, and a declined plan change that left the week as it was. In English and dark.
- **`:samples` 0.1.0 on an emulator**, Android 17, with scripted answers: an approved expense, a deletion with a short tap that did nothing and a full hold that worked, the connect card without TensorPass, a rotation with text in the field, and the chat inside an XML layout with the keyboard open. Light, dark and Arabic. `:samples` also has 3 JUnit tests.
- **`:samples` 0.1.0 on the realme with TensorPass 0.2.5 and an OpenRouter account**, 25 December 2026, in English: linking, a question that read the list, an added expense, a declined change that left the list as it was, a deletion with a short tap that did nothing and a full hold that worked, and a rotation. Answers and cards took 3 to 11 s, one took 15 to 19 s.
- **A new project with Wasl from `mavenLocal()`**, written by hand with the settings of Android Studio's template (Kotlin 2.2.10, Java 11, backup on): it built, opened and used a tool that returns a `@Serializable` class. A release build with R8 showed the connect card and played a scripted chat with two approvals. Kotlin 2.3.20 was only built.
- **`KeystoreSealedStore` on the same realme**: 5 tests with the real Keystore. The key was held in the TEE. This phone has no StrongBox.
- **WebView checks and the browser sheet on the same phone**: B1, B2, B3, B7, B8 and B9, and the sheet in Brave. See [SPIKE.md](SPIKE.md).
- **`KeystoreSealedStore` on an emulator**, Android 17: 5 tests with the real Keystore. The key was held in software.
- **Chat, approval card and account screen on the same emulator**, with `ScriptedAiEngine` and the real `ToolHost`: Arabic and English in light and dark, Arabic light and English dark at 200% font. An approval, a hold in progress, a decline.
- **Browser sheet on the emulator**, Chrome 158 and `https://example.com`: see [SPIKE.md](SPIKE.md). The site is not linked to the app, so no message was exchanged.
- **WebView checks on the emulator**: see [SPIKE.md](SPIKE.md).
- **`web/`:** 84 vitest tests in jsdom, 13 of them on the installed SDK 0.1.26.
- **Engine page in desktop Chromium**, with its CSP and a stand-in for OpenRouter: greeting, sign-in, return, connected state, one approval, one tool call, a streamed answer, and a blocked request to another host.
- **Hosted pages in desktop Chromium**, with the generated headers: home, return page, and the sheet before and after an app links to it.

Not tested: `rememberWasl` with the real wallet, because that run used `Wasl.wallet`; an approval declined inside TensorPass; Arabic, the light theme or a larger font on a phone, a second phone, a tablet, TalkBack by ear, StrongBox, a window covering the card, a Custom Tab sign-in, the sheet with its hosted page, a browser other than Chrome and Brave, or a real domain.

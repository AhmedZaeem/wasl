# What was tested

24 December 2026, on Linux.

- **`:wasl-core`:** 130 JUnit tests.
- **`:lgtm-core`:** 64 JUnit tests. Two of the challenges are compiled and run in their broken and fixed forms. The other two code challenges were only read.
- **`:wasl-android`:** 138 JUnit tests, on Robolectric at API 36 where they need Android.
- **`:lgtm`:** 28 JUnit tests on Robolectric: the code view, solving, giving up, the design challenge, the talk, approving and declining, and coming back after the process dies.
- **`:lgtm` on an emulator**, Android 17, in airplane mode: every challenge opened in Arabic and English, light and dark, and at 200% font in Arabic light and English dark. A wrong and a right pick, a hint, giving up, finishing a design, a declined and an approved plan change, a card kept open through a rotation, landscape, and the process killed with a line picked.
- **`:lgtm` on a realme 12 Pro 5G**, Android 16, in English, dark, at 100% font: a wrong and a right pick, a hint, finishing a design with one point, a declined and an approved plan change, a card kept open through a rotation, landscape, and the process killed with lines picked. The phone shows code in its own font, which is not fixed width.
- **`KeystoreSealedStore` on the same phone**: 5 tests with the real Keystore. The key was held in the TEE. This phone has no StrongBox.
- **WebView checks and the browser sheet on the same phone**: B1, B2, B3, B7, B8 and B9, and the sheet in Brave. See [SPIKE.md](SPIKE.md).
- **`KeystoreSealedStore` on an emulator**, Android 17: 5 tests with the real Keystore. The key was held in software.
- **Chat, approval card and account screen on the same emulator**, with `ScriptedAiEngine` and the real `ToolHost`: Arabic and English in light and dark, Arabic light and English dark at 200% font. An approval, a hold in progress, a decline.
- **Browser sheet on the emulator**, Chrome 158 and `https://example.com`: see [SPIKE.md](SPIKE.md). The site is not linked to the app, so no message was exchanged.
- **WebView checks on the emulator**: see [SPIKE.md](SPIKE.md).
- **`web/`:** 84 vitest tests in jsdom, 13 of them on the installed SDK 0.1.26.
- **Engine page in desktop Chromium**, with its CSP and a stand-in for OpenRouter: greeting, sign-in, return, connected state, one approval, one tool call, a streamed answer, and a blocked request to another host.
- **Hosted pages in desktop Chromium**, with the generated headers: home, return page, and the sheet before and after an app links to it.

Not tested: Arabic, the light theme or a larger font on a phone, a second phone, a tablet, TalkBack by ear, StrongBox, a window covering the card, a Custom Tab sign-in, the sheet with its hosted page, a browser other than Chrome and Brave, a real account, a real model, the wallet, or a real domain.

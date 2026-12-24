# What was tested

24 December 2026, on Linux.

- **`:wasl-core`:** 130 JUnit tests.
- **`:lgtm-core`:** 59 JUnit tests. Two of the challenges are compiled and run in their broken and fixed forms. The other two code challenges were only read.
- **`:wasl-android`:** 104 JUnit tests, on Robolectric at API 36 where they need Android.
- **`KeystoreSealedStore` on an emulator**, Android 17: 5 tests with the real Keystore. The key was held in software.
- **Chat, approval card and account screen on the same emulator**, with `ScriptedAiEngine` and the real `ToolHost`: Arabic and English in light and dark, Arabic light and English dark at 200% font. An approval, a hold in progress, a decline.
- **WebView checks on the emulator**: see [SPIKE.md](SPIKE.md).
- **`web/`:** 84 vitest tests in jsdom, 13 of them on the installed SDK 0.1.26.
- **Engine page in desktop Chromium**, with its CSP and a stand-in for OpenRouter: greeting, sign-in, return, connected state, one approval, one tool call, a streamed answer, and a blocked request to another host.
- **Hosted pages in desktop Chromium**, with the generated headers: home, return page, and the sheet before and after an app links to it.

Not tested: a real phone, TalkBack by ear, StrongBox, a window covering the card, a Custom Tab, a real account, a real model, the wallet, or a real domain.

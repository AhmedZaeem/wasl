# What was tested

24 December 2026, on Linux.

- **`:wasl-core`:** 129 JUnit tests.
- **`:lgtm-core`:** 59 JUnit tests. Two of the challenges are compiled and run in their broken and fixed forms. The other two code challenges were only read.
- **`web/`:** 84 vitest tests in jsdom, 13 of them on the installed SDK 0.1.26.
- **Engine page in desktop Chromium**, with its CSP and a stand-in for OpenRouter: greeting, sign-in, return, connected state, one approval, one tool call, a streamed answer, and a blocked request to another host.
- **Hosted pages in desktop Chromium**, with the generated headers: home, return page, and the sheet before and after an app links to it.

Not tested: Android, a WebView, a Custom Tab, a real account, a real model, the wallet, or a real domain.

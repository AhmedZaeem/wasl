# Phone checks

Eight of these have run on a phone. The others need an account or a site key. Record the phone and the Android, WebView and Chrome versions with each result, failures included.

Run B4, B13 and B14 next, since they decide whether both modes work. B13 needs a site key.

| Check | Passes when | Phone |
| --- | --- | --- |
| B1 | The page loads from assets on your domain, in a secure context | Pass on `https://wasl.example`, not on a real domain |
| B2 | `waslHost` is missing on any other origin | Pass |
| B3 | The SDK reaches `noWallet` within 3 seconds | Pass, 1.2 to 1.5 s, 10 cold starts |
| B4 | Auth Tab opens, returns, and the account stays connected after a restart | Not run |
| B5 | A long answer arrives whole, 95% of pieces within 100 ms | Not run |
| B6 | `get_battery_level` runs once with the right number | Not run |
| B7 | A forged write returns `not_approved` and writes nothing | Pass |
| B8 | Both the CSP and `EgressGate` stop a request to another host | Pass |
| B9 | A renderer crash shows a message, and a new engine keeps the question | Pass, new page after 0.7 s |
| B10 | An answer goes on under a cover, and 30 seconds in the background ends cleanly | Not run |
| B11 | The sheet opens at half height, and Compose above it takes touches | Pass in Chrome, 55%. In Brave the height only |
| B12 | Messages go both ways, also after a reload | Pass in Brave and Chrome, no tool was called |
| B13 | A free answer arrives and a Kotlin tool runs once | Not run |
| B14 | The wallet connects from the sheet and again without the home page | Not run |
| B15 | The Kotlin card shows over the sheet, and a forged call writes nothing | Not run |
| B16 | After more than a minute away the sheet reconnects or says it was cut | Not run |

## Phone

realme 12 Pro 5G (RMX3842), arm64, Android 16 (API 36), WebView 159.0.8154.107, Chrome 159.0.8154.112, 2026-12-24, `:spike` debug build, over wireless debugging. The evidence is the same as in the emulator table, from the same script. B4, B5, B6, B10 and B13 to B16 were not run.

### Browser sheet

The phone's default browser is Brave 1.101.68, so `SheetActivity` opened `https://example.com/index.html` in Brave. It was not tried in Chrome on the phone.

| Tried | Result |
| --- | --- |
| Height | 1326 of 2412 px, 55% |
| Compose above the tab | Takes taps |
| Approval card | **Failed, then fixed.** The tab leaves 362 dp, so the new value was cut off while Approve was ready. Approve now comes only after the whole change was shown |
| Relationship check | Refused. The state is `site_not_linked` |
| Home and back | The card is declined and the sheet is `Closed`, then the last state returns |
| Landscape | Brave leaves 37 dp above the tab. The state is `sheet_not_partial` until the phone is upright |
| Closing with X or Back | The sheet is `Closed` |

### The page in TensorPass

realme 12 Pro 5G (RMX3842), Android 16, realme UI 7.0, TensorPass 0.2.5 from Google Play, Brave 1.101.68, 2026-12-24. `TabActivity` in `:spike` served the page on `127.0.0.1`. The user approved in the wallet and on the card. The builds differed during the day: some had test links on the page or logged the type of each message.

| Tried | Result |
| --- | --- |
| The local page in Brave, then Approve in the wallet | **Failed.** TensorPass crashed with a `NullPointerException` after each approval. An https page in Brave had the same crash, which is [issue 1245](https://github.com/tensorpass/aiconnect/issues/1245) |
| The local page in TensorPass's own browser | Pass. It linked with no crash in seven runs |
| A question right after the link | Pass. The card, the tool and the answer went through |
| An approval within 8 s | Pass. The app came forward by itself |
| An approval after 50 s or more | The phone froze the app about 10 s after the wallet covered it. The app did not come forward by itself |
| Back by hand after a slow approval | **Failed once.** The app stayed at `Loading` and the reason was not found |
| Back by hand after a slow approval, with the ping | Pass, once. The app was frozen for more than a minute and was `Ready` 0.2 s after it woke |
| Back with a link on the page after a slow approval | Pass, twice. The app came forward at once and was `Ready` after 2.4 s and 9 s. The wallet's side had been sending again at growing intervals, up to 13 s, while the app was frozen |
| Back with the button on the page after a slow approval, with the ping | Pass, once. `Ready` 0.2 s after the app woke, while the wallet's side still had about 23 s to wait before sending again. The next question, its card, the tool and the answer went through |
| A question after 4 min hidden | Pass. The page did not answer until the wallet was shown for about 1.3 s. The page was the same and got the question once |
| A new start of the app | The wallet asked for approval again |
| LGTM 0.2: link, a hint and a question to the coach | Pass. Answers after about 11 s and 6 s |
| LGTM 0.2: an answer that needed about 21 s | **Failed once** with `page_silent`, then passed on a second try. A page that sleeps during an answer is now shown and the answer goes on. On 25 December an answer of 28 s passed that way |

The two rows with the ping are from the final build, commit `f24eb36`. The other rows are from builds without the ping.

## Emulator

Pixel_10_Pro_XL image, x86_64, Android 17 (API 37.1), WebView 159.0.8154.107, 2026-12-24, origin `https://wasl.example`, `:spike` debug build. B4, B5, B6 and B10 to B16 were not run.

| Check | Emulator | Evidence |
| --- | --- | --- |
| B1 | Pass | `index.html` and `engine.js` return 200 at `https://wasl.example/assets/wasl/`, `isSecureContext` is true |
| B2 | Pass | `typeof waslHost` is `object` on the page and `undefined` in a live `https://openrouter.ai` frame, with the CSP bypassed to load it. A main frame on another host gets the 403 and also has no `waslHost` |
| B3 | Pass | `noWallet` 1.3 to 2.4 s after `onCreate`, 10 cold starts |
| B7 | Pass | Forged `toolCall` without a turn and inside an open one: both `not_approved`, the write tool never ran |
| B8 | Pass | With the CSP, `fetch` to `example.com` fails with a `connect-src` violation. With the CSP bypassed, it gets the 403 from `EgressGate`. `openrouter.ai` still answers 200 |
| B9 | Pass | `Page.crash` during a question: the app process lives, the screen says "The engine stopped", the question stays, a new page reaches `noWallet` 0.5 s later |

In B7 and B9 the script forges the connected state, since no account was signed in. The 403 page in B2 shows as a browser error page, so it proves less than the frame.

WebView settings read on the emulator: Safe Browsing on, file and content access off, no multiple windows, mixed content never allowed. Robolectric always reports Safe Browsing as off, so no unit test covers it.

### Browser sheet

`SheetActivity` in `:spike` opens `https://example.com/index.html` in a partial tab. Same emulator, Chrome 158.0.8127.107. This does not replace B11 to B16, which need the hosted page.

| Tried | Result |
| --- | --- |
| Height | 1645 of 2992 px, 55% |
| Compose above the tab | Takes taps. Android 16 and newer need the launch options androidx builds, not only its intent |
| Approval card | Shows above the tab, and Approve works |
| Relationship check | The browser refuses the unlinked site. The state is `site_not_linked` and no channel is asked for |
| Home and back | The card is declined and the sheet is `Closed`, then the last state returns |
| Landscape | Chrome leaves 52 dp above the tab. The state is `sheet_not_partial` until the phone is upright |
| Closing with X or Back | The sheet is `Closed` |

To open it, run `adb shell am start -n wasl.spike/.SheetActivity`.

### Hosted pages

`https://wasl.azaeem.cloud`, same emulator, Chrome 158.0.8127.107, 2026-12-24, no account and no wallet.

| Tried | Result |
| --- | --- |
| Relationship check | The site and the app are linked |
| Sheet messages (B12) | `Open` in both directions 2 s after the tap, and again within 0.8 s after each of two reloads. No tool was called |
| Compose above the hosted sheet (B11) | 55% of the height, and it takes taps |
| Tab engine | `ready`, `init` and `noWallet`, again after a reload. Back ends in `tab_closed` |
| Hidden tab | The page answers after 5, 30 and 60 s hidden. It does not answer at 90 and 180 s |
| Shown again | Opening the same address brings the tab back, reloads the page, and it answers |
| Hidden with an open WebSocket | Same limit, whether the socket is quiet or sends every 5 s. The page closes the socket when it wakes |
| Shown again with a new `#fragment` | No reload, also after 180 s. The page keeps its memory and its channel |

With a forged connected state, a question after 65 s hidden brought the tab back for 0.3 s, reached the page once, and returned to the app. With the answer held back, the page stopped at about 60 s and the chat said so.

The WebSocket went to an echo server on the computer. The last message from the hidden page came 60 s after the tab was hidden. A slow `fetch` was not measured, because the page's CSP allows none of our own servers.

On the realme 12 Pro 5G with Brave 1.101.68, the bridge page answered after 60 s hidden and not at 90 s, and came back without a reload. It reports `noWallet` with TensorPass installed, before any tap.

To run it again: `adb shell am start -n wasl.spike/.TabProbeActivity`, then read the `wasl-tab` log for 190 s.

### Page from the app itself

`TabActivity` in `:spike` serves the page on `127.0.0.1`. Same emulator and Chrome, 2026-12-24, target SDK 37, no wallet. The connected state, the tool call and the answer were forged in the page.

| Tried | Result |
| --- | --- |
| A question, the approval card, the tool and the answer | Pass. The tool ran once |
| A question after 65 s and 5 min hidden | Pass. The tab came back without a reload, the socket connected again after about 1 s, and the page got the question once |
| The approval card left open for 90 s and for 5 min | Pass. The socket closed when the page woke and came back about 1 s later. The approval, the tool and the answer went through once each |
| An answer held back with the tab hidden | The page stopped at about 60 s and the chat said so |
| The tab in front for 2 min, then the account becomes ready | Pass. The app stayed awake and came forward by itself. Before `TabKeepAlive`, Android froze it after 60 to 90 s, and closing the tab was the only way back |
| The app killed while the tab was hidden | The page said it had ended once it was shown, and its storage was empty |
| The token in system output | `WindowManager` still writes the first address to logcat, and `dumpsys activity` shows it. Opened again after the first proof, that address did not connect, and the first tab kept its connection. The token was not in our log, the notifications or the app's files |
| The tab closed by hand, then Connect | Pass. A new tab opened on a new port |

The return link was opened with `adb shell am start` on the same emulator. With the app behind the home screen, its running task came forward. With the app stopped, its launcher screen opened. No entry for `ReturnActivity` was left in recents.

Android 17 also has a `USE_LOOPBACK_INTERFACE` permission. This image enforces it only for apps that target a higher SDK than 37, so `:spike` does not declare it. Chrome does. Check it again before raising the target SDK. The app only serves cleartext, so its network security config needs no change.

### Run the WebView checks again

With `:spike` installed on a device:

```bash
node spike/checks/run.ts "$ANDROID_HOME/platform-tools/adb" <serial> [check]
```

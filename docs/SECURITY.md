# Security

The page is treated as hostile. A hijacked page can ask, but it cannot write.

| Threat | Defence | Checked by |
| --- | --- | --- |
| The page forges an approval | A write needs a one-time grant that only the Kotlin card creates, tied to the turn, call, name and arguments | `GrantStoreTest`, `ToolHostTest` |
| The page replays a call | Grants are used once, and receipts return the first result | `ToolHostTest` |
| An old page keeps talking | Each load has its own epoch | `ProtocolTest`, `BridgeEngineTest` |
| Oversized or malformed messages | Limits by type, then the page is closed after 5 rejections in a minute | `ProtocolTest`, `BridgeEngineTest` |
| Another app sends a sign-in callback | `CallbackGate` needs a sign-in under 10 minutes old and the exact address, and PKCE ties the code to the page | `CallbackGateTest`, contract tests |
| The page sends data elsewhere | CSP and an egress list from `PagePolicy` | `PagePolicyTest`; `EgressGateTest`; both tried on an emulator and a phone |
| The page navigates, opens windows or asks for permissions | `LockedWebViewClient` and the locked settings refuse | `LockedWebViewClientTest`, `LockedWebViewTest` |
| The page starts a sign-in that returns elsewhere | The user must have asked, and the return address must be the callback | `WebViewAiEngineTest` |
| A second tap lands on the next card | Each card ignores taps for its first half second, and the answer carries the card that was shown | `ApprovalSheetTest` |
| The card is too short to show the whole change | Approve appears only after the user reached the end of the card, and then ignores taps for half a second | `ApprovalSheetTest`. Tried on a phone |
| An irreversible action is approved by mistake | A 1.5 second hold. TalkBack gets a named action instead | `ApprovalSheetTest` |
| Another window covers the card | Touches are dropped while the sheet is covered | `ApprovalSheetTest` checks the setting. No overlay was tried |
| A saved row is changed or moved | AES-256-GCM with the row's place as associated data. The row then reads as missing | `KeystoreSealedStoreTest`, `KeystoreOnDeviceTest` |
| Provider text reaches the user as an error | Unknown codes show one general message | `WaslStringsTest` |
| Someone changes the hosted page | Writes still need the Kotlin card | `SheetSessionTest`, `SheetChannelTest` |
| Another site gets the sheet's channel | The browser must confirm the site is linked to the app, the channel names its target origin, and messages marked with another origin are dropped | `SheetChannelTest`. The refusal was tried on an emulator and a phone |
| The sheet goes to another page | The channel ends at once and the next page starts with a new epoch | `SheetChannelTest` |
| A sheet card is answered while the app is hidden | It is declined when the app is hidden or has less than 240 dp above the tab | `SheetChannelTest` |
| Another app connects to `LoopbackHost` | The socket needs the page's origin and a proof made from the page's token | `LoopbackHostTest`, `PageProofTest` |
| Another app gets the page's token | The address names one browser, the chosen or the default one. No other app that offers tabs is used | `BrowserSheetTest` |
| An app with the wallet's name gets the page's token | The address goes to the wallet only if its certificate is the pinned one | `WalletBrowserTest` |
| Someone reads the tab's address in the system log | The token in it works once. The next one is derived with nonces that are not in the log | `LoopbackHostTest`, `loopback.test.ts` |
| Another app takes the port after ours is gone | The app proves itself first, and the page never sends the token. After five failed tries the page disconnects the wallet, clears its storage and stops | `loopback.test.ts`. Tried in desktop Chromium with a fake server on the port |
| Another app holds connections open | 32 at most, and each has 10 seconds in total to finish or prove itself | `LoopbackHostTest` |
| Pasted code or the user's text tells the model what to do | They are marked as data in the instructions. A tool still checks its input, and a plan change or a new challenge needs a card | `TopicTest`, `OwnToolsTest` |
| An account key is left on a port another app can take later | The local page offers the wallet only, and its CSP names no remote host | `walletClient.test.ts`, `LoopbackHostTest` |

## Limits

- The OpenRouter key is in the page's `localStorage`, because the SDK keeps it there. Script running in the page could read it. A backup can copy it too, unless the app uses the rules in [Other ways to answer](guides/engines.md#sign-in-inside-the-app-without-tensorpass). The library does not set them for the app.
- A chat saved with `saveAs` is a plain file in the app's storage. It is left out of backups.
- A tab closed by hand never clears its storage. When the app dies while its tab is hidden, the page clears it only once the user comes back. Until then, an app that takes the same port and opens the address can read the wallet binding there. Whether the wallet would then ask the user again is not known.
- Another app can keep opening connections and stop a page from connecting again. It gets no data that way.
- Whoever reads the system log before the page has loaded could use the token first. The page then fails to connect. Reading that log takes adb or a system permission.
- `TabKeepAlive` is exported so the browser can bind to it. Any other app can bind too and keep the app awake. It offers no calls.
- `ReturnActivity` is exported so the page in the wallet can open it. Any app or web page can open it too. It only brings our app forward, reads nothing from the link and carries nothing.
- The local page does not work across Android profiles. Android 17 blocks loopback traffic between them.
- LGTM sends pasted code to the AI provider as it is. It asks the user to remove secrets and does not search for them.
- LGTM keeps progress, pasted code and chats in a plain file in its own storage. Backup is off.
- A rooted phone is out of scope.
- `EgressGate` does not see redirects or WebSockets. Only the CSP covers those.
- Auth Tab and the Custom Tab fallback have unit tests only. Digital Asset Links have not been tried.
- `KeystoreSealedStore` has run only on an emulator, where the key was held in software. StrongBox and its fallback have unit tests only.
- `KeystoreSealedStore` does not hide how many rows there are, and it cannot tell that a row was put back to an older version.
- A covered sheet drops touches only when the window above covers the finger. Partly covered windows are not refused.
- The sheet's message channel needs a linked domain and has not been tried. Only the refusal for an unlinked one has.
- `PostMessageService` is exported, because the browser binds to it. Other apps can bind too, but need the binder of the open session to send anything.
- Older browsers do not say which origin a message came from. The channel's target origin is then the only check.
- No independent review has been done.

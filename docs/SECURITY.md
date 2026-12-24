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

## Limits

- The OpenRouter key is in the page's `localStorage`, because the SDK keeps it there. Script running in the page could read it.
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

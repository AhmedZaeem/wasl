# Security

The page is treated as hostile. A hijacked page can ask, but it cannot write.

| Threat | Defence | Checked by |
| --- | --- | --- |
| The page forges an approval | A write needs a one-time grant that only the Kotlin card creates, tied to the turn, call, name and arguments | `GrantStoreTest`, `ToolHostTest` |
| The page replays a call | Grants are used once, and receipts return the first result | `ToolHostTest` |
| An old page keeps talking | Each load has its own epoch | `ProtocolTest`, `BridgeEngineTest` |
| Oversized or malformed messages | Limits by type, then the page is closed after 5 rejections in a minute | `ProtocolTest`, `BridgeEngineTest` |
| Another app sends a sign-in callback | `CallbackGate` needs a sign-in under 10 minutes old and the exact address, and PKCE ties the code to the page | `CallbackGateTest`, contract tests |
| The page sends data elsewhere | CSP and an egress list from `PagePolicy` | `PagePolicyTest`; `EgressGateTest`; both tried on an emulator |
| The page navigates, opens windows or asks for permissions | `LockedWebViewClient` and the locked settings refuse | `LockedWebViewClientTest`, `LockedWebViewTest` |
| The page starts a sign-in that returns elsewhere | The user must have asked, and the return address must be the callback | `WebViewAiEngineTest` |
| Someone changes the hosted page | Writes still need the Kotlin card | `SheetSessionTest` |

## Limits

- The OpenRouter key is in the page's `localStorage`, because the SDK keeps it there. Script running in the page could read it.
- A rooted phone is out of scope.
- `EgressGate` does not see redirects or WebSockets. Only the CSP covers those.
- Auth Tab and the Custom Tab fallback have unit tests only. Digital Asset Links have not been tried.
- `SealedStore` on the Keystore does not exist yet.
- The sheet's message channel needs a verified domain and has not been tried.
- No independent review has been done.

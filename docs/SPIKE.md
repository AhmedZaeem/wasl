# Phone checks

None of these has been run. Record the phone and the Android, WebView and Chrome versions with each result, failures included.

Run B1, B3, B4, B11, B12 and B13 first, since they decide whether both modes work. B11 to B16 need a domain and a site key.

| Check | Passes when | Result |
| --- | --- | --- |
| B1 | The page loads from assets on your domain, in a secure context | Not run |
| B2 | `waslHost` is missing on any other origin | Not run |
| B3 | The SDK reaches `noWallet` within 3 seconds | Not run |
| B4 | Auth Tab opens, returns, and the account stays connected after a restart | Not run |
| B5 | A long answer arrives whole, 95% of pieces within 100 ms | Not run |
| B6 | `get_battery_level` runs once with the right number | Not run |
| B7 | A forged write returns `not_approved` and writes nothing | Not run |
| B8 | Both the CSP and `EgressGate` stop a request to another host | Not run |
| B9 | A renderer crash shows a message, and a new engine keeps the question | Not run |
| B10 | An answer goes on under a cover, and 30 seconds in the background ends cleanly | Not run |
| B11 | The sheet opens at half height, and Compose above it takes touches | Not run |
| B12 | Messages go both ways, also after a reload | Not run |
| B13 | A free answer arrives and a Kotlin tool runs once | Not run |
| B14 | The wallet connects from the sheet and again without the home page | Not run |
| B15 | The Kotlin card shows over the sheet, and a forged call writes nothing | Not run |
| B16 | After more than a minute away the sheet reconnects or says it was cut | Not run |

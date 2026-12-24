# Decisions

Where the code differs from the plan, or where the reason is not visible in the code.

## Structure

- **The engine and sheet logic live in `:wasl-core`** as `BridgeEngine` and `SheetSession`. Turns, deadlines, restarts and approvals are tested without Android. `:wasl-android` only moves strings and opens windows.
- **Engine state stays on one dispatcher.** Callers use the main thread. The classes are not made safe for several threads.
- **`CardDesk` is separate from `ChatController`.** The tool host needs an approver, and the controller needs the tool host, so one class for both would be a cycle.

## Approvals and tools

- **`answerCard` takes the card it answers.** A double tap cannot approve the card that comes next.
- **An unanswered card is declined** after 10 minutes, and so is a dismissed one.
- **Only successful results get a receipt.** A failed tool can be tried again. The same `callId` with other arguments is `not_approved`.
- **Grants end with the turn.** A late `approvalAsk` is declined and a late `toolCall` is `not_approved`.
- **Sheet turn ids carry the epoch.** The page counts from `s1` after each reload, so without the epoch an old receipt could answer a new call.

## Protocol

- **`cancel` goes from the page to Kotlin** and closes the open card or stops the tool.
- **`ready` has no epoch**, because the page does not know it yet. Kotlin starts a new epoch for each one.
- **Limits are checked on both sides.** JSON deeper than 64 levels is refused.
- **`NeedsAccount` carries `keyPage`.** OpenRouter keys outlive a sign out, and the user deletes them on that page.
- **The channel is not encrypted.** Both ends share one process or one browser session, and the key would sit beside the data.
- **Three page deaths in a minute** leave the engine broken until the user retries.

## Web

- **Contract tests cover the wire as well.** `page-messages.jsonl` was sent by the built page in Chromium, and a Kotlin test decodes it.
- **`sendBeacon` counts as a request.** With a site key, the SDK announces the site to `plan.tensorpass.app`. The CSP allows that host.
- **The return page has no script.** It sits on the callback path for browsers without Auth Tab and never reads the code in its address.
- **`engine.js` is 187 KB, 64 KB with gzip**, at SDK 0.1.26.

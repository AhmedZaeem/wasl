# Error codes

Codes appear in four places: `WaslConnection.Failed.code`, `ChatFailure.code` in `wasl.chat`, `WaslException.code` from `wasl.ask`, and `ToolResult.Error.code` of a tool call.

For the first three, `WaslStrings.failure(code)` gives a sentence for the user, in English or Arabic. An unknown code gives a general one. The `message` next to a code is for your logs.

## Connection

| Code | What happened | What to do |
| --- | --- | --- |
| `tab_closed` | The page was closed | Connect again |
| `channel_lost` | The app and the page lost each other | Connect again |
| `page_failed` | The page did not load | Connect again |
| `engine_timeout` | The page did not start within 10 seconds | Connect again |
| `browser_missing` | Nothing on the phone could open the page | Update TensorPass or Chrome |
| `bad_message` | The page sent messages that Wasl does not accept, and was cut off | Connect again. Report it if it repeats |
| `site_not_linked` | Hosted pages only. The domain does not list your app | Check `assetlinks.json` |
| `sheet_not_partial` | Browser sheet only. No room for the app above the sheet | Hold the phone upright |
| `sign_in_cancelled`, `sign_in_lost`, `sign_in_failed` | `WebViewAiEngine` only | Sign in again |
| `webview_outdated`, `renderer_gone` | `WebViewAiEngine` only | Update Android System WebView, or try again |

## Answers

| Code | What happened | What to do |
| --- | --- | --- |
| `site_not_connected` | No account is connected | Connect first |
| `account_signed_out` | The provider no longer accepts the account | The user signs in again in TensorPass |
| `account_no_credit` | The account has no credit | The user adds credit or picks another account |
| `account_limit` | The account reached its limit | Try later |
| `provider_down`, `provider_unreachable` | The AI provider did not answer | Try again |
| `model_unavailable` | The chosen model is not offered now | The user picks another one |
| `answer_interrupted` | The answer was cut off | Try again |
| `guard_stopped` | A guard in the TensorPass SDK stopped the answer, for example over a link to a host that you did not allow | See [Let answers link to websites](guides/chat.md#let-answers-link-to-websites) |
| `conversation_too_long` | The question, the instructions, the tools and the history are over 256 KB together, or the answer was too long to keep | Lower `sentQuestions`, or start a new chat |
| `page_silent` | The page stopped responding during an answer | Try again |
| `engine_restarted` | The page loaded again during an answer | Try again |
| `stream_gap` | A piece of the answer was lost | Try again |
| `busy` | Another answer is running. Only from `ask` and from engines used directly | Wait for it |
| `script_ended` | The demo script has no more answers | Add one |

## Tools

The model reads these. The user sees "declined" or "didn't work" in the chat.

| Code | What happened |
| --- | --- |
| `bad_args` | An argument is missing, wrong or unknown |
| `declined` | The user declined the card, or left it open too long |
| `refused` | Your tool called `toolError` without a code of its own |
| `tool_failed` | Your tool threw an exception. The change may or may not have happened |
| `tool_timeout` | Your tool took more than 30 seconds |
| `result_too_large` | The tool ran, but its result is over 64 KB |
| `unknown_tool` | The model asked for a tool that does not exist |
| `not_approved` | The page asked to run a tool with no approval |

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

## Android

- **Compile SDK 37.1**, because Compose 1.13.1 asks for it. `android.builder.sdkDownload=false` keeps Gradle from installing SDK packages.
- **`bundleWebEngine` builds the page into generated assets.** It needs `npm ci --ignore-scripts` in `web` first and says so.
- **`PinnedAssets` answers the whole origin.** A path with no file is a 404 and never reaches the network.
- **A sign-in opens only after `signIn`**, and only when its return address is the callback. Otherwise a hijacked page could send the user's approval to another site.
- **The pending sign-in lives in the engine, not the activity.** It survives a rotation if the app keeps the engine. After process death the answer is `sign_in_lost`.
- **The Custom Tab fallback needs an App Link in the app**, for the callback address, on the activity that owns `SignInFlow`. Coming back without it counts as `sign_in_cancelled`.
- **`WEB_MESSAGE_LISTENER` is checked once**, when the engine is created. No WebView is made without it, so lint's `RequiresFeature` is suppressed at the two calls.
- **A dead or hostile page loses its WebView** and is destroyed after the callback that reported it.
- **The library manifest does not set backup rules or cleartext.** It did at first, and an app made from Android Studio's template then failed to merge. Only `WebViewAiEngine` keeps a key that a backup could copy, so its guide tells the app to use the rules. `allowBackup` stays the app's choice.
- **`Wasl` is one object for the connection, the chat and the tools.** Before it, an app had to join the engine, tool host, card desk and controller itself, about 60 lines in LGTM. Those classes stay public for apps that need them.
- **A tool is a `WRITE` unless it says otherwise.** Forgetting the line then costs a needless card and never a silent change.
- **The tool builder writes the schema and checks the arguments from the same declaration**, so the two cannot differ.
- **`tool` finds the result's serializer when the tool is built.** A type that cannot become JSON fails on the first run of the app, not in the middle of an answer.
- **The library is compiled as Kotlin 2.3**, with the 2.5 compiler, and depends on a standard library no newer than 2.3. A new Android Studio project uses Kotlin 2.2, which can read one version ahead and no more. For the same reason `kotlinx-serialization` stays at 1.11, because 1.12 brings the 2.4 standard library.
- **The library is compiled for Java 11.** A new Android Studio project targets Java 11, and Kotlin refuses to inline the `tool` builder from a newer target.
- **`rememberWasl` keeps the chat in a `ViewModel`.** The configure block runs once, and the docs say what must not be captured in it.
- **Code in the docs is copied from `samples`.** CI fails when a block is not there word for word. Signatures and Gradle files are not compared.

## Screens

- **The hold is timed by frames, not by an animation.** Turning animations off in Android would otherwise make a hold as short as a tap.
- **A card that leaves the screen is declined.** Rotating the phone does not count: the card opens again if the app keeps its `CardDesk` in a `ViewModel`.
- **Approve appears only after the whole change was shown.** Until then the button is "Show the rest" and scrolls the card. Above a browser tab, or in landscape, a card can hide the new value.
- **The covered-touch filter is on the whole sheet**, because Compose has no filter for one button.
- **The hosted pages take a port only from `android-app://<host>`.** That is the origin a Chromium browser gives a message from an app it has checked against that host's `assetlinks.json`. An unchecked app gets no channel. The page cannot see which of the listed apps it is.
- **The page answers `ping` with `pong` in any state after `init`.** A stopped tab and a slow answer look the same to the app without it.
- **`onRetry` is only a callback.** The app decides what to send again. Sending the same question shows it twice.
- **A declined call is a `ToolFinished` with no `ToolStarted`.** The chat shows it as a row, so the text before and after it stays apart.
- **The delete-key link opens only for `https://openrouter.ai/keys/` followed by one plain segment.**

## Storage

- **The Keystore key wraps a Tink keyset.** Each row would otherwise need a slow Keystore call.
- **Row counts are reserved 100 at a time.** A restart can waste up to 100 of the million rows a key may seal. A missing count rotates the key.
- **A lost master key starts a new set of keys beside the old one.** Old rows read as missing, and nothing is deleted.
- **Other Keystore errors are thrown.** They may pass, so they do not count as a lost key.
- **One process at a time.** Two processes would not see each other's new keys.

## LGTM

- **The rules are in `:lgtm-core`**, so grading, plans, tools and the instructions for the model are tested without Android.
- **Progress is one JSON file, not Room.** The file holds the tool receipts too, so a write and its receipt are saved together.
- **A broken progress file is renamed to `.broken`** and the app starts empty.
- **A score is recorded once per challenge and day.** Solving after the answer opened does not change the 0.
- **`mark_point` needs a quote of 8 letters or more.** Shorter ones match by accident.
- **`change_plan` takes only a skill and level that exist in the pack.**
- **A finished challenge starts over when it is opened on another day.** Its results stay.
- **Wasl changed for LGTM:** `ChatController` takes the messages of an earlier chat and can ask a broken question again. `ToolHost` reads its tools for each call, because the challenge, the coach and the review share one engine and need different tools.
- **One engine for the whole app.** Each new one would need another approval in the wallet. Only the open screen has a talk, and leaving it stops the answer.
- **The app does not fall back to a browser tab.** Without the wallet it offers the Play Store page. The local page offers only the wallet, so a tab would have nothing to connect to.
- **Connecting is always the user's tap.** The app starts without a connection, because opening the page covers it with the wallet.
- **`write_challenge` shows a card without the answer.** The model quotes the wrong lines and the app finds them, so a quote that is missing or there twice is refused. The app cannot check that the problem is real, so these challenges say an AI wrote them.
- **`submit_review` needs no approval.** It only replaces the notes on the open code. An LGTM with a note that must change is refused.
- **The model sees the last 6 questions of a talk.** 20 are kept on the phone.
- **Pasted code is limited to 300 lines and 12,000 letters.**
- **A design answer can be saved without the wallet.** The model reads it once connected. The points are the model's choice, so the app calls that score an estimate.
- **Rubric points you have not covered stay hidden until you finish.** The app shows only how many there are, because the titles give the answer away.
- **The code is always left to right**, in Arabic too. The line numbers stay in place when the code scrolls sideways.
- **From 840 dp the code and the talk are side by side.** Below that they are two tabs.
- **After Android kills the app,** the challenge, picked lines, unsent text and messages come back. Hint and result cards in the talk do not, and an open approval card is lost, which means not approved.

## Browser sheet

- **`BrowserSheet` outlives the activity.** Keep it in a `ViewModel` and call `attach` in each `onCreate`. The tab stays open through a rotation.
- **The channel needs three things:** the site is linked, the page has loaded, and the tab leaves room for the app. Chrome drops the channel on each new page, so it is asked for again after each load.
- **Approval cards move up by `coveredHeight`.** The tab is above the app's window, so a card at the bottom would be hidden under it.
- **There is no way to ask a browser if it supports partial tabs.** A tab that hides the app for a second without being hidden itself, or that reports less than 240 dp above it, ends in `sheet_not_partial`.
- **Leaving the app closes the session.** Coming back starts a new channel, and calls from before it are refused.
- **If Android stops the app, an open tab stays without a channel.** The user closes it and opens the sheet again.

## Tab engine

- **`BrowserTabEngine` runs the WebView protocol in a full browser tab,** so the wallet sees a real browser page on your domain. The chat, tools and approval cards stay in Kotlin.
- **It opens the tab on its own only to deliver a question.** Opening a tab takes the screen, so a lost page ends in `Broken` until the user taps.
- **Hiding the tab keeps the channel, but the browser stops the page after 60 to 90 seconds,** also with an open WebSocket.
- **A question after 50 seconds hidden, or to a page that misses a ping, shows the tab first.** It is sent once, when the page answers. Then the app comes back to the front.
- **The tab comes back with a new `#wasl-<number>`,** because opening the same address again reloads the page.
- **During an answer the app pings the hidden page every 10 seconds.** With no reply in 5 more, it shows the page to wake it and comes back, and the answer goes on. A free model took more than 20 s on the phone, long enough for the page to sleep. After three such wakes, or when the page stays silent in front, the answer ends with `page_silent`. It does this only while the app is in front, so time spent in the wallet does not count.
- **Brave gives the page's origin with a closing slash.** Both forms are accepted, nothing longer.
- **Chrome checks the site again on each channel request.** Only the first good result asks for a channel, or the requests never end.
- **After a reload Chrome says the channel is ready twice,** the first time before it takes messages. The sheet waits for one that works.

## Pages from the app itself

- **`LoopbackHost` serves the SDK's page from the app on `http://127.0.0.1:<port>`,** so no website is needed. The SDK documents that address for the wallet. The page is `web/src/local.tsx`, built with `npm run build:local`.
- **The page and the app talk over a WebSocket on the same port, and each proves it holds the token.** Any app can reach the port, and any app can listen on it once ours is gone. Only the opened tab gets the token, in the address fragment, which the page removes. The page sends a nonce, the app answers with its own nonce and an HMAC-SHA256 over both and the port, and the page answers with its own. The token itself is never sent.
- **The token in the address works once.** Android writes the address of every opened tab to the system log. After the first proof both sides derive a new token from the old one and the two nonces, and the host drops the old one when the page says it kept the new one.
- **A lost socket does not end the answer.** The page keeps what it wants to say, connects again and sends `ready` with the epoch it had. The engine answers `resumed` if that epoch is still live, and otherwise starts the page again with `init`.
- **A page that lost its app ends itself.** A host never comes back on the same port, so after five failed tries the page disconnects the wallet and clears its storage.
- **A replaced tab stops.** A second tab with the token takes over, and the first gets close code 4001. Without it the two would take the place from each other every second.
- **Only the wallet is offered.** An OpenRouter key would stay in the storage of a port that another app can take later. Use a hosted page for web accounts.
- **`127.0.0.1`, not `localhost`.** A browser can also resolve `localhost` to `::1`, where another app could listen.
- **The port is new each time the host starts.** Web storage belongs to the address with its port, and so does the binding the SDK makes with the wallet. On a fixed port, another app could listen while ours is closed and use both. The wallet asked for approval on the first connection from a phone. Whether it asks again for a new port is not known yet.
- **The first connection opens the page twice.** The wallet checks a new address by opening a second copy of the page, and it takes one socket per session. The SDK looks for the wallet once when the first tab is shown again. If the copy still holds the socket, the page stays on "Connect your AI". So the first tab tells the copy to let go, then looks again after 0.5 s and at growing intervals for up to 5 minutes. The copy lets go only after it has met the wallet, or the address would stay unproven.
- **Both steps use the browser's own page events.** The SDK connects on `resume` and closes its socket on `freeze`, and has no public call for either, so the page dispatches them itself. Check this again with each SDK update.
- **`BrowserTabEngine.local` opens this page in the TensorPass app's own browser.** The link is `https://tensorpass.app/open?url=<address>`, sent to the package `app.tensorpass.aiwallet` only. There the page finds the wallet as `window.aiwallet` and needs none of the local ports. On 24 December 2026, TensorPass 0.2.5 on Android crashed each time it approved a page of Brave ([issue 1245](https://github.com/tensorpass/aiconnect/issues/1245)), and the same version linked the page in its own browser.
- **The address goes only to an app with TensorPass's certificate.** Another app can hold the package name on a phone without the wallet. The SHA-256 in `WalletBrowser.kt` is the one Google Play's copy has on the phone, and `https://tensorpass.app/.well-known/assetlinks.json` lists it.
- **In the wallet, the page itself says when it is shown or hidden,** because there are no Custom Tabs callbacks. A question goes to the hidden page first. If it does not answer within 2 s, the wallet is shown for a moment to wake it, and the question is sent then. On 24 December 2026 this was needed after 4 minutes hidden. The page then answered while hidden again.
- **The linked page has a button back to the app.** On a realme 12 Pro 5G with Android 16, the phone froze our app about 10 s after the wallet covered it and blocked its network, so a slow approval was not heard and the app did not come forward by itself. The button opens `wasl-return://<application id>/back`. `ReturnActivity` answers it, brings the app's running task forward and finishes, and starting it also ends the freeze. The page learns the application id from its address, `#wasl=<token>&app=<application id>`. An app that does not use the tab can remove the activity from its manifest.
- **Coming back to the app sends the page one ping.** What the page said during the freeze waits in its socket, and after a long freeze it can take many seconds before it is sent again. Any packet from us is meant to shorten that wait. Nothing happens if the page does not answer.
- **Each new start of the app asked for approval again.** Seen on 24 December 2026 with TensorPass 0.2.5. Every start had a new process, port and token, so the reason is not known.
- **Without the wallet, or with a `browser` argument, the page runs in a browser tab.** The address with the token goes to one named browser: the one you choose, or the user's default. If the default browser has no Custom Tabs, the engine reports `browser_missing`. It never picks another app, because any app can claim to offer tabs.
- **The browser keeps the app awake while the tab is open.** Otherwise Android froze the app after 60 to 90 s behind the tab, and the only way back was closing the tab, which lost the connection. The tab's intent names `TabKeepAlive`, an empty service that Chrome binds to. The extra, `android.support.customtabs.extra.KEEP_ALIVE`, is not part of the androidx API. A browser that ignores it leaves the old behaviour. An app that does not use the tab can remove the service from its manifest.
- **Each opened tab gets a new server.** The token in the address works once, so the old address is of no use after a tab is closed.
- **A lost socket has 5 seconds to come back before the engine reports it.** A stopped page drops its socket when it wakes, and connects again about a second later. The question is sent once, after two answered pings in a row.
- **An open approval card stops the silence check.** After the decision, a sleeping tab is shown again, and only then is the reply sent.
- **The wallet shows `127.0.0.1`, not the app's name.** Your own domain is clearer to the user.
- **No free answers or TensorPass plan without a site key,** the same as on a hosted page.

## LGTM's code field

- **The field for pasted code asks for a password keyboard, and the text stays visible.** Microsoft SwiftKey on a realme 12 Pro 5G wrote `Fun` for `fun` with capitals and corrections turned off. It did the same with the visible password and URI types, and when the app answered that no capitals are needed. Only the password type kept the code exact. While the field is empty, the keyboard shows a Passwords button.

## Where the build gets its libraries

- **Google's mirror of Maven Central comes before Maven Central.** Central answered CI with 429, too many requests, and the android job failed on a Robolectric file. The mirror serves the same files. Central stays in the list for anything the mirror does not have yet.

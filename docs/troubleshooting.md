# Troubleshooting

## The build fails

**`Could not find dev.wasl:wasl-android:0.1.0`.** Run `./gradlew publishToMavenLocal` in the `wasl` folder, and check that `mavenLocal()` is in your `settings.gradle.kts`.

**`Run npm ci --ignore-scripts in web first`.** This appears while building Wasl itself. Follow the first step of [Installation](installation.md#publish-the-library-to-your-computer).

**A message that asks for a higher `compileSdk`.** Set it to 37.1 as in [Installation](installation.md#add-it-to-a-project), and install that platform in the SDK Manager.

**`Module was compiled with an incompatible version of Kotlin`.** Your project uses a Kotlin older than 2.2. Raise the `kotlin` version in your version catalog and sync the project.

**`The run block of ... must end with a text, a number, a list, JSON or a @Serializable class`.** The last line of a tool's `run` returns something that cannot become JSON. Return a simpler value, or end the block with `Unit`.

## The app does not connect

**The card says that TensorPass isn't on the phone, but it is.** Wasl accepts only the TensorPass from Google Play and checks its signature. A copy installed another way is ignored. A work profile counts as another phone.

**TensorPass opens, but the app stays on "Approve this app".** Go back to TensorPass and look for the approval. If nothing is there, close TensorPass and tap **Open TensorPass** again.

**The user approved, and the app did not come back.** Return by hand or with **Back to the app** on the page. Some phones freeze apps in the background, and Wasl cannot come forward during that time.

**The user has to approve after every start.** This is how it is with TensorPass 0.2.5.

**`Wasl needs a ComponentActivity around it`.** The composable is in an activity that extends `Activity`. Extend `ComponentActivity` or `AppCompatActivity`.

## The chat behaves oddly

**The model does not use a tool.** Say in the description when to use it, and mention it in the instructions. Smaller free models call tools less reliably, so try another model in TensorPass before you change the code.

**The model says it did something, but no card opened.** The model did not call the tool. Only a line with the tool's title in the chat means that it ran.

**Every card is declined at once.** `ApprovalSheet` declines a card when it leaves the screen. Check that your screen does not swap the chat for something else while the AI is answering.

**An answer ends with "The answer was stopped because it looked unsafe."** The SDK's guard stopped it. The usual reason is a link to a site that you did not allow. See [Let answers link to websites](guides/chat.md#let-answers-link-to-websites).

**The keyboard covers the message field.** With `WaslChat`, add `Modifier.imePadding()` around it and `android:windowSoftInputMode="adjustResize"` to the activity.

**The chat crashes with "infinity maximum height constraints".** `WaslChat` is inside a parent that scrolls. Give it a fixed height.

**TensorPass shows for a moment during a long answer.** Wasl does this to wake a page that Android paused. The answer goes on.

## Known limits

- Android only, from version 10.
- One answer at a time for each `Wasl`.
- Text only. The chat has no images, files or voice.
- Wasl was tried with TensorPass 0.2.5, on one phone. If the wallet's page is opened in another browser, that version crashes after the approval ([issue 1245](https://github.com/tensorpass/aiconnect/issues/1245)). `Wasl.wallet` always opens it inside TensorPass.

# Apps with XML layouts or Java

The screens are written in Compose. You can use them in an app that has none.

## Add the chat to a layout

1. Turn on Compose for the module: add the plugin `org.jetbrains.kotlin.plugin.compose` and set `buildFeatures { compose = true }`.

2. Put a `ComposeView` where the chat goes:

    ```xml
    <androidx.compose.ui.platform.ComposeView
        android:id="@+id/chat"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1" />
    ```

3. Write one Kotlin function that fills it:

    ```kotlin
    fun showHelpChat(view: ComposeView) {
        view.setContent {
            MaterialTheme {
                val wasl = rememberWasl { instructions = "You answer questions about this app." }
                WaslChat(wasl)
            }
        }
    }
    ```

4. Call it from the activity:

    ```kotlin
    class ViewsActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContentView(R.layout.activity_help)
            showHelpChat(findViewById(R.id.chat))
        }
    }
    ```

`AppCompatActivity` and `FragmentActivity` are `ComponentActivity`s, so they work too. In a fragment, call the function from `onViewCreated`.

Set `android:windowSoftInputMode="adjustResize"` on the activity. Otherwise the keyboard can cover the message field.

## Call it from Java

The function above is a static method of the class named after its file. Here the file is `ViewsActivity.kt`:

```java
public class HelpActivity extends ComponentActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        ViewsActivityKt.showHelpChat(findViewById(R.id.chat));
    }
}
```

Write the tools in Kotlin as well. They use `suspend` functions, which are awkward to implement in Java. They can call your Java classes as usual.

package wasl.samples;

import android.os.Bundle;
import androidx.activity.ComponentActivity;

public class HelpActivity extends ComponentActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        ViewsActivityKt.showHelpChat(findViewById(R.id.chat));
    }
}

package wasl.android

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder

private const val KEEP_ALIVE = "android.support.customtabs.extra.KEEP_ALIVE"

public class TabKeepAlive : Service() {
    override fun onBind(intent: Intent): IBinder = Binder()
}

internal fun Intent.keepingAwake(context: Context): Intent =
    putExtra(KEEP_ALIVE, Intent(context, TabKeepAlive::class.java))

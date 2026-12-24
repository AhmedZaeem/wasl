package wasl.android

import android.app.Activity
import android.app.ActivityManager
import android.os.Bundle

public class ReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val running = getSystemService(ActivityManager::class.java).appTasks.firstOrNull {
            val info = it.taskInfo
            info != null && info.taskId != taskId && info.numActivities > 0
        }
        if (running != null) {
            running.moveToFront()
        } else {
            packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
        }
        if (isTaskRoot) finishAndRemoveTask() else finish()
    }
}

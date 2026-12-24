package wasl.android

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAppTask

@RunWith(AndroidJUnit4::class)
class ReturnActivityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val link = Intent(Intent.ACTION_VIEW, "wasl-return://${context.packageName}/back?go=other#x".toUri())
        .putExtra("go", "other")

    private fun task(id: Int, activities: Int): ActivityManager.AppTask {
        val info = ActivityManager.RecentTaskInfo().apply {
            taskId = id
            numActivities = activities
        }
        return ShadowAppTask.newInstance().also { shadowOf(it).setTaskInfo(info) }
    }

    private fun haveTasks(vararg tasks: ActivityManager.AppTask) =
        shadowOf(context.getSystemService(ActivityManager::class.java)).setAppTasks(tasks.toList())

    private fun installLauncher() {
        val screen = ComponentName(context.packageName, "${context.packageName}.Main")
        val packages = shadowOf(context.packageManager)
        packages.addActivityIfNotPresent(screen)
        packages.addIntentFilterForActivity(
            screen,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    @Test
    fun `the link brings the running task forward and starts nothing`() {
        installLauncher()
        val latest = task(id = 71, activities = 1)
        val older = task(id = 72, activities = 1)
        haveTasks(latest, older)

        val activity = Robolectric.buildActivity(ReturnActivity::class.java, link).create().get()

        assertTrue(shadowOf(latest).hasMovedToFront())
        assertEquals(false, shadowOf(older).hasMovedToFront())
        assertNull(shadowOf(activity).nextStartedActivity)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `its own task and empty tasks are passed over`() {
        val controller = Robolectric.buildActivity(ReturnActivity::class.java, link)
        val own = task(id = controller.get().taskId, activities = 1)
        val empty = task(id = 72, activities = 0)
        val running = task(id = 73, activities = 1)
        haveTasks(own, empty, running)

        controller.create()

        assertEquals(false, shadowOf(own).hasMovedToFront())
        assertEquals(false, shadowOf(empty).hasMovedToFront())
        assertTrue(shadowOf(running).hasMovedToFront())
    }

    @Test
    fun `without a running task the launcher screen opens and hears nothing from the link`() {
        installLauncher()
        haveTasks()

        val activity = Robolectric.buildActivity(ReturnActivity::class.java, link).create().get()

        val started = checkNotNull(shadowOf(activity).nextStartedActivity)
        assertEquals(Intent.ACTION_MAIN, started.action)
        assertEquals(context.packageName, started.component?.packageName)
        assertNull(started.data)
        assertNull(started.extras)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `an app without a launcher screen is left alone`() {
        haveTasks()

        val activity = Robolectric.buildActivity(ReturnActivity::class.java, link).create().get()

        assertNull(shadowOf(activity).nextStartedActivity)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `only the link of this app finds it and it stays out of recents`() {
        val packages = context.packageManager
        fun found(address: String) = packages.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_DEFAULT_ONLY,
        ).map { it.activityInfo }

        val info = found("wasl-return://${context.packageName}/back").single()

        assertEquals(ReturnActivity::class.java.name, info.name)
        assertTrue(info.exported)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        assertNull(info.taskAffinity)
        assertEquals(emptyList(), found("wasl-return://other.app/back"))
    }
}

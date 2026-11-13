package app.schednote

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/**
 * Sees every notification posted on the phone. Keeps a live list of what is in the drawer
 * right now and records each one into the history table.
 */
class CaptureService : NotificationListenerService() {

    private val io = Executors.newSingleThreadExecutor()
    private val labels = HashMap<String, String>()

    override fun onListenerConnected() {
        instance = this
        refresh()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        _active.value = emptyList()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        io.shutdown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val c = capture(sbn)
        if (c != null) {
            val appContext = applicationContext
            io.execute { Db.get(appContext).recordHistory(c) }
        }
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refresh()
    }

    fun refresh() {
        val list = try {
            activeNotifications?.mapNotNull { capture(it) } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        _active.value = list.sortedByDescending { it.posted }
    }

    /** Removes the original notification from the drawer. */
    fun dismiss(key: String) {
        try {
            cancelNotification(key)
        } catch (e: Exception) {
            // Notification already gone, or the listener was disconnected.
        }
    }

    private fun capture(sbn: StatusBarNotification): Captured? {
        if (sbn.packageName == packageName) return null
        val n = sbn.notification ?: return null
        // Skip media players, downloads, navigation etc., and group summaries ("3 new messages").
        if (sbn.isOngoing) return null
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val extras = n.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return null

        return Captured(
            key = sbn.key,
            pkg = sbn.packageName,
            app = label(sbn.packageName),
            title = title,
            text = text,
            posted = sbn.postTime,
        )
    }

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    companion object {
        @Volatile
        var instance: CaptureService? = null
            private set

        private val _active = MutableStateFlow<List<Captured>>(emptyList())

        /** Notifications currently sitting in the drawer. */
        val active: StateFlow<List<Captured>> = _active.asStateFlow()

        fun isEnabled(ctx: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

        /** Asks Android to reconnect the listener if access is on but the service isn't running. */
        fun ensureBound(ctx: Context) {
            if (instance == null && isEnabled(ctx)) {
                NotificationListenerService.requestRebind(ComponentName(ctx, CaptureService::class.java))
            }
        }
    }
}

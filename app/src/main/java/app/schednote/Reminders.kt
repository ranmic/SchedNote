package app.schednote

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Posts the reminder notification when a task comes due. */
object Reminders {
    private const val CHANNEL = "reminders"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Notifications you asked to be reminded about"
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, t: Task) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        // Tapping the reminder opens the app the notification came from (or SchedNote for manual ones).
        val open = (if (t.pkg.isNotBlank()) ctx.packageManager.getLaunchIntentForPackage(t.pkg) else null)
            ?: Intent(ctx, MainActivity::class.java)
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val contentPi = PendingIntent.getActivity(
            ctx, t.id.toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val heading = t.title.ifBlank { t.app.ifBlank { "Reminder" } }
        val builder = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_schednote)
            .setContentTitle(heading)
            .setContentText(t.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(t.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .addAction(0, "Done", action(ctx, t.id, ReminderReceiver.ACTION_DONE, 1))
            .addAction(0, "+1 hour", action(ctx, t.id, ReminderReceiver.ACTION_SNOOZE_HOUR, 2))
            .addAction(0, "Tomorrow", action(ctx, t.id, ReminderReceiver.ACTION_SNOOZE_TOMORROW, 3))
        if (t.app.isNotBlank()) builder.setSubText(t.app)

        NotificationManagerCompat.from(ctx).notify(t.id.toInt(), builder.build())
    }

    fun cancel(ctx: Context, id: Long) {
        NotificationManagerCompat.from(ctx).cancel(id.toInt())
    }

    private fun action(ctx: Context, id: Long, action: String, slot: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, (id * 10 + slot).toInt(),
            Intent(ctx, ReminderReceiver::class.java).setAction(action).putExtra(ReminderReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

/** Sets and cancels the alarms that fire reminders. */
object Scheduler {

    private fun pending(ctx: Context, id: Long, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx, id.toInt(),
            Intent(ctx, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_FIRE)
                .putExtra(ReminderReceiver.EXTRA_ID, id),
            flags or PendingIntent.FLAG_IMMUTABLE
        )

    fun schedule(ctx: Context, id: Long, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx, id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(ctx: Context, id: Long) {
        val pi = pending(ctx, id, PendingIntent.FLAG_NO_CREATE) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }

    /**
     * Re-arms every open reminder. Alarms are wiped by a reboot or an app update.
     * When [fireOverdue] is true (after a reboot), reminders that came due while the phone was off are shown now.
     */
    fun rescheduleAll(ctx: Context, fireOverdue: Boolean) {
        val now = System.currentTimeMillis()
        for (t in Db.get(ctx).pending()) {
            if (t.due > now) schedule(ctx, t.id, t.due)
            else if (fireOverdue) Reminders.show(ctx, t)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id < 0) return
        val db = Db.get(ctx)
        when (intent.action) {
            ACTION_FIRE -> db.task(id)?.takeIf { !it.done }?.let { Reminders.show(ctx, it) }
            ACTION_DONE -> {
                db.setDone(id, true)
                Reminders.cancel(ctx, id)
            }
            ACTION_SNOOZE_HOUR -> snooze(ctx, db, id, Times.inMinutes(60))
            ACTION_SNOOZE_TOMORROW -> snooze(ctx, db, id, Times.at(1, 9))
        }
    }

    private fun snooze(ctx: Context, db: Db, id: Long, at: Long) {
        db.setDue(id, at)
        Scheduler.schedule(ctx, id, at)
        Reminders.cancel(ctx, id)
    }

    companion object {
        const val EXTRA_ID = "id"
        const val ACTION_FIRE = "app.schednote.FIRE"
        const val ACTION_DONE = "app.schednote.DONE"
        const val ACTION_SNOOZE_HOUR = "app.schednote.SNOOZE_HOUR"
        const val ACTION_SNOOZE_TOMORROW = "app.schednote.SNOOZE_TOMORROW"
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> Scheduler.rescheduleAll(ctx, fireOverdue = true)
            Intent.ACTION_MY_PACKAGE_REPLACED -> Scheduler.rescheduleAll(ctx, fireOverdue = false)
        }
    }
}

package app.schednote

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Times {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** [hour]:[minute] on the day [daysFromToday] days from today. */
    fun at(daysFromToday: Long, hour: Int, minute: Int = 0): Long =
        LocalDate.now(zone).plusDays(daysFromToday)
            .atTime(hour, minute)
            .atZone(zone).toInstant().toEpochMilli()

    /** Now + [minutes], rounded down to the minute. */
    fun inMinutes(minutes: Long): Long {
        val t = System.currentTimeMillis() + minutes * 60_000
        return t - t % 60_000
    }

    /** "Today 14:30", "Tomorrow 09:00", "Thu 15 Oct, 09:00" */
    fun full(ms: Long): String {
        val dt = Instant.ofEpochMilli(ms).atZone(zone)
        val today = LocalDate.now(zone)
        val time = dt.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        return when (dt.toLocalDate()) {
            today -> "Today $time"
            today.plusDays(1) -> "Tomorrow $time"
            today.minusDays(1) -> "Yesterday $time"
            else -> dt.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) + ", " + time
        }
    }

    /** Short age: "now", "5m", "3h", "2d". */
    fun ago(ms: Long): String {
        val diff = System.currentTimeMillis() - ms
        return when {
            diff < 60_000 -> "now"
            diff < 3_600_000 -> "${diff / 60_000}m"
            diff < 86_400_000 -> "${diff / 3_600_000}h"
            else -> "${diff / 86_400_000}d"
        }
    }
}

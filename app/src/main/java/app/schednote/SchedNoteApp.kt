package app.schednote

import android.app.Application

class SchedNoteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Reminders.createChannel(this)
        // Alarms are cleared if the app is force-stopped; re-arm upcoming ones whenever we start.
        Thread { Scheduler.rescheduleAll(this, fireOverdue = false) }.start()
    }
}

package com.buct.schedule.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.buct.schedule.BuctApp

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as? BuctApp
        val scheduler = app?.container?.reminderScheduler
        if (scheduler != null) {
            scheduler.onAlarmFired(intent) { pendingResult.finish() }
        } else {
            pendingResult.finish()
        }
    }
}

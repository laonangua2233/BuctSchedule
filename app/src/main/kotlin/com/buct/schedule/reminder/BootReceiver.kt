package com.buct.schedule.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.buct.schedule.BuctApp

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in SUPPORTED_ACTIONS) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? BuctApp
        val scheduler = app?.container?.reminderScheduler
        if (scheduler != null) {
            scheduler.reschedule { pendingResult.finish() }
        } else {
            pendingResult.finish()
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}

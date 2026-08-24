package com.buct.schedule

import android.content.Context
import com.buct.schedule.data.AppDatabase
import com.buct.schedule.data.ScheduleRepository
import com.buct.schedule.data.SettingsRepository
import com.buct.schedule.network.ZfApiClient
import com.buct.schedule.reminder.ReminderScheduler

/**
 * 极简手写 DI 容器。后续加 ColorOS 小组件 / 流体云时，
 * 它们同样只依赖这里的 repository / settings / reminderScheduler。
 */
class AppContainer(context: Context) {

    val database: AppDatabase = AppDatabase.build(context)

    val settings: SettingsRepository = SettingsRepository(context)

    val repository: ScheduleRepository = ScheduleRepository(database, settings)

    val zfClient: ZfApiClient = ZfApiClient()

    val reminderScheduler: ReminderScheduler = ReminderScheduler(context, repository, settings)
}

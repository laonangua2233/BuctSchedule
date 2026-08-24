package com.buct.schedule

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.buct.schedule.ui.ImportScreen
import com.buct.schedule.ui.SettingsScreen
import com.buct.schedule.ui.TimetableScreen
import com.buct.schedule.ui.theme.BuctScheduleTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 拒绝也能用课表，仅不弹通知 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            BuctScheduleTheme {
                val vm: MainViewModel = viewModel()
                AppRoot(vm)
            }
        }
    }
}

private enum class AppScreen { Timetable, Import, Settings }

@Composable
private fun AppRoot(vm: MainViewModel) {
    val terms by vm.terms.collectAsStateWithLifecycle()
    val importCompleted by vm.importCompleted.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(AppScreen.Timetable) }

    // 导入成功且已有课表数据时自动返回课表页。
    LaunchedEffect(importCompleted) {
        if (importCompleted > 0 && terms.isNotEmpty()) screen = AppScreen.Timetable
    }

    // 每次打开应用都按当前课表重排提醒，清除数据变更后遗留的过期闹钟。
    LaunchedEffect(Unit) {
        vm.refreshReminders()
    }

    when (if (terms.isEmpty()) AppScreen.Import else screen) {
        AppScreen.Import -> ImportScreen(
            vm = vm,
            onBack = if (terms.isNotEmpty()) ({ screen = AppScreen.Timetable }) else null,
        )

        AppScreen.Settings -> SettingsScreen(
            vm = vm,
            onBack = { screen = AppScreen.Timetable },
        )

        AppScreen.Timetable -> TimetableScreen(
            vm = vm,
            onOpenImport = { screen = AppScreen.Import },
            onOpenSettings = { screen = AppScreen.Settings },
        )
    }
}

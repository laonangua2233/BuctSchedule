package com.buct.schedule.ui

import android.app.DatePickerDialog
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buct.schedule.BuildConfig
import com.buct.schedule.MainViewModel
import com.buct.schedule.model.SectionTime
import com.buct.schedule.model.Term
import com.buct.schedule.reminder.FluidCloudNotifier
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    val reminderEnabled by vm.reminderEnabled.collectAsStateWithLifecycle()
    val reminderMinutes by vm.reminderMinutes.collectAsStateWithLifecycle()
    val fluidCloudEnabled by vm.fluidCloudEnabled.collectAsStateWithLifecycle()
    val cardBgMode by vm.cardBgMode.collectAsStateWithLifecycle()
    val cardTextMode by vm.cardTextMode.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.message.collect { message ->
            if (message != null) {
                snackbarHostState.showSnackbar(message)
                vm.clearMessage()
            }
        }
    }

    val context = LocalContext.current
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimetableEditor by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("返回") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SectionTitle("提醒")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("上课提醒", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = if (reminderEnabled) "提前 $reminderMinutes 分钟发送系统通知" else "提醒已关闭",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = reminderEnabled,
                    onCheckedChange = { vm.setReminderEnabled(it) },
                )
            }

            if (reminderEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("提前时间", modifier = Modifier.weight(1f))
                    DropdownSelect(
                        label = "提前时间",
                        selectedLabel = "提前 $reminderMinutes 分钟",
                        options = listOf(5, 10, 15, 20, 30, 45, 60),
                        labelOf = { "提前 $it 分钟" },
                        onSelect = { vm.setReminderMinutes(it) },
                    )
                }

                val fluidSupported = FluidCloudNotifier.isSupported()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("流体云实时活动", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (fluidSupported) {
                                "ColorOS 16 流体云 / Android 16 状态栏实时进度"
                            } else {
                                "需要 Android 16 / ColorOS 16（当前系统不支持，自动降级普通通知）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = fluidCloudEnabled && fluidSupported,
                        enabled = fluidSupported,
                        onCheckedChange = { vm.setFluidCloudEnabled(it) },
                    )
                }
            }

            SectionTitle("学期")

            val term = bundle?.term
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("开学日期（第 1 周周一）", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = term?.termName.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { showDatePicker = true },
                    enabled = term != null,
                ) {
                    Text(term?.startMonday?.format(CN_DATE) ?: "未设置")
                }
            }
            SettingHint("课表周次与上课提醒都按该日期计算，修改后立即生效。")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("作息时间表", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "第 1 节 ${term?.timeTable?.sectionTime(1)?.start?.format(TIME_FMT) ?: "--:--"} 开始，共 " +
                            "${term?.timeTable?.sections?.size ?: 0} 节",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { showTimetableEditor = true },
                    enabled = term != null,
                ) {
                    Text("编辑")
                }
            }
            SettingHint("网页导入时会自动抓取教务页面上的节次时间；也可在这里手动修改并保存，重复导入不会覆盖你的修改。")

            SectionTitle("桌面卡片外观")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("卡片背景", modifier = Modifier.weight(1f))
                DropdownSelect(
                    label = "卡片背景",
                    selectedLabel = CardStyle.BG_OPTIONS.firstOrNull { it.second == cardBgMode }?.first ?: "自动配色",
                    options = CardStyle.BG_OPTIONS,
                    labelOf = { it.first },
                    onSelect = { vm.setCardBgMode(it.second) },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("文字颜色", modifier = Modifier.weight(1f))
                DropdownSelect(
                    label = "文字颜色",
                    selectedLabel = CardStyle.TEXT_OPTIONS.firstOrNull { it.second == cardTextMode }?.first ?: "自动",
                    options = CardStyle.TEXT_OPTIONS,
                    labelOf = { it.first },
                    onSelect = { vm.setCardTextMode(it.second) },
                )
            }

            val previewBgHex = CardStyle.resolveBackground(cardBgMode, "#1E88E5")
            val previewTextHex = CardStyle.resolveTextHex(cardTextMode, cardBgMode)
            val previewBg = if (previewBgHex == CardStyle.MODE_TRANSPARENT) {
                Color.Transparent
            } else {
                runCatching { Color(android.graphics.Color.parseColor(previewBgHex)) }
                    .getOrDefault(Color(0xFF1E88E5))
            }
            val previewText = runCatching { Color(android.graphics.Color.parseColor(previewTextHex)) }
                .getOrDefault(Color.White)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(vertical = 6.dp)
                    .background(previewBg, RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "示例课程 · 主教-101",
                    color = previewText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            SettingHint("透明背景下，「自动」文字颜色会切换为深色以保证可读性；此设置只作用于桌面小组件，应用内课表保持每门课自动配色。")

            SectionTitle("其他")
            SettingHint("桌面小组件：长按桌面添加「北化课表」今日/近三日卡片")
            SettingHint("应用已锁定竖屏；课表按节次展示，无课时间段显示空白占位")

            SectionTitle("关于")
            SettingHint("北化课表 v${BuildConfig.VERSION_NAME}")
            SettingHint("非学校官方应用，课表数据仅保存在本机")
        }
    }

    val currentTerm = bundle?.term
    LaunchedEffect(showDatePicker) {
        if (showDatePicker && currentTerm != null) {
            val target = currentTerm
            showDatePicker = false
            DatePickerDialog(
                context,
                { _, year, month, day ->
                    vm.updateTermStartDate(LocalDate.of(year, month + 1, day))
                },
                target.startMonday.year,
                target.startMonday.monthValue - 1,
                target.startMonday.dayOfMonth,
            ).apply {
                setTitle("选择第 1 周周一")
                show()
            }
        }
    }

    if (showTimetableEditor && currentTerm != null) {
        TimetableEditorDialog(
            term = currentTerm,
            onDismiss = { showTimetableEditor = false },
            onSave = { sections ->
                vm.updateTermTimeTable(sections)
                showTimetableEditor = false
            },
        )
    }
}

// ---------------- 作息时间表编辑器 ----------------

private class EditableSection(initial: SectionTime) {
    var section by mutableIntStateOf(initial.section)
    var start by mutableStateOf(initial.start.toString())
    var end by mutableStateOf(initial.end.toString())
}

@Composable
private fun TimetableEditorDialog(
    term: Term,
    onDismiss: () -> Unit,
    onSave: (List<SectionTime>) -> Unit,
) {
    val rows = remember(term.id) {
        mutableStateListOf<EditableSection>().apply {
            term.timeTable.sections.forEach { add(EditableSection(it)) }
        }
    }

    fun parseRow(row: EditableSection): SectionTime? = runCatching {
        SectionTime(row.section, LocalTime.parse(row.start.trim()), LocalTime.parse(row.end.trim()))
    }.getOrNull()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .height(480.dp),
            ) {
                Text(
                    text = "作息时间表（${term.termName}）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(rows.size, key = { rows[it].section }) { index ->
                        val row = rows[index]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "第 ${row.section} 节",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.width(44.dp),
                            )
                            OutlinedTextField(
                                value = row.start,
                                onValueChange = { row.start = it },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp),
                            )
                            Text("—")
                            OutlinedTextField(
                                value = row.end,
                                onValueChange = { row.end = it },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 4.dp),
                            )
                            TextButton(onClick = { rows.removeAt(index) }) { Text("删") }
                        }
                    }
                    item(key = "add") {
                        TextButton(
                            onClick = {
                                rows.add(
                                    EditableSection(
                                        SectionTime(
                                            (rows.maxOfOrNull { it.section } ?: 0) + 1,
                                            LocalTime.of(8, 0),
                                            LocalTime.of(8, 45),
                                        ),
                                    ),
                                )
                            },
                        ) { Text("+ 添加一节") }
                    }
                    item(key = "hint") {
                        Text(
                            text = "格式：HH:mm，例如 08:00。列表可上下滑动。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val parsed = rows.mapNotNull(::parseRow)
                val valid = parsed.size == rows.size && rows.isNotEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(
                        enabled = valid,
                        onClick = { onSave(parsed) },
                    ) { Text("保存") }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

private val CN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")
private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

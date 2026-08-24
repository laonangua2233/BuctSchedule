package com.buct.schedule.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buct.schedule.MainViewModel
import com.buct.schedule.ReminderPreview
import com.buct.schedule.model.ClassSession
import com.buct.schedule.model.Course
import com.buct.schedule.model.CurrentClassInfo
import com.buct.schedule.model.DaySchedule
import com.buct.schedule.model.SessionOccurrence
import com.buct.schedule.model.Term
import com.buct.schedule.model.WeekSchedule
import com.buct.schedule.parser.WeekExpressionParser
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    vm: MainViewModel,
    onOpenImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val terms by vm.terms.collectAsStateWithLifecycle()
    val activeTermId by vm.activeTermId.collectAsStateWithLifecycle()
    val weekSchedule by vm.weekSchedule.collectAsStateWithLifecycle()
    val weekOffset by vm.weekOffset.collectAsStateWithLifecycle()
    val bundle by vm.bundle.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.message.collect { message ->
            if (message != null) {
                snackbarHostState.showSnackbar(message)
                vm.clearMessage()
            }
        }
    }

    var termMenuExpanded by remember { mutableStateOf(false) }
    var selectedOccurrence by remember { mutableStateOf<SessionOccurrence?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val nowTick = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowTick.value = LocalDateTime.now()
        }
    }
    val nextInfo = vm.nextInfo(nowTick.value)

    val schedule = weekSchedule
    val term = schedule?.term

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("北化课表")
                        Text(
                            text = schedule?.let { "${it.term.termName} · 第 ${it.weekIndex} 周" } ?: "暂无课表",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    Box {
                        TextButton(onClick = { termMenuExpanded = true }) { Text("学期") }
                        DropdownMenu(
                            expanded = termMenuExpanded,
                            onDismissRequest = { termMenuExpanded = false },
                        ) {
                            terms.forEach { term ->
                                DropdownMenuItem(
                                    text = { Text(term.termName) },
                                    onClick = {
                                        vm.selectTerm(term.id)
                                        termMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    TextButton(onClick = onOpenImport) { Text("导入") }
                    TextButton(onClick = { showAddDialog = true }) { Text("添加") }
                    TextButton(onClick = onOpenSettings) { Text("设置") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            TodayCard(nextInfo)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val grid = schedule
                if (grid != null) {
                    item(key = "table") {
                        val tableScroll = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(tableScroll),
                        ) {
                            WeekHeaderRow(grid)
                            WeekGrid(
                                schedule = grid,
                                courses = bundle?.courses ?: emptyMap(),
                                allSessions = bundle?.sessions.orEmpty(),
                                onCourseClick = { selectedOccurrence = it },
                            )
                        }
                    }
                }
            }

            WeekNavigator(
                weekOffset = weekOffset,
                onPrevious = { vm.shiftWeek(-1) },
                onCurrent = { vm.backToCurrentWeek() },
                onNext = { vm.shiftWeek(1) },
            )
        }
    }

    selectedOccurrence?.let { occurrence ->
        term?.let { currentTerm ->
            CourseDetailDialog(
                occurrence = occurrence,
                timeText = currentTerm.timeTable.rangeText(
                    occurrence.session.startSection,
                    occurrence.session.endSection,
                ),
                onDismiss = { selectedOccurrence = null },
                onDelete = {
                    vm.deleteCourse(occurrence.course)
                    selectedOccurrence = null
                },
            )
        }
    }

    if (showAddDialog && term != null) {
        val currentTerm = term
        AddCourseDialog(
            termId = currentTerm.id,
            onDismiss = { showAddDialog = false },
            onSave = { name, teacher, place, day, start, end, weeks ->
                vm.addManualCourse(currentTerm.id, name, teacher, place, day, start, end, weeks)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun WeekNavigator(
    weekOffset: Int,
    onPrevious: () -> Unit,
    onCurrent: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onPrevious) { Text("上一周") }
        TextButton(onClick = onCurrent) { Text("本周（偏移 $weekOffset）") }
        OutlinedButton(onClick = onNext) { Text("下一周") }
    }
}

@Composable
private fun TodayCard(info: CurrentClassInfo?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val current = info?.current
            val next = info?.next
            when {
                current != null -> {
                    Column(modifier = Modifier.weight(1f)) {
                        val endText = info.currentEndsAt?.format(TIME_FMT) ?: ""
                        val placeText = current.course.place.ifBlank { "地点未排" }
                        Text(
                            text = current.course.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "$endText 下课 · $placeText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                next != null -> {
                    Column(modifier = Modifier.weight(1f)) {
                        val startText = info.nextStartsAt?.format(TIME_FMT) ?: ""
                        val placeText = next.course.place.ifBlank { "地点未排" }
                        val untilText = if (info.minutesUntilNext > 0) "还有 ${info.minutesUntilNext} 分钟" else "即将开始"
                        Text(
                            text = next.course.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "$startText · $placeText · $untilText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                info == null -> Text(
                    text = "暂无课表数据",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )

                else -> Text(
                    text = "今日无课",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun WeekHeaderRow(schedule: WeekSchedule) {
    Row(
        modifier = Modifier
            .width(TABLE_WIDTH)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Spacer(modifier = Modifier.width(TIME_COL_WIDTH))
        schedule.days.forEach { day ->
            val isToday = day.date == LocalDate.now()
            Column(
                modifier = Modifier.width(DAY_COL_WIDTH),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = DAY_LABELS[day.dayOfWeek - 1],
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = day.date.format(MONTH_DAY_FMT),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WeekGrid(
    schedule: WeekSchedule,
    courses: Map<Long, Course>,
    allSessions: List<ClassSession>,
    onCourseClick: (SessionOccurrence) -> Unit,
) {
    val maxSection = (schedule.term.timeTable.sections.maxOfOrNull { it.section } ?: 0)
        .coerceAtLeast(schedule.days.flatMap { it.occurrences }.maxOfOrNull { it.session.endSection } ?: 0)
    if (maxSection <= 0) return

    Row(
        modifier = Modifier
            .width(TABLE_WIDTH)
            .padding(horizontal = 8.dp),
    ) {
        TimeColumn(term = schedule.term, maxSection = maxSection)
        schedule.days.forEach { day ->
            DayGridColumn(
                day = day,
                maxSection = maxSection,
                weekIndex = schedule.weekIndex,
                courses = courses,
                allSessions = allSessions,
                onCourseClick = onCourseClick,
                modifier = Modifier.width(DAY_COL_WIDTH),
            )
        }
    }
}

@Composable
private fun TimeColumn(term: Term, maxSection: Int) {
    Column(modifier = Modifier.width(TIME_COL_WIDTH)) {
        for (section in 1..maxSection) {
            val sectionTime = term.timeTable.sectionTime(section)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SLOT_HEIGHT)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                    .padding(1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = section.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                    Text(
                        text = sectionTime?.start?.format(TIME_FMT) ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                    )
                    Text(
                        text = sectionTime?.end?.format(TIME_FMT) ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayGridColumn(
    day: DaySchedule,
    maxSection: Int,
    weekIndex: Int,
    courses: Map<Long, Course>,
    allSessions: List<ClassSession>,
    onCourseClick: (SessionOccurrence) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 该星期存在、但本周不上（单双周/未到周次）的课，灰底白字占位。
    val placeholders = allSessions
        .filter { it.dayOfWeek == day.dayOfWeek && it.weeks.isNotEmpty() && weekIndex !in it.weeks }
        .mapNotNull { session -> courses[session.courseId]?.let { session to it } }

    Box(
        modifier = modifier
            .height(SLOT_HEIGHT * maxSection)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.04f)),
    ) {
        // 底层：每个节次一个浅色单元格，形成表格网格。
        Column {
            for (section in 1..maxSection) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SLOT_HEIGHT)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.10f)),
                )
            }
        }
        // 灰底占位：非本周课程，先画在下面。
        placeholders.forEach { (session, course) ->
            val span = session.endSection - session.startSection + 1
            CourseGridBlock(
                occurrence = SessionOccurrence(session, course),
                spanSections = span,
                isPlaceholder = true,
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = SLOT_HEIGHT * (session.startSection - 1))
                    .height(SLOT_HEIGHT * span),
            )
        }
        // 上层：本周课程块，按节次绝对定位，跨节次合并显示。
        day.occurrences.forEach { occurrence ->
            val span = occurrence.session.endSection - occurrence.session.startSection + 1
            CourseGridBlock(
                occurrence = occurrence,
                spanSections = span,
                isPlaceholder = false,
                onClick = { onCourseClick(occurrence) },
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = SLOT_HEIGHT * (occurrence.session.startSection - 1))
                    .height(SLOT_HEIGHT * span),
            )
        }
    }
}

@Composable
private fun CourseGridBlock(
    occurrence: SessionOccurrence,
    spanSections: Int,
    isPlaceholder: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (isPlaceholder) {
        MaterialTheme.colorScheme.background
    } else {
        runCatching {
            Color(android.graphics.Color.parseColor(occurrence.course.color))
        }.getOrDefault(MaterialTheme.colorScheme.primary)
    }
    val contentColor = if (isPlaceholder) Color(0xFF9E9E9E) else Color.White
    val teacherText = occurrence.course.teacher.ifBlank { "教师未排" }
    val weeksText = WeekExpressionParser.format(occurrence.session.weeks)

    Box(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(background.copy(alpha = 0.92f))
            .then(if (isPlaceholder) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 4.dp, vertical = 3.dp),
    ) {
        Column {
            Text(
                text = occurrence.course.name,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = when {
                    spanSections >= 3 -> 2
                    spanSections == 2 -> 1
                    else -> 1
                },
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$teacherText · $weeksText",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 8.sp,
                color = contentColor.copy(alpha = 0.95f),
                maxLines = if (spanSections >= 2) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CourseDetailDialog(
    occurrence: SessionOccurrence,
    timeText: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    val course = occurrence.course
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(course.name) },
        text = {
            Column {
                DetailLine("教师", course.teacher)
                DetailLine("地点", course.place)
                DetailLine("周次", WeekExpressionParser.format(occurrence.session.weeks))
                DetailLine(
                    "节次",
                    "第${occurrence.session.startSection}-${occurrence.session.endSection}节 · $timeText",
                )
                if (course.type.isNotBlank()) DetailLine("性质", course.type)
            }
        },
        confirmButton = {
            TextButton(onClick = onDelete) {
                Text("删除课程", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Text(
        text = "$label：${value.ifBlank { "—" }}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}

@Composable
private fun AddCourseDialog(
    termId: Long,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int, Int, Int, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var teacher by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var weeks by remember { mutableStateOf("1-16周") }
    var dayIndex by remember { mutableStateOf(0) }
    var startIndex by remember { mutableStateOf(0) }
    var endIndex by remember { mutableStateOf(1) }

    val days = (1..7).toList()
    val sections = (1..12).toList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动添加课程") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("课程名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    label = { Text("教师（可选）") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
                OutlinedTextField(
                    value = place,
                    onValueChange = { place = it },
                    label = { Text("地点（可选）") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
                DropdownSelect(
                    label = "星期",
                    selectedLabel = DAY_LABELS[dayIndex],
                    options = days,
                    labelOf = { DAY_LABELS[it - 1] },
                    onSelect = { dayIndex = it - 1 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
                Row(modifier = Modifier.padding(top = 6.dp)) {
                    DropdownSelect(
                        label = "开始节",
                        selectedLabel = "第 ${sections[startIndex]} 节",
                        options = sections,
                        labelOf = { "第 $it 节" },
                        onSelect = { startIndex = it - 1 },
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                    )
                    DropdownSelect(
                        label = "结束节",
                        selectedLabel = "第 ${sections[endIndex]} 节",
                        options = sections,
                        labelOf = { "第 $it 节" },
                        onSelect = { endIndex = it - 1 },
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp),
                    )
                }
                OutlinedTextField(
                    value = weeks,
                    onValueChange = { weeks = it },
                    label = { Text("周次（如 1-16周 或 1-8,10-16周(单)）") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && endIndex >= startIndex,
                onClick = {
                    onSave(
                        name, teacher, place,
                        days[dayIndex], sections[startIndex], sections[endIndex], weeks,
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun ifNotNull(value: String?, transform: (String) -> String): String =
    if (value.isNullOrBlank()) "" else transform(value)

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val DATE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val MONTH_DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd")
private val SLOT_HEIGHT = 52.dp
private val TIME_COL_WIDTH = 38.dp
private val DAY_COL_WIDTH = 64.dp
private val TABLE_WIDTH = TIME_COL_WIDTH + DAY_COL_WIDTH * 7

package com.buct.schedule

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buct.schedule.data.TermBundle
import com.buct.schedule.data.toTerm
import com.buct.schedule.model.Course
import com.buct.schedule.model.CurrentClassInfo
import com.buct.schedule.model.SectionTime
import com.buct.schedule.model.Term
import com.buct.schedule.model.WeekSchedule
import com.buct.schedule.parser.KbListParser
import com.buct.schedule.parser.ScheduleParseResult
import com.buct.schedule.schedule.ScheduleEngine
import com.buct.schedule.schedule.UpcomingOccurrence
import com.buct.schedule.ui.CardStyle
import com.buct.schedule.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class ImportDraft(
    val result: ScheduleParseResult,
    val source: String,
)

/** 今日卡片上的“下次提醒”预览。 */
data class ReminderPreview(
    val occurrence: UpcomingOccurrence,
    val minutesBefore: Int,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as BuctApp).container
    private val repository = container.repository
    private val settings = container.settings
    private val engine = ScheduleEngine()

    val terms: StateFlow<List<Term>> = repository.terms
        .map { entities -> entities.map { it.toTerm() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeTermId: StateFlow<Long?> = repository.activeTermId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val reminderEnabled: StateFlow<Boolean> = settings.reminderEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val reminderMinutes: StateFlow<Int> = settings.reminderMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 15)

    val fluidCloudEnabled: StateFlow<Boolean> = settings.fluidCloudEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val cardBgMode: StateFlow<String> = settings.cardBgMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardStyle.MODE_AUTO)

    val cardTextMode: StateFlow<String> = settings.cardTextMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardStyle.TEXT_AUTO)

    private val _weekOffset = MutableStateFlow(0)
    val weekOffset: StateFlow<Int> = _weekOffset

    @OptIn(ExperimentalCoroutinesApi::class)
    val bundle: StateFlow<TermBundle?> =
        combine(repository.activeTermId, repository.terms) { active, entities ->
            active ?: entities.firstOrNull()?.id
        }.flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeTermBundle(id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val weekSchedule: StateFlow<WeekSchedule?> = combine(bundle, _weekOffset) { currentBundle, offset ->
        currentBundle?.let {
            val currentWeek = engine.weekIndexFor(LocalDate.now(), it.term.startMonday)
            val baseWeek = if (currentWeek < 1) 1 else currentWeek
            val targetWeek = (baseWeek + offset).coerceAtLeast(1)
            engine.buildWeek(it.term, it.courses, it.sessions, targetWeek)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 当前会收到的下一条上课提醒（用于让用户直接核对周次/时间是否正确）。 */
    val nextReminder: StateFlow<ReminderPreview?> =
        combine(bundle, settings.reminderEnabled, settings.reminderMinutes) { currentBundle, enabled, minutes ->
            if (!enabled || currentBundle == null) {
                null
            } else {
                val now = LocalDateTime.now()
                engine.upcomingOccurrences(
                    currentBundle.term, currentBundle.courses, currentBundle.sessions, now,
                ).firstOrNull { it.start.isAfter(now) }?.let { ReminderPreview(it, minutes) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _importDraft = MutableStateFlow<ImportDraft?>(null)
    val importDraft: StateFlow<ImportDraft?> = _importDraft

    private val _importBusy = MutableStateFlow(false)
    val importBusy: StateFlow<Boolean> = _importBusy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _importCompleted = MutableStateFlow(0L)
    val importCompleted: StateFlow<Long> = _importCompleted

    // ---------------- 导入 ----------------

    /** WebView 注入脚本回传的包装 JSON。 */
    fun onWebJson(wrapperJson: String) {
        if (_importDraft.value != null || _importBusy.value) return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.Default) { KbListParser.parsePayload(wrapperJson) } }
                .onSuccess { _importDraft.value = ImportDraft(it, "网页授权导入") }
                .onFailure { _message.value = "课表抓取失败：${it.message ?: "返回格式无法识别"}" }
        }
    }

    /** 直连账号导入。密码只在内存中使用，不落盘。 */
    fun directImport(username: String, password: String, xnm: String, xqm: String) {
        if (_importBusy.value) return
        viewModelScope.launch {
            _importBusy.value = true
            _message.value = null
            runCatching {
                withContext(Dispatchers.IO) {
                    container.zfClient.import(username.trim(), password, xnm.trim(), xqm.trim())
                }
            }.onSuccess {
                _importDraft.value = ImportDraft(it, "账号直连导入")
            }.onFailure {
                _message.value = "导入失败：${it.message ?: "未知错误"}" +
                    "（若学校入口使用统一身份认证/验证码，请改用网页授权导入）"
            }
            _importBusy.value = false
        }
    }

    fun cancelDraft() {
        _importDraft.value = null
    }

    /** 用户确认“第 1 周周一”的日期后落库。 */
    fun confirmDraft(startMonday: LocalDate) {
        val draft = _importDraft.value ?: return
        viewModelScope.launch {
            runCatching {
                val termId = repository.importPayload(draft.result, startMonday)
                settings.setActiveTermId(termId)
                val bundleAfter = repository.loadBundle(termId)
                val conflicts = bundleAfter?.let {
                    engine.findConflicts(it.courses, it.sessions).size
                } ?: 0
                val sessionCount = draft.result.sessions.size
                val conflictText = if (conflicts > 0) "；检测到 $conflicts 处时间冲突" else ""
                val skippedText = if (draft.result.skippedCount > 0) "；跳过 ${draft.result.skippedCount} 条信息不全的排课" else ""
                _message.value = "已导入 ${draft.result.courses.size} 门课程（$sessionCount 条排课）$conflictText$skippedText"
                _weekOffset.value = 0
                _importCompleted.value += 1
            }.onFailure {
                _message.value = "保存课表失败：${it.message ?: "未知错误"}"
            }
            _importDraft.value = null
            refreshRemindersAndWidgets()
        }
    }

    // ---------------- 课表操作 ----------------

    fun selectTerm(termId: Long) {
        viewModelScope.launch {
            settings.setActiveTermId(termId)
            _weekOffset.value = 0
        }
    }

    fun shiftWeek(delta: Int) {
        _weekOffset.value += delta
    }

    fun backToCurrentWeek() {
        _weekOffset.value = 0
    }

    /** 应用回到前台/启动时调用：取消旧闹钟并按当前数据重排，消除任何过期闹钟，同时刷新桌面小组件。 */
    fun refreshReminders() {
        refreshRemindersAndWidgets()
    }

    private fun refreshRemindersAndWidgets() {
        viewModelScope.launch {
            container.reminderScheduler.reschedule()
            WidgetUpdater.update(getApplication(), container.repository, container.settings)
        }
    }

    fun nextInfo(now: LocalDateTime): CurrentClassInfo? = bundle.value?.let {
        engine.currentOrNext(it.term, it.courses, it.sessions, now)
    }

    fun addManualCourse(
        termId: Long,
        name: String,
        teacher: String,
        place: String,
        dayOfWeek: Int,
        startSection: Int,
        endSection: Int,
        weeksText: String,
    ) {
        viewModelScope.launch {
            runCatching {
                repository.addManualCourse(
                    termId, name, teacher, place,
                    dayOfWeek, startSection, endSection, weeksText,
                )
            }.onSuccess {
                _message.value = "已添加课程「${name.trim()}」"
                refreshRemindersAndWidgets()
            }.onFailure {
                _message.value = "添加失败：${it.message ?: "未知错误"}"
            }
        }
    }

    fun deleteCourse(course: Course) {
        viewModelScope.launch {
            repository.deleteCourse(course)
            _message.value = "已删除课程「${course.name}」"
            refreshRemindersAndWidgets()
        }
    }

    // ---------------- 设置 ----------------

    fun setReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setReminderEnabled(enabled)
            refreshRemindersAndWidgets()
            _message.value = if (enabled) "已开启上课提醒" else "已关闭上课提醒"
        }
    }

    fun setReminderMinutes(minutes: Int) {
        viewModelScope.launch {
            settings.setReminderMinutes(minutes)
            refreshRemindersAndWidgets()
            _message.value = "上课提醒改为提前 $minutes 分钟"
        }
    }

    fun updateTermStartDate(startMonday: LocalDate) {
        val currentBundle = bundle.value ?: return
        viewModelScope.launch {
            runCatching {
                repository.updateTermStartDate(currentBundle.term.id, startMonday)
                refreshRemindersAndWidgets()
                _message.value = "开学日期已更新：第 1 周周一 = ${startMonday.format(CN_DATE)}"
            }.onFailure {
                _message.value = "更新开学日期失败：${it.message ?: "未知错误"}"
            }
        }
    }

    fun updateTermTimeTable(sections: List<SectionTime>) {
        val currentBundle = bundle.value ?: return
        viewModelScope.launch {
            runCatching {
                repository.updateTermTimeTable(currentBundle.term.id, sections)
                refreshRemindersAndWidgets()
                _message.value = "作息时间表已保存（${sections.size} 节）"
            }.onFailure {
                _message.value = "保存作息时间表失败：${it.message ?: "未知错误"}"
            }
        }
    }

    fun setFluidCloudEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setFluidCloudEnabled(enabled)
            refreshRemindersAndWidgets()
            _message.value = if (enabled) "已开启流体云实时活动（ColorOS 16）" else "已关闭流体云实时活动"
        }
    }

    fun setCardBgMode(mode: String) {
        viewModelScope.launch {
            settings.setCardBgMode(mode)
            refreshRemindersAndWidgets()
            _message.value = "卡片背景已更新"
        }
    }

    fun setCardTextMode(mode: String) {
        viewModelScope.launch {
            settings.setCardTextMode(mode)
            refreshRemindersAndWidgets()
            _message.value = "卡片文字颜色已更新"
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    companion object {
        private val CN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")
    }
}

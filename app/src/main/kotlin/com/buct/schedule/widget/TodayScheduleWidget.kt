package com.buct.schedule.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.buct.schedule.MainActivity

class TodayScheduleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetUpdater.currentSnapshot(context)
        provideContent {
            TodayContent(snapshot)
        }
    }
}

@Composable
private fun TodayContent(snapshot: WidgetSnapshot) {
    // 纵向只有 1 格（如 4×1）时使用紧凑布局：保证“地点 · 课程名”完整可见，地点放在最前不被截断。
    if (LocalSize.current.height <= 64.dp) {
        CompactTodayContent(snapshot)
        return
    }
    val bg = parseWidgetColor(snapshot.bgColor)
    val text = parseWidgetColor(snapshot.textColor)

    GlanceTheme {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(bg))
                .cornerRadius(18.dp)
                .padding(14.dp)
                .clickable(
                    actionStartActivity(Intent(LocalContext.current, MainActivity::class.java)),
                ),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Text(
                    text = snapshot.todayTitle,
                    style = TextStyle(
                        color = ColorProvider(text),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
                if (snapshot.todayTime.isNotBlank()) {
                    Text(
                        text = snapshot.todayTime,
                        style = TextStyle(
                            color = ColorProvider(text),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = snapshot.todayName,
                style = TextStyle(
                    color = ColorProvider(text),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                ),
                maxLines = 2,
            )
            if (snapshot.todayHint.isNotBlank()) {
                Spacer(modifier = GlanceModifier.height(3.dp))
                Text(
                    text = snapshot.todayHint,
                    style = TextStyle(color = ColorProvider(text.copy(alpha = 0.85f)), fontSize = 11.sp),
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun CompactTodayContent(snapshot: WidgetSnapshot) {
    val bg = parseWidgetColor(snapshot.bgColor)
    val text = parseWidgetColor(snapshot.textColor)

    GlanceTheme {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(bg))
                .cornerRadius(12.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clickable(
                    actionStartActivity(Intent(LocalContext.current, MainActivity::class.java)),
                ),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = listOf(snapshot.todayTitle, snapshot.todayTime)
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                    style = TextStyle(
                        color = ColorProvider(text),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
                if (snapshot.todayHint.isNotBlank()) {
                    Text(
                        text = snapshot.todayHint,
                        style = TextStyle(color = ColorProvider(text.copy(alpha = 0.85f)), fontSize = 10.sp),
                        maxLines = 1,
                    )
                }
            }
            // 地点放在最前面：单行放不下时先截断课程名，上课地点始终完整可见。
            Text(
                text = if (snapshot.todayPlace.isNotBlank()) {
                    "${snapshot.todayPlace} · ${snapshot.todayName}"
                } else {
                    snapshot.todayName
                },
                style = TextStyle(
                    color = ColorProvider(text),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

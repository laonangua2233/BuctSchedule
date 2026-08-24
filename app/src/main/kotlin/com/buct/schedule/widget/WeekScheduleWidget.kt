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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.buct.schedule.MainActivity

class WeekScheduleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetUpdater.currentSnapshot(context)
        provideContent {
            WeekContent(snapshot)
        }
    }
}

@Composable
private fun WeekContent(snapshot: WidgetSnapshot) {
    val bg = parseWidgetColor(snapshot.bgColor)
    val text = parseWidgetColor(snapshot.textColor)

    GlanceTheme {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(bg))
                .cornerRadius(18.dp)
                .padding(12.dp)
                .clickable(
                    actionStartActivity(Intent(LocalContext.current, MainActivity::class.java)),
                ),
        ) {
            Text(
                text = snapshot.weekTitle,
                style = TextStyle(
                    color = ColorProvider(text),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(4.dp))

            if (snapshot.days.all { it.blocks.isEmpty() }) {
                Text(
                    text = "近三天无课",
                    style = TextStyle(color = ColorProvider(text.copy(alpha = 0.8f)), fontSize = 12.sp),
                )
            }

            snapshot.days.forEach { day ->
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                ) {
                    Text(
                        text = day.label,
                        style = TextStyle(
                            color = ColorProvider(text.copy(alpha = 0.9f)),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                        ),
                        modifier = GlanceModifier.width(48.dp),
                        maxLines = 2,
                    )
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        if (day.blocks.isEmpty()) {
                            Text(
                                text = "无课",
                                style = TextStyle(color = ColorProvider(text.copy(alpha = 0.6f)), fontSize = 10.sp),
                                maxLines = 1,
                            )
                        }
                        day.blocks.forEach { block ->
                            val blockBg = parseWidgetColor(block.bgColor)
                            val blockText = parseWidgetColor(block.textColor)
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .background(ColorProvider(blockBg))
                                    .cornerRadius(6.dp)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = block.time,
                                    style = TextStyle(
                                        color = ColorProvider(blockText),
                                        fontSize = 10.sp,
                                    ),
                                    modifier = GlanceModifier.width(52.dp),
                                    maxLines = 1,
                                )
                                Column(modifier = GlanceModifier.defaultWeight()) {
                                    Text(
                                        text = block.name,
                                        style = TextStyle(
                                            color = ColorProvider(blockText),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                        ),
                                        maxLines = 2,
                                    )
                                    if (block.place.isNotBlank()) {
                                        Text(
                                            text = block.place,
                                            style = TextStyle(
                                                color = ColorProvider(blockText.copy(alpha = 0.9f)),
                                                fontSize = 9.sp,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

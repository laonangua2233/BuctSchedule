package com.buct.schedule.widget

import androidx.compose.ui.graphics.Color

fun parseWidgetColor(hex: String): Color = if (hex == "transparent") {
    Color.Transparent
} else {
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF1B6EE8))
}

package com.buct.schedule.ui

/** 卡片配色设置解析：自动 / 透明 / 自定义背景，以及自动 / 白 / 黑文字。 */
object CardStyle {

    const val MODE_AUTO = "auto"
    const val MODE_TRANSPARENT = "transparent"
    const val TEXT_AUTO = "auto"
    const val TEXT_WHITE = "white"
    const val TEXT_BLACK = "black"

    /** 根据设置解析卡片背景（返回 "transparent" 或 #RRGGBB）。 */
    fun resolveBackground(bgMode: String, fallbackHex: String): String = when (bgMode) {
        MODE_AUTO -> fallbackHex
        MODE_TRANSPARENT -> MODE_TRANSPARENT
        else -> bgMode
    }

    /** 根据设置解析卡片文字颜色（#RRGGBB）。透明背景下自动改为深色文字。 */
    fun resolveTextHex(textMode: String, bgMode: String): String = when (textMode) {
        TEXT_WHITE -> "#FFFFFF"
        TEXT_BLACK -> "#1A1A1A"
        else -> if (bgMode == MODE_TRANSPARENT) "#1A1A1A" else "#FFFFFF"
    }

    /** 供设置页展示的预设选项。 */
    val BG_OPTIONS: List<Pair<String, String>> = listOf(
        "自动配色" to MODE_AUTO,
        "透明背景" to MODE_TRANSPARENT,
        "蓝色" to "#1E88E5",
        "绿色" to "#43A047",
        "红色" to "#E53935",
        "紫色" to "#8E24AA",
        "橙色" to "#F4511E",
        "青色" to "#00897B",
        "深蓝" to "#3949AB",
        "粉色" to "#D81B60",
        "棕色" to "#6D4C41",
        "灰色" to "#546E7A",
    )

    val TEXT_OPTIONS: List<Pair<String, String>> = listOf(
        "自动（透明背景为深色）" to TEXT_AUTO,
        "白色" to TEXT_WHITE,
        "黑色" to TEXT_BLACK,
    )
}

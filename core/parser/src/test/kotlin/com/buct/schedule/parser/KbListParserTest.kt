package com.buct.schedule.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KbListParserTest {

    private val fixture = """
    {
      "xsxx": {"xh": "2021010101", "xm": "测试同学"},
      "xkkg": true,
      "kbList": [
        {
          "kcmc": "高等数学A",
          "skjs": "张老师",
          "jc": "1-2",
          "jcs": 2,
          "xqj": "1",
          "cdmc": "主教-101",
          "zcd": "1-16周",
          "kkbm_id": "K001",
          "kcxzmc": "必修",
          "xf": "5.0"
        },
        {
          "kcmc": "大学物理",
          "skjs": "李老师",
          "jc": "3-4",
          "jcs": 2,
          "xqj": "星期一",
          "cdmc": "科教-201",
          "zcd": "1-16周(单)",
          "kkbm_id": "K002"
        },
        {
          "kcmc": "大学物理",
          "skjs": "李老师",
          "jc": "3-4",
          "xqj": "星期三",
          "cdmc": "科教-201",
          "zcd": [1, 3, 5, 7],
          "kkbm_id": "K002"
        },
        {
          "kcmc": "体育",
          "xm": "王老师",
          "jc": "5",
          "jcs": 2,
          "xqj": "5",
          "jasmc": "操场",
          "zcd": "2-17周(双)"
        }
      ]
    }
    """.trimIndent()

    @Test
    fun `parses typical zf kbList`() {
        val result = KbListParser.parse("2024", "3", fixture)

        assertEquals("2024", result.xnm)
        assertEquals("3", result.xqm)
        assertEquals("测试同学", result.studentName)
        // fixture 有 4 行排课，但大学物理出现两次，合并后是 3 门课程。
        assertEquals(3, result.courses.size)
        assertEquals(4, result.sessions.size)
    }

    @Test
    fun `merges same course into one course with multiple sessions`() {
        val result = KbListParser.parse("2024", "3", fixture)

        val physics = result.courses.first { it.name == "大学物理" }
        assertEquals("李老师", physics.teacher)
        assertEquals(2, result.sessions.count { it.courseKey == physics.importKey })
    }

    @Test
    fun `parses jc plus jcs expansion`() {
        val result = KbListParser.parse("2024", "3", fixture)

        val peCourse = result.courses.first { it.name == "体育" }
        val pe = result.sessions.first { it.courseKey == peCourse.importKey }
        assertEquals(5, pe.startSection)
        assertEquals(6, pe.endSection)
        assertEquals((2..16 step 2).toSet(), pe.weeks)
        assertEquals(5, pe.dayOfWeek)
    }

    @Test
    fun `parses weekday names and week arrays`() {
        val result = KbListParser.parse("2024", "3", fixture)

        val physicsSessions = result.sessions.filter { it.courseKey == "K002" }
        assertEquals(listOf(1, 3), physicsSessions.map { it.dayOfWeek })
        assertEquals(setOf(1, 3, 5, 7), physicsSessions.last().weeks)
    }

    @Test
    fun `parses webview wrapper payload`() {
        val wrapper = """{"xnm":"2024","xqm":"3","payload":$fixture}"""
        val result = KbListParser.parsePayload(wrapper)

        assertEquals("2024", result.xnm)
        assertEquals(3, result.courses.size)
    }

    @Test(expected = ZfParseException::class)
    fun `throws on login page response`() {
        KbListParser.parse("2024", "3", "<html>请先登录</html>")
    }

    @Test
    fun `tolerates unknown extra fields`() {
        val extra = """{"kbList":[{"kcmc":"英语","jc":"1-2","xqj":"2","zcd":"1-8周","whatever":123}]}"""
        val result = KbListParser.parse("2024", "12", extra)
        assertTrue(result.courses.single().name == "英语")
    }
}

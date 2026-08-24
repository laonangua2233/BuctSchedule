package com.buct.schedule.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class WeekExpressionParserTest {

    @Test
    fun `parses simple range`() {
        assertEquals((1..16).toSet(), WeekExpressionParser.parse("1-16周"))
    }

    @Test
    fun `parses multiple ranges`() {
        assertEquals(
            (1..8).toSet() + (10..16).toSet(),
            WeekExpressionParser.parse("1-8,10-16周"),
        )
    }

    @Test
    fun `parses odd weeks`() {
        assertEquals((1..15 step 2).toSet(), WeekExpressionParser.parse("1-16周(单)"))
        assertEquals((1..15 step 2).toSet(), WeekExpressionParser.parse("1-16周（单）"))
    }

    @Test
    fun `parses even weeks`() {
        assertEquals((2..16 step 2).toSet(), WeekExpressionParser.parse("2-16周(双)"))
    }

    @Test
    fun `parses single week and ignores garbage`() {
        assertEquals(setOf(5), WeekExpressionParser.parse("5周"))
        assertEquals(emptySet<Int>(), WeekExpressionParser.parse(""))
        assertEquals(emptySet<Int>(), WeekExpressionParser.parse(null))
        assertEquals(emptySet<Int>(), WeekExpressionParser.parse("待定"))
    }

    @Test
    fun `formats compressed expression`() {
        assertEquals("1-16周", WeekExpressionParser.format((1..16).toSet()))
        assertEquals("1-8,10-16周", WeekExpressionParser.format((1..8).toSet() + (10..16).toSet()))
        assertEquals("1-15周(单)", WeekExpressionParser.format((1..15 step 2).toSet()))
        assertEquals("2-16周(双)", WeekExpressionParser.format((2..16 step 2).toSet()))
    }
}

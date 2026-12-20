package com.openupnp.core.dlna

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class ByteRangeParserTest {
    @Test
    fun parsesOpenEndedRange() {
        val result = ByteRangeParser.parse("bytes=100-", 1000L)
        assertEquals(ByteRangeResult.Satisfiable(100L, 999L, 1000L), result)
        val ok = result as ByteRangeResult.Satisfiable
        assertEquals(900L, ok.contentLength)
        assertEquals("bytes 100-999/1000", ok.contentRangeHeader)
    }

    @Test
    fun parsesExplicitRangeAndClampsEndPastEof() {
        val exact = ByteRangeParser.parse("bytes=0-65535", 200_000L)
        assertEquals(ByteRangeResult.Satisfiable(0L, 65535L, 200_000L), exact)

        val clamped = ByteRangeParser.parse("bytes=50-5000", 100L)
        assertEquals(ByteRangeResult.Satisfiable(50L, 99L, 100L), clamped)
    }

    @Test
    fun parsesSuffixRange() {
        val suffix = ByteRangeParser.parse("bytes=-250", 1000L)
        assertEquals(ByteRangeResult.Satisfiable(750L, 999L, 1000L), suffix)

        val largerThanFile = ByteRangeParser.parse("bytes=-5000", 100L)
        assertEquals(ByteRangeResult.Satisfiable(0L, 99L, 100L), largerThanFile)
    }

    @Test
    fun rejectsInvalidAndOutOfBoundsRanges() {
        val cases = listOf(
            "bytes=1000-" to 1000L,
            "bytes=500-400" to 1000L,
            "bytes=-0" to 1000L,
            "bytes=-" to 1000L,
            "bytes=abc-def" to 1000L,
            "items=0-10" to 1000L,
            "bytes=0-10" to 0L,
            "bytes=0-10-20" to 1000L,
            "bytes=+0-+10" to 1000L,
            "bytes=-+5" to 1000L,
            "bytes=0 - 10" to 1000L,
            "bytes=99999999999999999999999-" to 1000L,
        )
        for ((header, length) in cases) {
            val result = ByteRangeParser.parse(header, length)
            assertTrue(result is ByteRangeResult.Unsatisfiable, "Expected Unsatisfiable for $header / $length")
        }
    }

    @Test
    fun clampsOverflowingExplicitEndAndSuffixPerRfc9110() {
        val hugeEnd = ByteRangeParser.parse("bytes=10-99999999999999999999999", 100L)
        assertEquals(ByteRangeResult.Satisfiable(10L, 99L, 100L), hugeEnd)

        val hugeSuffix = ByteRangeParser.parse("bytes=-99999999999999999999999", 100L)
        assertEquals(ByteRangeResult.Satisfiable(0L, 99L, 100L), hugeSuffix)
    }

    @Test
    fun randomizedRangeInvariantCheck() {
        val rng = Random(42)
        repeat(500) {
            val total = rng.nextLong(1L, 50_000_000L)
            val start = rng.nextLong(0L, total * 2)
            val end = rng.nextLong(0L, total * 2)
            val result = ByteRangeParser.parse("bytes=$start-$end", total)
            if (result is ByteRangeResult.Satisfiable) {
                assertTrue(result.start in 0L until total)
                assertTrue(result.end in result.start until total)
                assertEquals(result.end - result.start + 1L, result.contentLength)
                assertTrue(result.contentLength in 1L..total)
            } else {
                assertTrue(start >= total || end < start)
            }
        }
    }
}

package com.openupnp.core.dlna

sealed interface ByteRangeResult {
    data class Satisfiable(
        val start: Long,
        val end: Long,
        val totalLength: Long,
    ) : ByteRangeResult {
        init {
            require(totalLength > 0L) { "totalLength must be positive" }
            require(start in 0L until totalLength) { "start out of bounds: $start / $totalLength" }
            require(end in start until totalLength) { "end out of bounds: $end / $totalLength" }
        }

        val contentLength: Long
            get() = end - start + 1L

        val contentRangeHeader: String
            get() = "bytes $start-$end/$totalLength"
    }

    data class Unsatisfiable(val totalLength: Long) : ByteRangeResult {
        val contentRangeHeader: String
            get() = "bytes */$totalLength"
    }
}

object ByteRangeParser {
    /**
     * Parses an HTTP Range header against a known non-negative entity size.
     * Invariants:
     * - Returns Satisfiable only when 0 <= start <= end < totalLength and contentLength > 0.
     * - Clamps explicit end values past EOF to totalLength - 1 per RFC 9110 section 14.1.2.
     * - Rejects empty files, negative bounds, inverted bounds, zero-length suffixes, and malformed syntax.
     */
    fun parse(rangeHeader: String, totalLength: Long): ByteRangeResult {
        if (totalLength <= 0L) {
            return ByteRangeResult.Unsatisfiable(totalLength.coerceAtLeast(0L))
        }
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        // Handle first byte-range-spec (Smart TVs issue single-range seek requests).
        val spec = trimmed.substring(6).substringBefore(',').trim()
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0 || spec.indexOf('-', dashIdx + 1) >= 0) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        // RFC 9110 section 14.1.2: first-pos, last-pos, and suffix-length are strictly 1*DIGIT (no signs/spaces).
        val startPart = spec.substring(0, dashIdx)
        val endPart = spec.substring(dashIdx + 1)

        if (startPart.isEmpty() && endPart.isEmpty()) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        return if (startPart.isEmpty()) {
            // Suffix byte range: bytes=-N
            val suffixLength = parseUnsignedDigitsSaturated(endPart)
            if (suffixLength == null || suffixLength <= 0L) {
                ByteRangeResult.Unsatisfiable(totalLength)
            } else {
                val start = (totalLength - suffixLength).coerceAtLeast(0L)
                ByteRangeResult.Satisfiable(
                    start = start,
                    end = totalLength - 1L,
                    totalLength = totalLength,
                )
            }
        } else {
            val start = parseUnsignedDigitsExact(startPart)
            if (start == null || start >= totalLength) {
                return ByteRangeResult.Unsatisfiable(totalLength)
            }
            val end = if (endPart.isEmpty()) {
                totalLength - 1L
            } else {
                val parsedEnd = parseUnsignedDigitsSaturated(endPart)
                    ?: return ByteRangeResult.Unsatisfiable(totalLength)
                if (parsedEnd < start) {
                    return ByteRangeResult.Unsatisfiable(totalLength)
                }
                parsedEnd.coerceAtMost(totalLength - 1L)
            }
            ByteRangeResult.Satisfiable(
                start = start,
                end = end,
                totalLength = totalLength,
            )
        }
    }

    private fun isAsciiDigits(raw: String): Boolean =
        raw.isNotEmpty() && raw.all { it in '0'..'9' }

    private fun parseUnsignedDigitsExact(raw: String): Long? {
        if (!isAsciiDigits(raw)) return null
        return raw.toLongOrNull()
    }

    private fun parseUnsignedDigitsSaturated(raw: String): Long? {
        if (!isAsciiDigits(raw)) return null
        return raw.toLongOrNull() ?: Long.MAX_VALUE
    }
}

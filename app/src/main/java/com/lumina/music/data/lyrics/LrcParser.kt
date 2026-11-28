package com.lumina.music.data.lyrics

import com.lumina.music.data.model.LyricLine

object LrcParser {
    private val TIME_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val META_REGEX = Regex("""^\[(ti|ar|al|by|offset|re|ve):.*]$""", RegexOption.IGNORE_CASE)

    fun parse(rawLrc: String?, rawTranslation: String? = null): List<LyricLine> {
        if (rawLrc.isNullOrBlank()) return emptyList()
        val mainLines = parseSingle(rawLrc)
        if (mainLines.isEmpty()) return emptyList()

        val transLines = if (!rawTranslation.isNullOrBlank()) parseSingle(rawTranslation) else emptyList()
        if (transLines.isEmpty()) {
            return mainLines.map { LyricLine(timeMs = it.first, text = it.second) }
        }

        // Match translation lines within a 450ms tolerance window
        return mainLines.map { (timeMs, text) ->
            val matched = transLines.minByOrNull { kotlin.math.abs(it.first - timeMs) }
                ?.takeIf { kotlin.math.abs(it.first - timeMs) <= 450L }
                ?.second
                ?.takeIf { it.isNotBlank() && it != text }
            LyricLine(
                timeMs = timeMs,
                text = text,
                translation = matched,
            )
        }
    }

    private fun parseSingle(raw: String): List<Pair<Long, String>> {
        val result = mutableListOf<Pair<Long, String>>()
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

        for (line in cleaned.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || META_REGEX.matches(trimmed)) continue

            val matches = TIME_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            val text = TIME_REGEX.replace(trimmed, "").trim()
            if (text.isEmpty() || text == "//") continue

            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = minutes * 60_000L + seconds * 1_000L + millis
                result.add(totalMs to text)
            }
        }
        return result.sortedBy { it.first }
    }

    fun findActiveIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs + 120L) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }
}

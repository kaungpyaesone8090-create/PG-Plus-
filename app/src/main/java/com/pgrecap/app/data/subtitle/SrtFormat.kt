package com.pgrecap.app.data.subtitle

import java.util.Locale

/** Parses and writes SubRip (.srt) subtitle files. Pure Kotlin, unit-tested. */
object SrtFormat {

    private val timingRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )

    fun parse(content: String): List<SubtitleCue> {
        val normalized = content
            .replace("﻿", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val blocks = normalized.split(Regex("\n[ \t]*\n"))
        val cues = mutableListOf<SubtitleCue>()
        for (block in blocks) {
            val lines = block.trim().lines()
            val timingIndex = lines.indexOfFirst { timingRegex.containsMatchIn(it) }
            if (timingIndex < 0) continue
            val g = timingRegex.find(lines[timingIndex])?.groupValues ?: continue
            val start = toMs(g[1], g[2], g[3], g[4])
            val end = toMs(g[5], g[6], g[7], g[8])
            val text = lines.drop(timingIndex + 1).joinToString("\n").trim()
            cues += SubtitleCue(id = cues.size + 1L, startMs = start, endMs = end, text = text)
        }
        return cues
    }

    fun format(cues: List<SubtitleCue>): String = buildString {
        cues.sortedBy { it.startMs }.forEachIndexed { index, cue ->
            append(index + 1).append('\n')
            append(formatTime(cue.startMs)).append(" --> ").append(formatTime(cue.endMs)).append('\n')
            append(cue.text.trim()).append("\n\n")
        }
    }

    fun formatTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0)
        val h = safe / 3_600_000
        val m = (safe % 3_600_000) / 60_000
        val s = (safe % 60_000) / 1000
        val millis = safe % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
    }

    /** Accepts "hh:mm:ss,mmm", "hh:mm:ss", "mm:ss" or "mm:ss.mmm". Returns null if invalid. */
    fun parseTime(input: String): Long? {
        val trimmed = input.trim().replace('.', ',')
        val (clock, millisPart) = trimmed.split(',').let {
            if (it.size > 2) return null
            it[0] to it.getOrNull(1)
        }
        val parts = clock.split(':')
        if (parts.size !in 2..3) return null
        val numbers = parts.map { it.toLongOrNull() ?: return null }
        val (h, m, s) = if (numbers.size == 3) Triple(numbers[0], numbers[1], numbers[2])
        else Triple(0L, numbers[0], numbers[1])
        if (m !in 0L..59L || s !in 0L..59L || h < 0L) return null
        val millis = when {
            millisPart == null -> 0L
            millisPart.isEmpty() || millisPart.length > 3 -> return null
            else -> millisPart.padEnd(3, '0').toLongOrNull() ?: return null
        }
        return h * 3_600_000 + m * 60_000 + s * 1000 + millis
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long =
        h.toLong() * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1000 + ms.padEnd(3, '0').toLong()
}

package com.pgrecap.app.data.subtitle

/** The subtitle file formats the app can write, beyond SubRip (.srt). */
enum class SubtitleFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    SRT("SubRip (.srt)", "srt", "application/x-subrip"),
    VTT("WebVTT (.vtt)", "vtt", "text/vtt"),
    TXT("Plain text (.txt)", "txt", "text/plain");

    fun fileName(base: String) = "$base.$extension"
}

object SubtitleWriter {

    fun write(cues: List<SubtitleCue>, format: SubtitleFormat): String = when (format) {
        SubtitleFormat.SRT -> SrtFormat.format(cues)
        SubtitleFormat.VTT -> vtt(cues)
        SubtitleFormat.TXT -> txt(cues)
    }

    /** WebVTT uses a header and a dot before the milliseconds. */
    fun vtt(cues: List<SubtitleCue>): String = buildString {
        append("WEBVTT\n\n")
        cues.sortedBy { it.startMs }.forEachIndexed { index, cue ->
            append(index + 1).append('\n')
            append(vttTime(cue.startMs)).append(" --> ").append(vttTime(cue.endMs)).append('\n')
            append(cue.text.trim()).append("\n\n")
        }
    }

    /** Just the text, one line per cue, for scripts and proofreading. */
    fun txt(cues: List<SubtitleCue>): String =
        cues.sortedBy { it.startMs }
            .map { it.text.trim().replace('\n', ' ') }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    private fun vttTime(ms: Long): String = SrtFormat.formatTime(ms).replace(',', '.')
}

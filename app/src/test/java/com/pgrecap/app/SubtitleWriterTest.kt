package com.pgrecap.app

import com.pgrecap.app.data.subtitle.SubtitleCue
import com.pgrecap.app.data.subtitle.SubtitleFormat
import com.pgrecap.app.data.subtitle.SubtitleWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleWriterTest {

    private val cues = listOf(
        SubtitleCue(2, 5_000, 7_250, "ဒုတိယစာကြောင်း"),
        SubtitleCue(1, 1_000, 3_500, "ပထမစာကြောင်း")
    )

    @Test
    fun vttHasAHeaderDotMillisecondsAndSortedCues() {
        val out = SubtitleWriter.write(cues, SubtitleFormat.VTT)
        assertTrue(out.startsWith("WEBVTT"))
        assertTrue(out.contains("00:00:01.000 --> 00:00:03.500"))
        assertTrue(out.contains("00:00:05.000 --> 00:00:07.250"))
        assertTrue(out.indexOf("ပထမစာကြောင်း") < out.indexOf("ဒုတိယစာကြောင်း"))
    }

    @Test
    fun txtIsJustTheTextInOrder() {
        assertEquals(
            "ပထမစာကြောင်း\nဒုတိယစာကြောင်း",
            SubtitleWriter.write(cues, SubtitleFormat.TXT)
        )
    }

    @Test
    fun srtStillGoesThroughTheSubRipWriter() {
        val out = SubtitleWriter.write(cues, SubtitleFormat.SRT)
        assertTrue(out.contains("00:00:01,000 --> 00:00:03,500"))
    }

    @Test
    fun fileNamesUseTheRightExtension() {
        assertEquals("subs.vtt", SubtitleFormat.VTT.fileName("subs"))
        assertEquals("subs.txt", SubtitleFormat.TXT.fileName("subs"))
        assertEquals("subs.srt", SubtitleFormat.SRT.fileName("subs"))
    }
}

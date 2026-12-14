package com.pgrecap.app

import com.pgrecap.app.data.subtitle.SrtFormat
import com.pgrecap.app.data.subtitle.SubtitleCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SrtFormatTest {

    @Test
    fun parsesBasicSrtWithBurmeseText() {
        val srt = "﻿1\r\n00:00:01,000 --> 00:00:03,500\r\nမင်္ဂလာပါ\r\n\r\n" +
            "2\n01:59:58,250 --> 02:00:00,000\nနောက်ဆုံးစာကြောင်း\nဒုတိယလိုင်း\n"
        val cues = SrtFormat.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("မင်္ဂလာပါ", cues[0].text)
        assertEquals(7_198_250L, cues[1].startMs)
        assertEquals("နောက်ဆုံးစာကြောင်း\nဒုတိယလိုင်း", cues[1].text)
    }

    @Test
    fun formatRoundTrips() {
        val cues = listOf(
            SubtitleCue(1, 61_001, 62_500, "Hello"),
            SubtitleCue(2, 0, 900, "First")
        )
        val text = SrtFormat.format(cues)
        val parsed = SrtFormat.parse(text)
        assertEquals(listOf("First", "Hello"), parsed.map { it.text })
        assertEquals("00:01:01,001", SrtFormat.formatTime(61_001))
    }

    @Test
    fun parseTimeAcceptsCommonForms() {
        assertEquals(3_723_400L, SrtFormat.parseTime("01:02:03,4"))
        assertEquals(65_000L, SrtFormat.parseTime("1:05"))
        assertEquals(65_250L, SrtFormat.parseTime("01:05.25"))
        assertNull(SrtFormat.parseTime("1:75"))
        assertNull(SrtFormat.parseTime("abc"))
    }
}

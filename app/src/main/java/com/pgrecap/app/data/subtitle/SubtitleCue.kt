package com.pgrecap.app.data.subtitle

import kotlinx.serialization.Serializable

/**
 * One subtitle line. Text is stored as Unicode (not Zawgyi) Burmese.
 *
 * [voiceId] is the Burmese voice that reads this line. Null means the line has
 * not been assigned a voice yet; the editor then falls back to alternating.
 * [speaker] is the speaker number the server's transcription reported, if any.
 */
@Serializable
data class SubtitleCue(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val voiceId: String? = null,
    val speaker: Int? = null
)

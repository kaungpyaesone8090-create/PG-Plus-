package com.pgrecap.app.data.subtitle

import kotlinx.serialization.Serializable

/** One subtitle line. Text is stored as Unicode (not Zawgyi) Burmese. */
@Serializable
data class SubtitleCue(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

package com.pgrecap.app.data.youtube

/**
 * Recognises the YouTube link shapes a user might paste and pulls out the video id.
 * Pure Kotlin, so it is unit-tested without a device.
 */
object YouTubeUrl {

    private val idPattern = Regex("^[A-Za-z0-9_-]{11}$")

    private val patterns = listOf(
        // youtube.com/watch?v=ID  (with any other query parameters around it)
        Regex("""(?<![\w-])(?:youtube\.com|youtube-nocookie\.com)/watch\?(?:[^&]*&)*v=([A-Za-z0-9_-]{11})"""),
        // youtu.be/ID
        Regex("""(?<![\w-])youtu\.be/([A-Za-z0-9_-]{11})"""),
        // /shorts/ID, /embed/ID, /live/ID, /v/ID
        Regex("""(?<![\w-])(?:youtube\.com|youtube-nocookie\.com)/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})""")
    )

    /** Returns the 11-character video id, or null if this is not a YouTube video link. */
    fun videoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        if (idPattern.matches(trimmed)) return trimmed          // a bare video id
        val cleaned = trimmed
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("www.")
            .removePrefix("m.")
        for (pattern in patterns) {
            val match = pattern.find(cleaned) ?: continue
            return match.groupValues[1]
        }
        return null
    }

    fun isValid(input: String) = videoId(input) != null

    fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"
}

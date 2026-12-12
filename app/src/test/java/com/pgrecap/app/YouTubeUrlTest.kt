package com.pgrecap.app

import com.pgrecap.app.data.youtube.YouTubeUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUrlTest {

    @Test
    fun acceptsTheUsualLinkShapes() {
        val id = "aBcD1234_-x"
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "http://youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?v=$id&t=42s",
            "https://www.youtube.com/watch?app=desktop&v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?t=10",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube.com/live/$id",
            "  https://www.youtube.com/watch?v=$id  ",
            id
        ).forEach { input ->
            assertEquals("failed for: $input", id, YouTubeUrl.videoId(input))
        }
    }

    @Test
    fun rejectsLinksThatAreNotYouTubeVideos() {
        listOf(
            "",
            "   ",
            "https://example.com/watch?v=aBcD1234_-x",
            "https://www.youtube.com/@somechannel",
            "https://www.youtube.com/watch?v=tooshort",
            "not a url at all"
        ).forEach { input ->
            assertNull("should have been rejected: $input", YouTubeUrl.videoId(input))
            assertFalse(YouTubeUrl.isValid(input))
        }
    }

    @Test
    fun buildsAWatchUrl() {
        assertTrue(YouTubeUrl.watchUrl("aBcD1234_-x").endsWith("watch?v=aBcD1234_-x"))
    }
}

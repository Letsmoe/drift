package dev.letsmoe.drift.share

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareFilesTest {
    private val now = 10_000_000L

    @Test
    fun filesOlderThanTheLimitAreStale() {
        val files = listOf(
            ShareFileInfo("old.png", now - SHARE_FILE_MAX_AGE_MS - 1),
            ShareFileInfo("fresh.png", now - 1000),
        )

        assertEquals(listOf("old.png"), staleShareFileNames(files, now))
    }

    @Test
    fun aFileExactlyAtTheLimitIsKept() {
        val files = listOf(ShareFileInfo("edge.png", now - SHARE_FILE_MAX_AGE_MS))

        assertEquals(emptyList<String>(), staleShareFileNames(files, now))
    }

    @Test
    fun theLimitCanBeChosen() {
        val files = listOf(ShareFileInfo("a.png", now - 5000), ShareFileInfo("b.png", now - 500))

        assertEquals(listOf("a.png"), staleShareFileNames(files, now, maxAgeMillis = 1000))
    }
}

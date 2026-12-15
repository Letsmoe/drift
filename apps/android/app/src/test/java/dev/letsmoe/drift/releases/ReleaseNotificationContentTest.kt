package dev.letsmoe.drift.releases

import dev.letsmoe.drift.core.model.NewRelease
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotificationContentTest {
    private fun release(id: String, artistName: String, kind: String = "album") =
        NewRelease(id = id, kind = kind, title = "Title $id", artistName = artistName)

    @Test
    fun oneReleaseNamesTheArtistAndTheTitle() {
        val content = releaseNotificationContent(listOf(release("a", "Ada", kind = "single")))

        assertEquals("New single from Ada", content.title)
        assertEquals("Title a", content.text)
        assertEquals(listOf("Ada • Title a"), content.lines)
        assertEquals(0, content.moreCount)
    }

    @Test
    fun severalReleasesAreCountedAndTheArtistsNamed() {
        val content = releaseNotificationContent(listOf(release("a", "Ada"), release("b", "Bo"), release("c", "Ada")))

        assertEquals("3 new releases", content.title)
        assertEquals("From Ada and Bo", content.text)
        assertEquals(3, content.lines.size)
    }

    @Test
    fun manyArtistsAreShortened() {
        val releases = listOf(release("a", "Ada"), release("b", "Bo"), release("c", "Cy"), release("d", "Di"))

        assertEquals("Ada, Bo and 2 more", artistNamesOf(releases))
    }

    @Test
    fun theExpandedNotificationShowsFiveLinesAndCountsTheRest() {
        val releases = (1..8).map { number -> release("r$number", "Ada") }

        val content = releaseNotificationContent(releases)

        assertEquals(5, content.lines.size)
        assertEquals(3, content.moreCount)
    }
}

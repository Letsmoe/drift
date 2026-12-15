package dev.letsmoe.drift.releases

import dev.letsmoe.drift.core.model.NewRelease
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseGroupsTest {
    private val now = Instant.parse("2026-12-15T12:00:00Z")

    private fun release(
        id: String,
        firstSeenAt: String,
        seen: Boolean = false,
        kind: String = "album",
        artistName: String = "Ada",
        year: Int = 2026,
    ) = NewRelease(
        id = id,
        kind = kind,
        title = "Title $id",
        artistName = artistName,
        year = year,
        firstSeenAt = firstSeenAt,
        seen = seen,
    )

    @Test
    fun groupsByHowLongAgoDriftSawTheRelease() {
        val releases = listOf(
            release("today", "2026-12-15T08:00:00Z"),
            release("lastWeek", "2026-12-08T12:00:00Z"),
            release("twoWeeks", "2026-12-01T12:00:00Z"),
            release("old", "2026-10-20T12:00:00Z"),
        )

        val sections = groupReleases(releases, now)

        assertEquals(listOf(ReleaseGroup.ThisWeek, ReleaseGroup.ThisMonth, ReleaseGroup.Earlier), sections.map { it.group })
        assertEquals(listOf("today", "lastWeek"), sections[0].releases.map { it.id })
        assertEquals(listOf("twoWeeks"), sections[1].releases.map { it.id })
        assertEquals(listOf("old"), sections[2].releases.map { it.id })
    }

    @Test
    fun leavesOutGroupsWithNothingInThem() {
        val sections = groupReleases(listOf(release("old", "2026-10-20T12:00:00Z")), now)

        assertEquals(listOf(ReleaseGroup.Earlier), sections.map { it.group })
    }

    @Test
    fun noReleasesMakeNoSections() {
        assertEquals(emptyList<ReleaseSection>(), groupReleases(emptyList(), now))
    }

    @Test
    fun theEdgesBelongToTheNewerGroup() {
        assertEquals(ReleaseGroup.ThisWeek, groupOf(release("a", "2026-12-08T12:00:00Z"), now))
        assertEquals(ReleaseGroup.ThisMonth, groupOf(release("b", "2026-12-08T11:59:59Z"), now))
        assertEquals(ReleaseGroup.ThisMonth, groupOf(release("c", "2026-11-15T12:00:00Z"), now))
        assertEquals(ReleaseGroup.Earlier, groupOf(release("d", "2026-11-15T11:59:59Z"), now))
    }

    @Test
    fun aReleaseSeenInTheFutureCountsAsThisWeek() {
        assertEquals(ReleaseGroup.ThisWeek, groupOf(release("a", "2026-12-16T12:00:00Z"), now))
    }

    @Test
    fun subtitleNamesArtistKindAndYear() {
        assertEquals("Ada • Album • 2026", releaseSubtitle(release("a", "2026-12-15T08:00:00Z")))
        assertEquals("Ada • Single • 2025", releaseSubtitle(release("b", "2026-12-15T08:00:00Z", kind = "single", year = 2025)))
    }

    @Test
    fun subtitleLeavesOutWhatIsNotKnown() {
        assertEquals("Album", releaseSubtitle(release("a", "2026-12-15T08:00:00Z", artistName = "", year = 0)))
    }

    @Test
    fun homeRowPutsUnseenFirstAndKeepsTheOrderInsideEachPart() {
        val releases = listOf(
            release("seenNewest", "2026-12-15T08:00:00Z", seen = true),
            release("unseenA", "2026-12-14T08:00:00Z"),
            release("seenOlder", "2026-12-13T08:00:00Z", seen = true),
            release("unseenB", "2026-12-12T08:00:00Z"),
        )

        assertEquals(
            listOf("unseenA", "unseenB", "seenNewest", "seenOlder"),
            homeRowReleases(releases).map { it.id },
        )
    }

    @Test
    fun homeRowStopsAtItsLimit() {
        val releases = (1..30).map { number -> release("r$number", "2026-12-15T08:00:00Z") }

        assertEquals(HOME_ROW_LIMIT, homeRowReleases(releases).size)
    }

    @Test
    fun homeRowSitsAtTheTopOnlyWhileSomethingIsUnseen() {
        val seen = release("a", "2026-12-15T08:00:00Z", seen = true)
        val unseen = release("b", "2026-12-15T08:00:00Z")

        assertEquals(HomeRowPlacement.Lower, homeRowPlacement(listOf(seen)))
        assertEquals(HomeRowPlacement.Lower, homeRowPlacement(emptyList()))
        assertEquals(HomeRowPlacement.Top, homeRowPlacement(listOf(seen, unseen)))
    }

    @Test
    fun countsTheUnseenReleases() {
        val releases = listOf(
            release("a", "2026-12-15T08:00:00Z"),
            release("b", "2026-12-15T08:00:00Z", seen = true),
            release("c", "2026-12-15T08:00:00Z"),
        )

        assertEquals(2, unseenCountOf(releases))
    }
}

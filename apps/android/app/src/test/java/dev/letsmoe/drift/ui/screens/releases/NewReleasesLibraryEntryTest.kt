package dev.letsmoe.drift.ui.screens.releases

import org.junit.Assert.assertEquals
import org.junit.Test

class NewReleasesLibraryEntryTest {
    @Test
    fun summaryCountsWhatIsNewToTheUser() {
        assertEquals("3 new to you", newReleasesSummary(3))
    }

    @Test
    fun summaryDescribesThePageWhenNothingIsNew() {
        assertEquals("Albums and singles from artists you follow", newReleasesSummary(0))
    }
}

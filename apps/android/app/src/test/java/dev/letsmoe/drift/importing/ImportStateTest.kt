package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.model.ImportProgress
import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.core.model.ImportSummary
import dev.letsmoe.drift.core.model.YouTubeAccountInfo
import dev.letsmoe.drift.core.model.YouTubeAccountStatus
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportStateTest {
    @Test
    fun aSapisidCookieIsASession() {
        assertTrue(holdsYouTubeSession("VISITOR_INFO1_LIVE=abc; SAPISID=secret/value; PREF=x"))
    }

    @Test
    fun theThirdPartyTwinIsEnough() {
        assertTrue(holdsYouTubeSession("__Secure-3PAPISID=secret"))
    }

    @Test
    fun cookiesWithoutASessionAreNot() {
        assertFalse(holdsYouTubeSession(""))
        assertFalse(holdsYouTubeSession("VISITOR_INFO1_LIVE=abc; PREF=x"))
        assertFalse(holdsYouTubeSession("__Secure-1PAPISID=secret"))
    }

    @Test
    fun aSessionCookieNeedsAValue() {
        assertFalse(holdsYouTubeSession("SAPISID=; PREF=x"))
        assertFalse(holdsYouTubeSession("SAPISID"))
    }

    @Test
    fun aCookieNamedLikeASessionCookieIsNotOne() {
        assertFalse(holdsYouTubeSession("NOT_SAPISID=secret; X-SAPISID=secret"))
    }

    @Test
    fun anExpiredSessionNeedsASignInOnlyForTheAccountSource() {
        val message = "innertube: the YouTube Music session has expired; sign in again"

        assertTrue(ImportState(sourceKind = ImportSourceKind.YouTubeAccount, errorMessage = message).sessionExpired)
        assertFalse(ImportState(sourceKind = ImportSourceKind.Url, errorMessage = message).sessionExpired)
        assertFalse(ImportState(sourceKind = ImportSourceKind.YouTubeAccount, errorMessage = "offline").sessionExpired)
    }

    @Test
    fun theAccountSourceReadsInsteadOfMatching() {
        val progress = ImportProgress(phase = "tracks", done = 1, total = 4)

        val account = ImportState(sourceKind = ImportSourceKind.YouTubeAccount, progress = progress)
        val spotify = ImportState(sourceKind = ImportSourceKind.Export, progress = progress)

        assertEquals("Reading songs and playlists", account.phaseLabel)
        assertEquals("Matching songs", spotify.phaseLabel)
        assertEquals(0.25f, account.progressFraction, 0.001f)
    }

    @Test
    fun nothingSelectedCannotStart() {
        val summary = ImportSummary(liked = 3, albums = 0)

        assertFalse(ImportState(summary = summary).canStart)
        assertTrue(ImportState(summary = summary, includeLiked = true).canStart)
        assertFalse(ImportState(summary = summary, includeAlbums = true).canStart)
    }

    @Test
    fun signedInFollowsTheStoredStatus() {
        assertFalse(ImportState().isSignedIn)
        assertFalse(ImportState(account = YouTubeAccountStatus(signedIn = false)).isSignedIn)
        assertTrue(ImportState(account = YouTubeAccountStatus(signedIn = true)).isSignedIn)
    }

    @Test
    fun theAccountLineNamesTheHandleAndTheLastSync() {
        val unsynced = YouTubeAccountStatus(signedIn = true, account = YouTubeAccountInfo(name = "Moe", handle = "@moe"))
        val synced = unsynced.copy(lastSyncedAt = "2026-12-15T18:28:00Z")

        assertEquals("@moe · Not synced yet", describeAccount(unsynced))
        val line = describeAccount(synced, ZoneId.of("UTC"), Locale.US)
        assertTrue(line, line.startsWith("@moe · Last synced "))
        assertTrue(line, line.contains("6:28"))
    }

    @Test
    fun anUnreadableSyncTimeCountsAsNotSynced() {
        val status = YouTubeAccountStatus(signedIn = true, lastSyncedAt = "yesterday")

        assertEquals("Not synced yet", describeAccount(status))
    }
}

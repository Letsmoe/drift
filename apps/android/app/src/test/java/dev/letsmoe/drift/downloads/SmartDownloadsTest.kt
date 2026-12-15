package dev.letsmoe.drift.downloads

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.CollectionKind
import dev.letsmoe.drift.core.model.DownloadCollection
import dev.letsmoe.drift.core.model.SmartDownloadStatus
import dev.letsmoe.drift.ui.screens.settings.usageText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

private const val MEGABYTE = 1024L * 1024L

class SmartDownloadsTest {
    @Test
    fun theSliderCoversFiveHundredMegabytesToTenGigabytes() {
        assertEquals(512, SmartDownloadLimit.megabytesForSteps(SmartDownloadLimit.MIN_STEPS))
        assertEquals(10 * 1024, SmartDownloadLimit.megabytesForSteps(SmartDownloadLimit.MAX_STEPS))
    }

    @Test
    fun stepsOutsideTheSliderAreClamped() {
        assertEquals(512, SmartDownloadLimit.megabytesForSteps(0))
        assertEquals(10 * 1024, SmartDownloadLimit.megabytesForSteps(99))
    }

    @Test
    fun aLimitFromTheCoreMapsToTheClosestStep() {
        assertEquals(4, SmartDownloadLimit.stepsForBytes(2048 * MEGABYTE))
        assertEquals(1, SmartDownloadLimit.stepsForBytes(100 * MEGABYTE))
        assertEquals(20, SmartDownloadLimit.stepsForBytes(50 * 1024 * MEGABYTE))
        assertEquals(3, SmartDownloadLimit.stepsForBytes(1600 * MEGABYTE))
    }

    @Test
    fun stepsAndMegabytesRoundTrip() {
        for (steps in SmartDownloadLimit.stepRange) {
            val bytes = SmartDownloadLimit.megabytesForSteps(steps) * MEGABYTE
            assertEquals(steps, SmartDownloadLimit.stepsForBytes(bytes))
        }
    }

    @Test
    fun labelsUseGigabytesFromOneUp() {
        assertEquals("512 MB", SmartDownloadLimit.label(512))
        assertEquals("1 GB", SmartDownloadLimit.label(1024))
        assertEquals("1.5 GB", SmartDownloadLimit.label(1536))
        assertEquals("10 GB", SmartDownloadLimit.label(10 * 1024))
        assertEquals("300 MB", SmartDownloadLimit.label(300))
    }

    @Test
    fun theUsedFractionIsClampedAndZeroWithoutALimit() {
        assertEquals(0.25f, SmartDownloadStatus(limitBytes = 400, usedBytes = 100).usedFraction, 0.001f)
        assertEquals(1f, SmartDownloadStatus(limitBytes = 100, usedBytes = 300).usedFraction, 0.001f)
        assertEquals(0f, SmartDownloadStatus(limitBytes = 0, usedBytes = 300).usedFraction, 0.001f)
    }

    @Test
    fun usageTextNamesUsedSpaceLimitAndSongs() {
        val status = SmartDownloadStatus(
            enabled = true,
            limitBytes = 2048 * MEGABYTE,
            usedBytes = 512 * MEGABYTE,
            trackCount = 12,
            doneCount = 1,
        )

        assertEquals("512.0 MB of 2 GB used • 1 song", usageText(status))
    }

    @Test
    fun decodesTheCoreStatus() {
        val json = """{"enabled":true,"limitBytes":2147483648,"usedBytes":1073741824,"trackCount":40,"doneCount":31}"""

        val status = DriftJson.decodeFromString<SmartDownloadStatus>(json)

        assertEquals(true, status.enabled)
        assertEquals(0.5f, status.usedFraction, 0.001f)
        assertEquals(31, status.doneCount)
    }

    @Test
    fun decodesTheSmartCollectionKind() {
        val json = """{"kind":"smart","id":"smart","title":"Smart downloads","keep":true,"trackCount":4,"doneCount":2}"""

        val collection = DriftJson.decodeFromString<DownloadCollection>(json)

        assertEquals(CollectionKind.Smart, collection.kind)
        assertEquals("smart", collection.kind.wireName)
        assertFalse(collection.isComplete)
    }
}

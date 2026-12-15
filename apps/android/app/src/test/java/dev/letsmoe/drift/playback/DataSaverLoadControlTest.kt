package dev.letsmoe.drift.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverLoadControlTest {
    private val seconds = 1_000_000L

    @Test
    fun withoutDataSaverLoadingIsLeftToTheDefault() {
        assertTrue(mayBufferMore(bufferedDurationUs = 45 * seconds, dataSaver = false))
    }

    @Test
    fun dataSaverKeepsLoadingBelowTheLimit() {
        assertTrue(mayBufferMore(bufferedDurationUs = 14 * seconds, dataSaver = true))
    }

    @Test
    fun dataSaverStopsLoadingAtTheLimit() {
        assertFalse(mayBufferMore(bufferedDurationUs = DATA_SAVER_MAX_BUFFER_MS * 1_000, dataSaver = true))
        assertFalse(mayBufferMore(bufferedDurationUs = 40 * seconds, dataSaver = true))
    }
}

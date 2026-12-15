package dev.letsmoe.drift.playback

import androidx.media3.exoplayer.analytics.PlayerId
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

    // ExoPlayer calls the PlayerId overloads; a load control that leaves them to the legacy ones throws at player creation.
    @Test
    fun answersThePlayerIdCallsExoPlayerMakes() {
        val loadControl = DataSaverLoadControl(isDataSaver = { true })
        loadControl.getBackBufferDurationUs(PlayerId.UNSET)
        loadControl.retainBackBufferFromKeyframe(PlayerId.UNSET)
        loadControl.onPrepared(PlayerId.UNSET)
        loadControl.onStopped(PlayerId.UNSET)
        loadControl.onReleased(PlayerId.UNSET)
    }

    @Test
    fun dataSaverStopsLoadingAtTheLimit() {
        assertFalse(mayBufferMore(bufferedDurationUs = DATA_SAVER_MAX_BUFFER_MS * 1_000, dataSaver = true))
        assertFalse(mayBufferMore(bufferedDurationUs = 40 * seconds, dataSaver = true))
    }
}

package dev.letsmoe.drift.playback.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLatencyTest {
    @Test
    fun reportedLatencyLosesTheTracksOwnBuffer() {
        val hardware = estimateHardwareLatencyMillis(reportedLatencyMillis = 92.0, trackBufferMillis = 40.0, framesPerBuffer = 192, sampleRate = 48_000)
        assertEquals(52.0, hardware, 0.001)
    }

    @Test
    fun withoutAReportTheServersBufferGivesAnEstimate() {
        // 192 frames at 48 kHz are 4 ms; two and a half of them.
        val hardware = estimateHardwareLatencyMillis(null, 0.0, framesPerBuffer = 192, sampleRate = 48_000)
        assertEquals(10.0, hardware, 0.001)
    }

    @Test
    fun withoutAnythingItFallsBackToAGuess() {
        assertEquals(40.0, estimateHardwareLatencyMillis(null, 0.0, framesPerBuffer = 0, sampleRate = 0), 0.001)
    }

    @Test
    fun aReportThatIsAllBufferStaysAboveTheFloor() {
        val hardware = estimateHardwareLatencyMillis(reportedLatencyMillis = 30.0, trackBufferMillis = 80.0, framesPerBuffer = 192, sampleRate = 48_000)
        assertEquals(5.0, hardware, 0.001)
    }

    @Test
    fun bluetoothAddsWhatThePlatformDoesNotReport() {
        assertTrue(routeExtraMillis(OutputRoute.BluetoothA2dp) > routeExtraMillis(OutputRoute.BluetoothLe))
        assertEquals(0.0, routeExtraMillis(OutputRoute.Speaker), 0.0)
        assertEquals(0.0, routeExtraMillis(OutputRoute.Wired), 0.0)
    }

    @Test
    fun theUsersOffsetAddsToTheRouteAndIsLimited() {
        assertEquals(170.0 + 25.0, extraDelayMillis(OutputRoute.BluetoothA2dp, 25), 0.001)
        assertEquals(-40.0, extraDelayMillis(OutputRoute.Speaker, -40), 0.001)
        assertEquals(500.0, extraDelayMillis(OutputRoute.Speaker, 9_000), 0.001)
    }

    @Test
    fun theSliderSnapsToWholeSteps() {
        assertEquals(35, snapOffset(36.9f))
        assertEquals(-5, snapOffset(-2.6f))
        assertEquals(0, snapOffset(1.2f))
        assertEquals(500, snapOffset(730f))
    }
}

package dev.letsmoe.drift.playback.party

import android.os.Handler
import android.os.Looper
import kotlin.math.abs

private const val NANOS_PER_MILLI = 1_000_000L

// The last stretch is waited out in a loop: a Handler wakes up some milliseconds late.
private const val SPIN_NANOS = 2_500_000L

// A request that restates a pending one this closely leaves it alone, so asking every tick does not keep moving it.
private const val SAME_MOMENT_NANOS = 20_000_000L

/**
 * Runs actions at a moment on the main thread, to within about a millisecond: the player has to be
 * touched on its own thread, and a plain postDelayed lands a few milliseconds late, which is audible
 * between phones. Each [key] has at most one pending action.
 */
class PreciseScheduler(looper: Looper = Looper.getMainLooper()) {
    private val handler = Handler(looper)
    private val pending = mutableMapOf<String, Pending>()

    private class Pending(val deadlineNanos: Long, val runnable: Runnable)

    /** Runs [action] after [delayNanos]; at 0 or less it runs at once. Asking again for the same moment keeps the first. */
    fun schedule(key: String, delayNanos: Long, action: () -> Unit) {
        if (delayNanos <= 0) {
            cancel(key)
            action()
            return
        }
        val deadline = System.nanoTime() + delayNanos
        val existing = pending[key]
        if (existing != null && abs(existing.deadlineNanos - deadline) < SAME_MOMENT_NANOS) {
            return
        }
        cancel(key)
        val runnable = Runnable {
            pending.remove(key)
            waitUntil(deadline)
            action()
        }
        pending[key] = Pending(deadline, runnable)
        handler.postDelayed(runnable, (delayNanos - SPIN_NANOS).coerceAtLeast(0) / NANOS_PER_MILLI)
    }

    fun cancel(key: String) {
        val existing = pending.remove(key)
        if (existing != null) {
            handler.removeCallbacks(existing.runnable)
        }
    }

    fun cancelAll() {
        pending.keys.toList().forEach(::cancel)
    }

    private fun waitUntil(deadlineNanos: Long) {
        while (System.nanoTime() < deadlineNanos) {
            continue
        }
    }
}

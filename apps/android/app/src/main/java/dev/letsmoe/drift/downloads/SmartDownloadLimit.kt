package dev.letsmoe.drift.downloads

private const val MEGABYTES_PER_GIGABYTE = 1024
private const val BYTES_PER_MEGABYTE = 1024L * 1024L

/**
 * The storage limit of smart downloads as steps of half a gigabyte on a slider, from 512 MB to 10 GB.
 * The core stores the limit in megabytes and reports it in bytes.
 */
object SmartDownloadLimit {
    const val STEP_MEGABYTES = 512
    const val MIN_STEPS = 1
    const val MAX_STEPS = 20

    val stepRange: IntRange = MIN_STEPS..MAX_STEPS

    fun megabytesForSteps(steps: Int): Int = steps.coerceIn(MIN_STEPS, MAX_STEPS) * STEP_MEGABYTES

    /** The slider position closest to [limitBytes], which the core may hold off the slider's grid. */
    fun stepsForBytes(limitBytes: Long): Int {
        val steps = Math.round(megabytesForBytes(limitBytes).toDouble() / STEP_MEGABYTES).toInt()
        return steps.coerceIn(MIN_STEPS, MAX_STEPS)
    }

    fun megabytesForBytes(limitBytes: Long): Int = (limitBytes / BYTES_PER_MEGABYTE).toInt()

    /** "512 MB", "1 GB", "2.5 GB". */
    fun label(megabytes: Int): String {
        if (megabytes % MEGABYTES_PER_GIGABYTE == 0) {
            return "${megabytes / MEGABYTES_PER_GIGABYTE} GB"
        }
        val isHalfGigabyte = megabytes % MEGABYTES_PER_GIGABYTE == MEGABYTES_PER_GIGABYTE / 2
        if (isHalfGigabyte && megabytes > MEGABYTES_PER_GIGABYTE) {
            return "${megabytes / MEGABYTES_PER_GIGABYTE}.5 GB"
        }
        return "$megabytes MB"
    }
}

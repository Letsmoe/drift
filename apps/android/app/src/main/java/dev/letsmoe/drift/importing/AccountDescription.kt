package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.model.YouTubeAccountStatus
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

/** The line under the account name: the channel handle and when the library was last synced. */
fun describeAccount(
    status: YouTubeAccountStatus,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    val parts = mutableListOf<String>()
    if (status.account.handle.isNotEmpty()) {
        parts.add(status.account.handle)
    }
    parts.add(describeLastSync(status.lastSyncedAt, zone, locale))
    return parts.joinToString(" · ")
}

private fun describeLastSync(lastSyncedAt: String, zone: ZoneId, locale: Locale): String {
    if (lastSyncedAt.isEmpty()) {
        return "Not synced yet"
    }
    try {
        val moment = OffsetDateTime.parse(lastSyncedAt).atZoneSameInstant(zone)
        val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        return "Last synced " + formatter.format(moment)
    } catch (error: DateTimeParseException) {
        return "Not synced yet"
    }
}

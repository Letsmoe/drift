package dev.letsmoe.drift.ui.screens.settings

import dev.letsmoe.drift.core.model.DownloadLocationStatus
import dev.letsmoe.drift.core.model.DownloadPlace
import dev.letsmoe.drift.ui.formatSongCount

/** What the Music folder setting says about the folder, so nobody is surprised by Drift deleting in it. */
internal const val MUSIC_FOLDER_DESCRIPTION =
    "Saves downloads as tagged files in Music/Drift, where other music apps can play them. " +
        "Drift manages this folder: it adds files when you download and deletes them when you remove a download. " +
        "The files stay if you uninstall Drift."

/** The line under the setting while songs move, or after a move that could not finish; null otherwise. */
internal fun moveProgressText(status: DownloadLocationStatus): String? {
    if (status.moving) {
        return "Moving ${formatSongCount(status.remaining)} ${destinationPhrase(status.place)}…"
    }
    if (status.remaining > 0 && status.error.isNotEmpty()) {
        return "${formatSongCount(status.remaining)} could not be moved yet and still play from where they are."
    }
    return null
}

private fun destinationPhrase(place: DownloadPlace): String {
    if (place == DownloadPlace.Public) {
        return "to the Music folder"
    }
    return "back into Drift"
}

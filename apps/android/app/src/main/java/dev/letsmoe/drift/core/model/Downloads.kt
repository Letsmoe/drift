package dev.letsmoe.drift.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where a download is in its life; [None] means the download no longer exists. */
@Serializable
enum class DownloadState {
    @SerialName("")
    None,

    @SerialName("queued")
    Queued,

    @SerialName("downloading")
    Downloading,

    @SerialName("done")
    Done,

    @SerialName("failed")
    Failed,

    /** Reported while the whole queue is paused or blocked. */
    @SerialName("paused")
    Paused,
}

/** What a downloaded collection is made of; [wireName] is the core's collection kind. */
@Serializable
enum class CollectionKind(val wireName: String) {
    @SerialName("album")
    Album("album"),

    @SerialName("playlist")
    Playlist("playlist"),

    @SerialName("local")
    LocalPlaylist("local"),

    @SerialName("likes")
    Likes("likes"),

    /** The most played songs and new likes the core keeps offline within the storage limit. */
    @SerialName("smart")
    Smart("smart"),

    /** A smart playlist of the library; always kept, as its songs change with its rules. */
    @SerialName("smartplaylist")
    SmartPlaylist("smartplaylist"),
}

/** The id of the single [CollectionKind.Likes] collection. */
const val LIKED_COLLECTION_ID = "liked"

/** The id of the single [CollectionKind.Smart] collection. */
const val SMART_COLLECTION_ID = "smart"

/** Smart downloads at a glance: whether they are on, their limit and what the finished files take. */
@Serializable
data class SmartDownloadStatus(
    val enabled: Boolean = false,
    val limitBytes: Long = 0,
    val usedBytes: Long = 0,
    val trackCount: Int = 0,
    val doneCount: Int = 0,
) {
    /** How much of the limit is taken, from 0 to 1; 0 without a limit. */
    val usedFraction: Float
        get() {
            if (limitBytes <= 0) {
                return 0f
            }
            return (usedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)
        }
}

@Serializable
data class DownloadStatus(
    val videoId: String = "",
    val state: DownloadState = DownloadState.None,
    val bytesDone: Long = 0,
    val bytesTotal: Long = 0,
    val error: String = "",
) {
    /** Download progress from 0 to 1; 0 while the size is unknown. */
    val fraction: Float
        get() {
            if (bytesTotal <= 0) {
                return 0f
            }
            return (bytesDone.toFloat() / bytesTotal.toFloat()).coerceIn(0f, 1f)
        }
}

/** A queued, running, failed or finished download with its track, so lists render offline. */
@Serializable
data class DownloadItem(
    val track: Track,
    val kind: ItemKind = ItemKind.Song,
    val status: DownloadStatus = DownloadStatus(),
    /** True when the user downloaded the track itself, not only as part of a collection. */
    val explicit: Boolean = false,
    val sizeBytes: Long = 0,
    val downloadedAt: String = "",
)

@Serializable
data class DownloadCollection(
    val kind: CollectionKind,
    val id: String,
    val title: String = "",
    /** New tracks are downloaded and removed ones deleted as the collection changes. */
    val keep: Boolean = false,
    val trackCount: Int = 0,
    val doneCount: Int = 0,
    val failedCount: Int = 0,
    val syncedAt: String = "",
) {
    val isComplete: Boolean
        get() = trackCount > 0 && doneCount >= trackCount

    val fraction: Float
        get() {
            if (trackCount <= 0) {
                return 0f
            }
            return (doneCount.toFloat() / trackCount.toFloat()).coerceIn(0f, 1f)
        }
}

@Serializable
data class DownloadSummary(
    val queued: Int = 0,
    val downloading: Int = 0,
    val failed: Int = 0,
    val done: Int = 0,
    /** True while the user paused the queue. */
    val paused: Boolean = false,
    /** True while the app disallowed downloads, e.g. Wi-Fi only on mobile data. */
    val blocked: Boolean = false,
)

/** What the core reports when one download changes. */
@Serializable
data class DownloadUpdate(
    val status: DownloadStatus = DownloadStatus(),
    val summary: DownloadSummary = DownloadSummary(),
)

/** Where the audio of finished downloads is kept; [wireName] is the core's place. */
@Serializable
enum class DownloadPlace(val wireName: String) {
    /** The app's own folder, which no other app can reach. */
    @SerialName("private")
    Private("private"),

    /** The shared Music folder, as tagged files that other apps can play. */
    @SerialName("public")
    Public("public"),
}

/** Where downloads are kept and how far a move to another place has come. */
@Serializable
data class DownloadLocationStatus(
    val place: DownloadPlace = DownloadPlace.Private,
    /** True when the device can keep downloads in the Music folder. */
    val publicAvailable: Boolean = false,
    val moving: Boolean = false,
    /** Finished downloads that are not in [place] yet. */
    val remaining: Int = 0,
    /** The last failure of a move; empty when there was none. */
    val error: String = "",
)

/** Storage taken by finished downloads. */
@Serializable
data class StorageUsage(
    val bytes: Long = 0,
    val count: Int = 0,
)

package dev.letsmoe.drift.downloads.platform

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dev.letsmoe.drift.downloads.SharedMusicFolder
import dev.letsmoe.drift.mobile.DownloadVolume
import java.io.FileNotFoundException

private const val NOT_PENDING = 0
private const val PENDING = 1

/**
 * The shared Music folder, written through MediaStore, which needs no storage permission for the
 * files an app creates itself. A file is pending, and so invisible to other apps, until the core has
 * written it completely and publishes it. Locations are the MediaStore URIs of the files.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class MediaStoreDownloadVolume(private val resolver: ContentResolver) : DownloadVolume {
    private val collection: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    override fun create(relativePath: String, mimeType: String): String {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, SharedMusicFolder.fileNameOf(relativePath))
            put(MediaStore.MediaColumns.RELATIVE_PATH, SharedMusicFolder.folderOf(relativePath))
            put(MediaStore.MediaColumns.MIME_TYPE, SharedMusicFolder.baseMimeType(mimeType))
            put(MediaStore.MediaColumns.IS_PENDING, PENDING)
        }
        val created = resolver.insert(collection, values)
        if (created == null) {
            throw FileNotFoundException("MediaStore did not create $relativePath")
        }
        return created.toString()
    }

    /** Hands over a file descriptor that the core owns and closes. */
    override fun openFile(location: String, write: Boolean): Long {
        var mode = "r"
        if (write) {
            mode = "wt"
        }
        val descriptor = resolver.openFileDescriptor(Uri.parse(location), mode)
        if (descriptor == null) {
            throw FileNotFoundException(location)
        }
        return descriptor.detachFd().toLong()
    }

    override fun publish(location: String) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, NOT_PENDING) }
        resolver.update(Uri.parse(location), values, null, null)
    }

    override fun remove(location: String) {
        resolver.delete(Uri.parse(location), null, null)
    }
}

package dev.letsmoe.drift.share

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import dev.letsmoe.drift.core.model.Track
import java.io.File

/** Shared images stay this long: the receiving app may read the file a little after the share sheet closes. */
const val SHARE_FILE_MAX_AGE_MS = 60L * 60L * 1000L

private const val SHARE_DIRECTORY = "share"
private const val SHARE_FILE_PREFIX = "drift-card-"
private const val PNG_QUALITY = 100

/** A file in the share directory, as far as clean up cares. */
data class ShareFileInfo(val name: String, val lastModifiedMillis: Long)

/** The names of the files that are older than [maxAgeMillis] at [nowMillis]. */
fun staleShareFileNames(
    files: List<ShareFileInfo>,
    nowMillis: Long,
    maxAgeMillis: Long = SHARE_FILE_MAX_AGE_MS,
): List<String> =
    files
        .filter { file -> nowMillis - file.lastModifiedMillis > maxAgeMillis }
        .map { file -> file.name }

/** Writes card images into the cache directory and hands them to the system share sheet. */
class ShareFiles(private val context: Context) {
    private val directory: File
        get() = File(context.cacheDir, SHARE_DIRECTORY)

    /** Deletes the shared images that are no longer needed. */
    fun removeOldFiles(nowMillis: Long = System.currentTimeMillis()) {
        val files = directory.listFiles()
        if (files == null) {
            return
        }
        val infos = files.map { file -> ShareFileInfo(file.name, file.lastModified()) }
        for (name in staleShareFileNames(infos, nowMillis)) {
            File(directory, name).delete()
        }
    }

    /** Saves [image] as a PNG and returns the content URI other apps can read it from. */
    fun write(image: Bitmap, nowMillis: Long = System.currentTimeMillis()): Uri {
        removeOldFiles(nowMillis)
        directory.mkdirs()
        val file = File(directory, "$SHARE_FILE_PREFIX$nowMillis.png")
        file.outputStream().use { stream -> image.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, stream) }
        return FileProvider.getUriForFile(context, "${context.packageName}.shareprovider", file)
    }

    /** Opens the share sheet with the card image, "Title by Artist" and the link to the song. */
    fun share(imageUri: Uri, track: Track) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_TEXT, shareMessage(track))
            putExtra(Intent.EXTRA_TITLE, trackCredit(track))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, null)
        // The chooser needs the grant too, so the image preview in it can be read.
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!isActivityContext(context)) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

// Only an activity can start another one into its own task; any other context needs a new task.
private fun isActivityContext(context: Context): Boolean {
    var current = context
    while (current is ContextWrapper) {
        if (current is Activity) {
            return true
        }
        current = current.baseContext
    }
    return false
}

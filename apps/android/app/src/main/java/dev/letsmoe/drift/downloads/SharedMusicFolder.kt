package dev.letsmoe.drift.downloads

/**
 * Where Drift keeps downloads that the user chose to have in the shared Music folder. The core
 * names every file below the folder (`Artist/Album/Title.opus`), and the device puts the folder in front.
 */
object SharedMusicFolder {
    /** The folder under the device's Music directory that Drift manages. */
    const val FOLDER_NAME = "Drift"

    private const val MUSIC_DIRECTORY = "Music"

    /** The MediaStore folder of a file: "Music/Drift/Sub Focus/Portals/" for "Sub Focus/Portals/Ray Of Sun.opus". */
    fun folderOf(relativePath: String): String {
        val folders = relativePath.substringBeforeLast('/', missingDelimiterValue = "")
        if (folders.isEmpty()) {
            return "$MUSIC_DIRECTORY/$FOLDER_NAME/"
        }
        return "$MUSIC_DIRECTORY/$FOLDER_NAME/$folders/"
    }

    /** "Ray Of Sun.opus" for "Sub Focus/Portals/Ray Of Sun.opus". */
    fun fileNameOf(relativePath: String): String = relativePath.substringAfterLast('/')

    /** The base type of a MIME type with its parameters: `audio/ogg; codecs="opus"` is `audio/ogg`. */
    fun baseMimeType(mimeType: String): String = mimeType.substringBefore(';').trim()
}

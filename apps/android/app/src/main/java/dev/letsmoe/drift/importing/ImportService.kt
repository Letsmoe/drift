package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.model.ImportSourceKind

/** A page the user is pointed to while getting an export. */
data class ImportLink(val label: String, val url: String)

/**
 * A service the library can be brought over from without signing in to it. Each reads the user's
 * own export file and, where the service has public pages, a link.
 */
enum class ImportService(
    val label: String,
    val summary: String,
    /** The source kind of a picked file. */
    val fileKind: ImportSourceKind,
    /** The source kind of a pasted link; null when the service has no public pages to read. */
    val linkKind: ImportSourceKind?,
    val steps: List<String>,
    val links: List<ImportLink>,
    val fileButton: String,
    val fileNote: String,
    val linkPlaceholder: String = "",
    val linkNote: String = "",
) {
    Spotify(
        label = "Spotify",
        summary = "Liked songs, playlists, albums and podcasts",
        fileKind = ImportSourceKind.Export,
        linkKind = ImportSourceKind.Url,
        steps = listOf(
            "On spotify.com, open your account's privacy settings and request your account data.",
            "Spotify emails a zip within a few days. Choose it here.",
            "Prefer one file per playlist? Exportify makes a zip or a CSV that works too.",
        ),
        links = listOf(
            ImportLink("Request your Spotify data", "https://www.spotify.com/account/privacy/"),
            ImportLink("Open Exportify", "https://exportify.net"),
        ),
        fileButton = "Choose a data export",
        fileNote = "A Spotify data export (zip or JSON) or an Exportify file (zip or CSV).",
        linkPlaceholder = "https://open.spotify.com/playlist/…",
        linkNote = "Public links show at most 100 tracks per playlist.",
    ),
    AppleMusic(
        label = "Apple Music",
        summary = "Library, playlists, loved songs and listening history",
        fileKind = ImportSourceKind.AppleMusic,
        linkKind = null,
        steps = listOf(
            "Open privacy.apple.com and sign in with your Apple ID.",
            "Choose \"Request a copy of your data\" and tick \"Apple Media Services information\".",
            "Apple prepares it within a few days and emails you a link. Download the zip.",
            "Choose that zip here; there is no need to unpack it.",
        ),
        links = listOf(ImportLink("Open privacy.apple.com", "https://privacy.apple.com")),
        fileButton = "Choose Apple's zip",
        fileNote = "Apple's files change between exports. Drift shows what it found before it imports anything.",
    ),
    Deezer(
        label = "Deezer",
        summary = "Favourites, playlists and listening history",
        fileKind = ImportSourceKind.Deezer,
        linkKind = ImportSourceKind.DeezerUrl,
        steps = listOf(
            "On deezer.com in a browser, open your account settings and request your personal data.",
            "Confirm with the code Deezer emails you.",
            "A second email links to a spreadsheet named deezer-data_….xlsx. Download it and choose it here.",
        ),
        links = listOf(
            ImportLink(
                "How to request your Deezer data",
                "https://support.deezer.com/hc/en-gb/articles/17652312506653-How-to-Request-your-data",
            ),
        ),
        fileButton = "Choose the spreadsheet",
        fileNote = "The .xlsx file as Deezer sent it. Saving it again in a spreadsheet app can change its layout.",
        linkPlaceholder = "https://www.deezer.com/playlist/…",
        linkNote = "A public playlist or album link needs no export.",
    ),
    LastFm(
        label = "Last.fm",
        summary = "Scrobbles as listening history",
        fileKind = ImportSourceKind.LastFm,
        linkKind = null,
        steps = listOf(
            "In your Last.fm privacy settings, turn off \"Hide recent listening information\".",
            "Open lastfm.ghan.nl/export, enter your username, choose Scrobbles and CSV, and start the export.",
            "Save the CSV and choose it here. Large histories take a few minutes to export.",
        ),
        links = listOf(
            ImportLink("Open Last.fm privacy settings", "https://www.last.fm/settings/privacy"),
            ImportLink("Open the scrobble exporter", "https://lastfm.ghan.nl/export"),
        ),
        fileButton = "Choose the CSV",
        fileNote = "Scrobbles become plays with their original times, so recommendations and your recap learn from them.",
    ),
    ;

    companion object {
        /** The service a source kind belongs to; the Spotify sources are the default, e.g. for an account import. */
        fun of(kind: ImportSourceKind): ImportService =
            when (kind) {
                ImportSourceKind.AppleMusic -> AppleMusic
                ImportSourceKind.Deezer, ImportSourceKind.DeezerUrl -> Deezer
                ImportSourceKind.LastFm -> LastFm
                ImportSourceKind.Export, ImportSourceKind.Url, ImportSourceKind.YouTubeAccount -> Spotify
            }
    }
}

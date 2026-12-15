package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.letsmoe.drift.importing.ImportService
import dev.letsmoe.drift.importing.ImportState

/** Where a library comes from; each has its own colours and glyph on the import screens. */
enum class ImportProvider(val label: String) {
    YouTubeMusic("YouTube Music"),
    Spotify("Spotify"),
    AppleMusic("Apple Music"),
    Deezer("Deezer"),
    LastFm("Last.fm"),
}

/**
 * [bright] is for rings and highlights on the dark page, [deep] carries white text, and the glyph
 * tile runs from [tileTop] to [deep] so a white glyph stays readable on both ends.
 */
@Immutable
data class ImportBrand(val bright: Color, val deep: Color) {
    val tileTop: Color
        get() = lerp(bright, deep, TILE_TOP_MIX)
}

private const val TILE_TOP_MIX = 0.45f

fun brandOf(provider: ImportProvider): ImportBrand =
    when (provider) {
        ImportProvider.YouTubeMusic -> ImportBrand(bright = Color(0xFFFF5A4F), deep = Color(0xFFB3261E))
        ImportProvider.Spotify -> ImportBrand(bright = Color(0xFF3FE07A), deep = Color(0xFF0E6B34))
        ImportProvider.AppleMusic -> ImportBrand(bright = Color(0xFFFF6B88), deep = Color(0xFFC2183B))
        ImportProvider.Deezer -> ImportBrand(bright = Color(0xFFB57BFF), deep = Color(0xFF6D28D9))
        ImportProvider.LastFm -> ImportBrand(bright = Color(0xFFF2564F), deep = Color(0xFF9F0F0B))
    }

fun providerOf(service: ImportService): ImportProvider =
    when (service) {
        ImportService.Spotify -> ImportProvider.Spotify
        ImportService.AppleMusic -> ImportProvider.AppleMusic
        ImportService.Deezer -> ImportProvider.Deezer
        ImportService.LastFm -> ImportProvider.LastFm
    }

/** The provider the running or finished import reads from; an account import reads YouTube Music. */
fun providerOf(state: ImportState): ImportProvider {
    if (state.isAccountSource) {
        return ImportProvider.YouTubeMusic
    }
    return providerOf(ImportService.of(state.sourceKind))
}

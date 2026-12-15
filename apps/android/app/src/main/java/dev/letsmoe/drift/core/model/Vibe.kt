package dev.letsmoe.drift.core.model

import kotlinx.serialization.Serializable

/**
 * What a phrase such as "rainy sunday" stands for, as the core reads it: the mix's [name], the
 * colour [themes] the app paints it with, and the words it [known]. A phrase with no known word is
 * only a search.
 */
@Serializable
data class Vibe(
    val phrase: String = "",
    val name: String = "",
    val themes: List<String> = emptyList(),
    val steering: Steering = Steering(),
    val decade: Int = 0,
    val known: List<String> = emptyList(),
    val terms: List<String> = emptyList(),
)

/** A vibe and the songs built for it, about 40. */
@Serializable
data class VibeMix(
    val vibe: Vibe = Vibe(),
    val tracks: List<Track> = emptyList(),
)

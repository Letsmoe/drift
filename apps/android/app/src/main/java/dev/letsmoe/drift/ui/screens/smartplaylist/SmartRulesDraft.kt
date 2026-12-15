package dev.letsmoe.drift.ui.screens.smartplaylist

import dev.letsmoe.drift.core.model.DEFAULT_SMART_LIMIT
import dev.letsmoe.drift.core.model.MAXIMUM_SMART_LIMIT
import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.SmartSort
import dev.letsmoe.drift.core.model.SmartTarget

private const val DEFAULT_IDLE_DAYS = 30
private const val DEFAULT_REPEAT_COUNT = 5
private const val DEFAULT_REPEAT_DAYS = 14
private const val DEFAULT_RECENT_DAYS = 7
private const val DEFAULT_ADDED_DAYS = 14
private const val DEFAULT_RARE_COUNT = 10
private const val DEFAULT_RARE_DAYS = 90
private const val DEFAULT_SHORT_SECONDS = 180
private const val DEFAULT_LONG_SECONDS = 300

/** The inputs a condition kind asks the user for. */
enum class ConditionField {
    /** The kind says it all. */
    None,

    /** A number of days. */
    Days,

    /** A number of plays and a window of days, where 0 days means ever. */
    CountWithinDays,

    /** An artist or album name. */
    Name,

    /** A length in minutes. */
    Minutes,

    /** One of the user's local playlists. */
    Playlist,
}

fun fieldOf(kind: SmartConditionKind): ConditionField =
    when (kind) {
        SmartConditionKind.Liked -> ConditionField.None
        SmartConditionKind.NotPlayedForDays,
        SmartConditionKind.PlayedInLastDays,
        SmartConditionKind.AddedInLastDays,
        -> ConditionField.Days
        SmartConditionKind.PlayedAtLeast, SmartConditionKind.ArtistPlayedUnder -> ConditionField.CountWithinDays
        SmartConditionKind.ArtistIs, SmartConditionKind.ArtistIsNot, SmartConditionKind.AlbumIs -> ConditionField.Name
        SmartConditionKind.DurationUnder, SmartConditionKind.DurationOver -> ConditionField.Minutes
        SmartConditionKind.InPlaylist, SmartConditionKind.NotInPlaylist -> ConditionField.Playlist
    }

/** A new condition of [kind] with values that make sense to start from; [firstPlaylist] fills playlist conditions. */
fun defaultCondition(kind: SmartConditionKind, firstPlaylist: SmartTarget? = null): SmartCondition =
    when (kind) {
        SmartConditionKind.Liked -> SmartCondition(kind)
        SmartConditionKind.NotPlayedForDays -> SmartCondition(kind, days = DEFAULT_IDLE_DAYS)
        SmartConditionKind.PlayedAtLeast ->
            SmartCondition(kind, count = DEFAULT_REPEAT_COUNT, days = DEFAULT_REPEAT_DAYS)
        SmartConditionKind.PlayedInLastDays -> SmartCondition(kind, days = DEFAULT_RECENT_DAYS)
        SmartConditionKind.AddedInLastDays -> SmartCondition(kind, days = DEFAULT_ADDED_DAYS)
        SmartConditionKind.ArtistIs, SmartConditionKind.ArtistIsNot, SmartConditionKind.AlbumIs ->
            SmartCondition(kind, target = SmartTarget())
        SmartConditionKind.ArtistPlayedUnder ->
            SmartCondition(kind, count = DEFAULT_RARE_COUNT, days = DEFAULT_RARE_DAYS)
        SmartConditionKind.DurationUnder -> SmartCondition(kind, seconds = DEFAULT_SHORT_SECONDS)
        SmartConditionKind.DurationOver -> SmartCondition(kind, seconds = DEFAULT_LONG_SECONDS)
        SmartConditionKind.InPlaylist, SmartConditionKind.NotInPlaylist -> SmartCondition(kind, target = firstPlaylist)
    }

/** Whether the core accepts the condition; an unfinished row keeps the draft from being saved or counted. */
fun isComplete(condition: SmartCondition): Boolean =
    when (fieldOf(condition.kind)) {
        ConditionField.None -> true
        ConditionField.Days -> condition.days >= 1
        ConditionField.CountWithinDays -> condition.count >= 1 && condition.days >= 0
        ConditionField.Name -> condition.target?.name.orEmpty().isNotBlank() || condition.target?.id.orEmpty().isNotEmpty()
        ConditionField.Minutes -> condition.seconds >= 1
        ConditionField.Playlist -> condition.target?.id.orEmpty().isNotEmpty()
    }

/** A condition row of the editor; [key] stays the same while the row is edited, so the list can animate it. */
data class DraftCondition(val key: Long, val condition: SmartCondition)

/** The smart playlist as the editor holds it while the user changes it. */
data class SmartRulesDraft(
    val name: String = "",
    val match: SmartMatch = SmartMatch.All,
    val conditions: List<DraftCondition> = emptyList(),
    val sort: SmartSort = SmartSort.MostPlayed,
    val limit: Int = DEFAULT_SMART_LIMIT,
    private val nextKey: Long = 0,
) {
    /** True when the playlist has a name and every condition is finished. */
    val isReady: Boolean
        get() = name.isNotBlank() && hasOnlyCompleteConditions

    /** True when every condition is finished, which is what counting the matches needs. */
    val hasOnlyCompleteConditions: Boolean
        get() = conditions.all { row -> isComplete(row.condition) }

    fun toRules(): SmartRules =
        SmartRules(
            match = match,
            conditions = conditions.map { row -> row.condition },
            sort = sort,
            limit = limit.coerceIn(1, MAXIMUM_SMART_LIMIT),
        )

    fun withAddedCondition(condition: SmartCondition): SmartRulesDraft =
        copy(conditions = conditions + DraftCondition(nextKey, condition), nextKey = nextKey + 1)

    fun withoutCondition(key: Long): SmartRulesDraft =
        copy(conditions = conditions.filter { row -> row.key != key })

    fun withCondition(key: Long, condition: SmartCondition): SmartRulesDraft =
        copy(conditions = conditions.map { row -> replaceIfKey(row, key, condition) })

    private fun replaceIfKey(row: DraftCondition, key: Long, condition: SmartCondition): DraftCondition {
        if (row.key == key) {
            return row.copy(condition = condition)
        }
        return row
    }

    companion object {
        fun from(name: String, rules: SmartRules): SmartRulesDraft =
            SmartRulesDraft(
                name = name,
                match = rules.match,
                conditions = rules.conditions.mapIndexed { index, condition -> DraftCondition(index.toLong(), condition) },
                sort = rules.sort,
                limit = rules.limit,
                nextKey = rules.conditions.size.toLong(),
            )
    }
}

package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Daypart
import dev.letsmoe.drift.core.model.Reason
import dev.letsmoe.drift.core.model.RecommendedRow
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DaypartReasonTest {
    @Test
    fun everyDaypartTheCoreNamesIsRecognised() {
        val names = listOf("morning", "day", "evening", "night")
        val dayparts = names.map { name -> Reason(kind = "daypart", entityId = name).daypart }
        assertEquals(listOf(Daypart.Morning, Daypart.Day, Daypart.Evening, Daypart.Night), dayparts)
    }

    @Test
    fun otherReasonsHaveNoDaypart() {
        assertNull(Reason(kind = "related", entityId = "evening").daypart)
        assertNull(Reason(kind = "daypart", entityId = "dawn").daypart)
    }

    @Test
    fun aRowFromTheCoreCarriesItsDaypart() {
        val encoded = """{"key":"daypart:night","title":"Your night mix",""" +
            """"reason":{"kind":"daypart","entityId":"night","entityName":"night","text":"Your night mix"},"items":[]}"""
        val row = DriftJson.decodeFromString<RecommendedRow>(encoded)
        assertEquals("Your night mix", row.title)
        assertEquals(Daypart.Night, row.reason.daypart)
    }
}

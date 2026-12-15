package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Reason
import dev.letsmoe.drift.core.model.RecommendedRow
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepCutsReasonTest {
    @Test
    fun onlyTheDeepCutsKindIsADeepCutsReason() {
        assertTrue(Reason(kind = "deepcuts", entityId = "UC1").isDeepCuts)
        assertFalse(Reason(kind = "artist", entityId = "UC1").isDeepCuts)
        assertFalse(Reason(kind = "daypart", entityId = "night").isDeepCuts)
    }

    @Test
    fun aDeepCutsRowFromTheCoreHasNoDaypart() {
        val encoded = """{"key":"deepcuts:UC1","title":"Deep cuts from Radiohead",""" +
            """"reason":{"kind":"deepcuts","entityId":"UC1","entityName":"Radiohead","text":"Deep cuts from Radiohead"},"items":[]}"""
        val row = DriftJson.decodeFromString<RecommendedRow>(encoded)
        assertEquals("Deep cuts from Radiohead", row.title)
        assertTrue(row.reason.isDeepCuts)
        assertNull(row.reason.daypart)
    }
}

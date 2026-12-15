package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Feedback
import dev.letsmoe.drift.core.model.RecommendedItem
import dev.letsmoe.drift.core.model.TrackFeedback
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedbackModelTest {
    @Test
    fun decodesTheStoredVerdictsOfTheCore() {
        val json = """{"vid1":{"kind":"less","count":2,"updatedAt":"2026-12-01T10:00:00.000Z"},"vid2":{"kind":"more","count":1}}"""

        val feedback = DriftJson.decodeFromString<Map<String, TrackFeedback>>(json)

        assertEquals(Feedback.Less, feedback.getValue("vid1").verdict)
        assertEquals(2, feedback.getValue("vid1").count)
        assertEquals(Feedback.More, feedback.getValue("vid2").verdict)
    }

    @Test
    fun anUnknownKindIsNoVerdict() {
        assertEquals(Feedback.None, TrackFeedback(kind = "sideways").verdict)
    }

    @Test
    fun theCoreWireNamesMatchTheGoAdapter() {
        assertEquals(listOf("more", "less", "none"), Feedback.entries.map { feedback -> feedback.wireName })
    }

    @Test
    fun aRecommendedItemCarriesItsReasonText() {
        val json = """{"track":{"videoId":"v","title":"T"},"source":"related:radio",
            "reason":{"kind":"related","entityId":"seed","entityName":"Seed","text":"Because you listened to Seed"},"score":1.2}"""

        val item = DriftJson.decodeFromString<RecommendedItem>(json)

        assertEquals("Because you listened to Seed", item.reason.text)
    }
}

package dev.letsmoe.drift.hole

import dev.letsmoe.drift.core.model.Hole
import dev.letsmoe.drift.core.model.HoleStep
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HoleModelTest {
    private fun artist(id: String) = Item(kind = ItemKind.Artist, id = id, title = "Artist $id")

    private fun step(id: String, vararg videoIds: String, candidates: List<String> = listOf(id), chosen: Int = 0) =
        HoleStep(
            artist = artist(id),
            tracks = videoIds.map { videoId -> Track(videoId = videoId) },
            candidates = candidates.map { candidateId -> artist(candidateId) },
            chosen = chosen,
        )

    private fun hole(stepCount: Int, id: String = "h", ended: Boolean = false) =
        Hole(id = id, steps = (0 until stepCount).map { index -> step("a$index", "v$index") }, ended = ended)

    @Test
    fun branchChoicesAreTheCandidatesNotTaken() {
        val choices = branchChoices(step("b", "v", candidates = listOf("x", "b", "y"), chosen = 1))

        assertEquals(listOf(0, 2), choices.map { choice -> choice.candidateIndex })
        assertEquals(listOf("x", "y"), choices.map { choice -> choice.artist.id })
    }

    @Test
    fun theSeedStepOffersNoBranches() {
        assertTrue(branchChoices(step("seed", "v")).isEmpty())
    }

    @Test
    fun stepIndexOfFindsTheStepWithTheSong() {
        val chain = Hole(id = "h", steps = listOf(step("a", "1", "2"), step("b", "3", "4")))

        assertEquals(1, stepIndexOf(chain, "4"))
        assertEquals(-1, stepIndexOf(chain, "missing"))
        assertEquals(-1, stepIndexOf(chain, null))
    }

    @Test
    fun tappingThePlayingSongOfThisHolePausesInsteadOfRestarting() {
        val chain = hole(2, id = "artist-1")

        assertTrue(togglesInsteadOfPlaying(chain, "hole:artist-1", "v1", "v1", hasChangedSincePlay = false))
    }

    @Test
    fun tappingAnotherSongStartsIt() {
        val chain = hole(2, id = "artist-1")

        assertFalse(togglesInsteadOfPlaying(chain, "hole:artist-1", "v0", "v1", hasChangedSincePlay = false))
    }

    @Test
    fun aChangedChainOrAnotherQueueAlwaysStartsTheTappedSong() {
        val chain = hole(2, id = "artist-1")

        assertFalse(togglesInsteadOfPlaying(chain, "hole:artist-1", "v1", "v1", hasChangedSincePlay = true))
        assertFalse(togglesInsteadOfPlaying(chain, "album:x", "v1", "v1", hasChangedSincePlay = false))
    }

    @Test
    fun aQueueBelongsToTheHoleItsContextNames() {
        val chain = hole(2, id = "artist-1")

        assertTrue(isHoleQueue("hole:artist-1", chain))
        assertFalse(isHoleQueue("hole:other", chain))
        assertFalse(isHoleQueue("album:x", chain))
        assertFalse(isHoleQueue("hole:", hole(1, id = "")))
    }

    @Test
    fun theChainGrowsOnlyNearItsEndAndWhenIdle() {
        val chain = hole(6)

        assertTrue(shouldExtend(lastVisibleStep = 3, hole = chain, isBusy = false))
        assertFalse(shouldExtend(lastVisibleStep = 1, hole = chain, isBusy = false))
        assertFalse(shouldExtend(lastVisibleStep = 5, hole = chain, isBusy = true))
        assertFalse(shouldExtend(lastVisibleStep = 5, hole = hole(6, ended = true), isBusy = false))
    }

    @Test
    fun onlyALongerVersionOfTheSameHoleIsAdopted() {
        val local = hole(5)
        val longer = hole(7)

        assertSame(longer, adoptRemote(local, longer))
        assertSame(local, adoptRemote(local, hole(5)))
        assertSame(local, adoptRemote(local, hole(3)))
        assertSame(local, adoptRemote(local, hole(9, id = "other")))
        assertSame(local, adoptRemote(local, null))
    }

    @Test
    fun newNodesAppearOneAfterAnotherWithACap() {
        assertEquals(0, revealDelayMillis(stepIndex = 5, firstNewStep = 5))
        assertEquals(REVEAL_STAGGER, revealDelayMillis(stepIndex = 6, firstNewStep = 5))
        assertEquals(0, revealDelayMillis(stepIndex = 2, firstNewStep = 5))
        assertEquals(900, revealDelayMillis(stepIndex = 40, firstNewStep = 5))
    }

    @Test
    fun theLineAboveANodeIsLitOnceItWasReached() {
        assertTrue(isLinePassed(stepIndex = 2, currentStep = 2))
        assertTrue(isLinePassed(stepIndex = 1, currentStep = 2))
        assertFalse(isLinePassed(stepIndex = 3, currentStep = 2))
        assertFalse(isLinePassed(stepIndex = 0, currentStep = -1))
    }

    @Test
    fun firstUnrevealedStepSkipsNodesThatAlreadyGrewIn() {
        val chain = hole(4)
        val revealed = setOf(stepKey(0, chain.steps[0]), stepKey(1, chain.steps[1]))

        assertEquals(2, firstUnrevealedStep(chain, revealed))
        assertEquals(4, firstUnrevealedStep(chain, chain.steps.indices.map { index -> stepKey(index, chain.steps[index]) }.toSet()))
    }

    @Test
    fun aSwappedArtistIsANewNode() {
        assertFalse(stepKey(2, step("a", "v")) == stepKey(2, step("b", "v")))
    }

    @Test
    fun theLineDrawsItselfFromTheTopThroughThePhoto() {
        val half = railSegments(height = 200f, centerY = 40f, isFirst = false, hasLineBelow = true, progress = 0.08f)
        assertEquals(0f, half.upperStart, 0f)
        assertEquals(16f, half.upperEnd, 0.001f)
        assertEquals(40f, half.lowerEnd, 0.001f)

        val complete = railSegments(height = 200f, centerY = 40f, isFirst = false, hasLineBelow = true, progress = 1f)
        assertEquals(40f, complete.upperEnd, 0.001f)
        assertEquals(200f, complete.lowerEnd, 0.001f)
    }

    @Test
    fun theFirstNodeStartsAtItsPhotoAndTheLastStopsThere() {
        val first = railSegments(height = 200f, centerY = 40f, isFirst = true, hasLineBelow = true, progress = 1f)
        assertEquals(first.upperStart, first.upperEnd, 0f)
        assertEquals(200f, first.lowerEnd, 0.001f)

        val last = railSegments(height = 200f, centerY = 40f, isFirst = false, hasLineBelow = false, progress = 1f)
        assertEquals(40f, last.upperEnd, 0.001f)
        assertEquals(last.lowerStart, last.lowerEnd, 0f)
    }

    private companion object {
        const val REVEAL_STAGGER = 220
    }
}

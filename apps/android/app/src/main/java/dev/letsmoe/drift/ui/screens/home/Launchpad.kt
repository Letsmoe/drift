package dev.letsmoe.drift.ui.screens.home

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.letsmoe.drift.home.CoachMark
import dev.letsmoe.drift.home.HomeMood
import dev.letsmoe.drift.home.LaunchCard
import dev.letsmoe.drift.home.LaunchFacts
import dev.letsmoe.drift.home.daypartOf
import dev.letsmoe.drift.home.homeMoods
import dev.letsmoe.drift.home.launchCards
import dev.letsmoe.drift.jam.JamController
import dev.letsmoe.drift.jam.hasEnded
import dev.letsmoe.drift.jam.isActive
import dev.letsmoe.drift.jam.isHosting
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.navigation.openEraRadio
import dev.letsmoe.drift.ui.navigation.openJam
import dev.letsmoe.drift.ui.navigation.openRabbitHole
import dev.letsmoe.drift.ui.navigation.openRecap
import dev.letsmoe.drift.ui.navigation.openVibe
import java.time.LocalDate
import java.time.LocalTime

private const val LAUNCHPAD_KEY = "launchpad"
private val SteerHintTop = 52.dp

/** What the mood chips and the "Start something" cards on Home show and do. */
class Launchpad(
    val moods: List<HomeMood>,
    val cards: List<LaunchCard>,
    val coachMark: ActiveCoachMark,
    val isMoodPromptOpen: Boolean,
    val openMoodPrompt: () -> Unit,
    val closeMoodPrompt: () -> Unit,
    private val navController: NavController,
    private val jamController: JamController,
) {
    fun openMood(mood: HomeMood) {
        navController.openVibe(mood.phrase)
    }

    fun openVibe(phrase: String) {
        navController.openVibe(phrase)
    }

    fun openCard(card: LaunchCard) {
        when (card) {
            is LaunchCard.RabbitHole -> navController.openRabbitHole(card.artist.id)
            LaunchCard.EraRadio -> navController.openEraRadio()
            LaunchCard.StartJam, is LaunchCard.ActiveJam -> navController.openJam()
            is LaunchCard.JoinJam -> joinNearby(card)
            is LaunchCard.Recap -> navController.openRecap()
        }
    }

    private fun joinNearby(card: LaunchCard.JoinJam) {
        jamController.joinNearby(card.nearby.id)
        navController.openJam()
    }
}

@Composable
fun rememberLaunchpad(viewModel: HomeViewModel, listState: LazyListState): Launchpad {
    val container = LocalAppContainer.current
    val navController = LocalNavController.current
    val listening by viewModel.listening.collectAsStateWithLifecycle()
    val jamState by container.jamController.state.collectAsStateWithLifecycle()
    var isMoodPromptOpen by remember { mutableStateOf(false) }
    val moods = remember { homeMoods(daypartOf(LocalTime.now())) }
    val cards = remember(listening, jamState) {
        launchCards(
            LaunchFacts(
                topArtist = listening.topArtist,
                hasListened = listening.hasListened,
                weekListeningSeconds = listening.weekListeningSeconds,
                nearbyJam = jamState.nearby.firstOrNull(),
                isInJam = jamState.isActive && !jamState.hasEnded,
                isHostingJam = jamState.isHosting,
                today = LocalDate.now(),
            ),
        )
    }
    val isLaunchpadVisible by remember {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { item -> item.key == LAUNCHPAD_KEY } }
    }
    val canHintJam = isLaunchpadVisible && cards.any { card -> card == LaunchCard.StartJam }
    val coachMark = rememberActiveCoachMark(availableHints(canHintJam))
    return Launchpad(
        moods = moods,
        cards = cards,
        coachMark = coachMark,
        isMoodPromptOpen = isMoodPromptOpen,
        openMoodPrompt = { isMoodPromptOpen = true },
        closeMoodPrompt = { isMoodPromptOpen = false },
        navController = navController,
        jamController = container.jamController,
    )
}

private fun availableHints(canHintJam: Boolean): Set<CoachMark> {
    val hints = mutableSetOf(CoachMark.Steer, CoachMark.Discover)
    if (canHintJam) {
        hints.add(CoachMark.Jam)
    }
    return hints
}

/** The mood chips, and the cards under them when there is anything to start. */
fun LazyListScope.launchpadItems(launchpad: Launchpad) {
    item(key = "moods") {
        MoodChipsRow(
            moods = launchpad.moods,
            onMood = launchpad::openMood,
            onDescribeMood = launchpad.openMoodPrompt,
            modifier = Modifier.animateItem(),
        )
    }
    if (launchpad.cards.isEmpty()) {
        return
    }
    item(key = LAUNCHPAD_KEY) {
        LaunchCardRow(
            cards = launchpad.cards,
            onCard = launchpad::openCard,
            modifier = Modifier.animateItem(),
            belowCards = {
                CoachMarkHint(
                    text = CoachMark.Jam.text,
                    isVisible = launchpad.coachMark.mark == CoachMark.Jam,
                    onDismiss = launchpad.coachMark.dismiss,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    origin = TransformOrigin(0.2f, 0f),
                )
            },
        )
    }
}

/** The hints that float over Home: the one for Steer under the top bar, the one for Discover above the tab bar. */
@Composable
fun BoxScope.HomeCoachMarks(launchpad: Launchpad) {
    val coachMark = launchpad.coachMark
    Box(modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = SteerHintTop, end = 12.dp)) {
        CoachMarkHint(
            text = CoachMark.Steer.text,
            isVisible = coachMark.mark == CoachMark.Steer,
            onDismiss = coachMark.dismiss,
            origin = TransformOrigin(0.9f, 0f),
        )
    }
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 16.dp)
            .padding(bottom = LocalBottomOverlayPadding.current + 8.dp),
    ) {
        CoachMarkHint(
            text = CoachMark.Discover.text,
            isVisible = coachMark.mark == CoachMark.Discover,
            onDismiss = coachMark.dismiss,
            origin = TransformOrigin(0.4f, 1f),
        )
    }
}

/** The sheet that asks for a mood in words, while it is open. */
@Composable
fun MoodPromptHost(launchpad: Launchpad) {
    if (!launchpad.isMoodPromptOpen) {
        return
    }
    MoodPromptSheet(onDismiss = launchpad.closeMoodPrompt, onSubmit = launchpad::openVibe)
}

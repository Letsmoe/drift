package dev.letsmoe.drift.ui.screens.hole

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.navigation.openRabbitHole
import dev.letsmoe.drift.ui.theme.DriftTheme

/** A pill that opens the rabbit hole starting at [artistId]. */
@Composable
fun RabbitHoleButton(artistId: String, modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .pressScaleClickable(onClick = { navController.openRabbitHole(artistId) })
            .background(DriftTheme.colors.surfaceRaised)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = DriftIcons.Rabbit.outline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(text = "Rabbit hole", style = MaterialTheme.typography.labelLarge)
    }
}

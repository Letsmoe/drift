package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.letsmoe.drift.importing.ImportService
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.components.pressScaleClickable
import dev.letsmoe.drift.ui.icons.DriftIcons
import dev.letsmoe.drift.ui.theme.DriftTheme

private val SizeSpring = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val FloatSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private const val OPEN_CHEVRON_DEGREES = 180f
private const val CARD_TINT_ALPHA = 0.4f
private const val TIMELINE_ALPHA = 0.5f

private const val SERVICES_HINT =
    "Bring a library over from another service. Everything is matched to YouTube Music; " +
        "no account of theirs is needed, only the file they give you."

/** The services the library can be brought over from, each a card that opens to its instructions. */
@Composable
internal fun OtherServicesSection(state: ImportState, actions: SourceActions, modifier: Modifier = Modifier) {
    var openServiceName by rememberSaveable { mutableStateOf(serviceToOpen(state)) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Other services")
        BodyText(SERVICES_HINT)
        ImportService.entries.forEach { service ->
            ServiceCard(
                service = service,
                state = state,
                isOpen = openServiceName == service.name,
                onToggle = { openServiceName = toggled(openServiceName, service) },
                actions = actions,
            )
        }
    }
}

/** A failed preview reopens the card it came from, so its error is seen next to what to retry. */
private fun serviceToOpen(state: ImportState): String? {
    if (state.errorMessage.isEmpty() || state.isAccountSource) {
        return null
    }
    return ImportService.of(state.sourceKind).name
}

private fun toggled(openServiceName: String?, service: ImportService): String? {
    if (openServiceName == service.name) {
        return null
    }
    return service.name
}

@Composable
private fun ServiceCard(
    service: ImportService,
    state: ImportState,
    isOpen: Boolean,
    onToggle: () -> Unit,
    actions: SourceActions,
) {
    val brand = brandOf(providerOf(service))
    val tint = Brush.horizontalGradient(listOf(brand.deep.copy(alpha = CARD_TINT_ALPHA), DriftTheme.colors.surfaceRaised))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DriftTheme.colors.surfaceRaised)
            .background(tint)
            .animateContentSize(SizeSpring),
    ) {
        ServiceHeader(service = service, isOpen = isOpen, onToggle = onToggle)
        AnimatedVisibility(
            visible = isOpen,
            enter = expandVertically(SizeSpring) + fadeIn(FloatSpring),
            exit = shrinkVertically(SizeSpring) + fadeOut(FloatSpring),
        ) {
            ServiceDetails(service = service, errorMessage = errorFor(service, state), actions = actions)
        }
    }
}

private fun errorFor(service: ImportService, state: ImportState): String {
    if (state.isAccountSource || ImportService.of(state.sourceKind) != service) {
        return ""
    }
    return state.errorMessage
}

@Composable
private fun ServiceHeader(service: ImportService, isOpen: Boolean, onToggle: () -> Unit) {
    var chevronDegrees = 0f
    if (isOpen) {
        chevronDegrees = OPEN_CHEVRON_DEGREES
    }
    val rotation by animateFloatAsState(chevronDegrees, FloatSpring, label = "serviceChevron")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProviderTile(provider = providerOf(service), size = 44.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(service.label, style = MaterialTheme.typography.bodyLarge)
            DimText(service.summary)
        }
        Icon(
            DriftIcons.ChevronDown.outline,
            contentDescription = null,
            modifier = Modifier.size(20.dp).rotate(rotation),
        )
    }
}

@Composable
private fun ServiceDetails(service: ImportService, errorMessage: String, actions: SourceActions) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("How to get your export", style = MaterialTheme.typography.titleSmall)
        StepTimeline(service)
        ServiceLinks(service)
        if (service.linkKind != null) {
            LinkField(service = service, onPreviewLink = actions.onPreviewLink)
        }
        SpringButton(onClick = { actions.onChooseFile(service) }, modifier = Modifier.fillMaxWidth()) {
            Text(service.fileButton)
        }
        DimText(service.fileNote)
        ErrorText(errorMessage)
    }
}

/** The steps as a vertical timeline: a numbered dot in the service's colour, joined to the next by a line. */
@Composable
private fun StepTimeline(service: ImportService) {
    val brand = brandOf(providerOf(service))
    Column {
        service.steps.forEachIndexed { index, step ->
            StepRow(
                number = index + 1,
                text = step,
                isLast = index == service.steps.lastIndex,
                brand = brand,
            )
        }
    }
}

@Composable
private fun StepRow(number: Int, text: String, isLast: Boolean, brand: ImportBrand) {
    Row(modifier = Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape).background(brand.deep),
                contentAlignment = Alignment.Center,
            ) {
                Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
            if (!isLast) {
                Box(modifier = Modifier.width(2.dp).weight(1f).background(brand.deep.copy(alpha = TIMELINE_ALPHA)))
            }
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = DriftTheme.colors.textMuted,
            modifier = Modifier.padding(bottom = 14.dp).weight(1f),
        )
    }
}

@Composable
private fun ServiceLinks(service: ImportService) {
    val uriHandler = LocalUriHandler.current
    Column {
        service.links.forEach { link ->
            SpringTextButton(onClick = { uriHandler.openUri(link.url) }) { Text(link.label) }
        }
    }
}

@Composable
private fun LinkField(service: ImportService, onPreviewLink: (ImportService, String) -> Unit) {
    var link by rememberSaveable(service.name) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            singleLine = true,
            label = { Text("Playlist or album link") },
            placeholder = { Text(service.linkPlaceholder) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onPreviewLink(service, link) }),
            modifier = Modifier.fillMaxWidth(),
        )
        DimText(service.linkNote)
        SpringButton(
            onClick = { onPreviewLink(service, link) },
            enabled = link.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Preview link")
        }
    }
}

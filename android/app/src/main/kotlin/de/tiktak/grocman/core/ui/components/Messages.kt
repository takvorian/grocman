package de.tiktak.grocman.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.tiktak.grocman.R

/** Kinds of messages; each has its colours and icon. */
enum class MessageKind(@param:DrawableRes val icon: Int) { INFO(R.drawable.ic_info), WARNING(R.drawable.ic_error), ERROR(R.drawable.ic_error) }

/** A message on a screen, read out by screen readers when it appears. The icon is decoration: the text says it all. */
@Composable
fun MessageCard(message: String, kind: MessageKind, modifier: Modifier = Modifier) {
    val (container, content) = colorsOf(kind)
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(painterResource(kind.icon), contentDescription = null)
            Text(message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun colorsOf(kind: MessageKind): Pair<Color, Color> = when (kind) {
    MessageKind.INFO -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    MessageKind.WARNING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    MessageKind.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
}

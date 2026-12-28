package fr.husi.ui.home

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.husi.bg.hotspot.HotspotPhase
import fr.husi.bg.hotspot.HotspotSharing
import fr.husi.bg.hotspot.SharingMethod
import fr.husi.bg.hotspot.isActive
import fr.husi.bg.hotspot.message
import fr.husi.bg.hotspot.rememberHotspotControl
import fr.husi.compose.theme.raisedSurface
import fr.husi.resources.Res
import fr.husi.resources.hotspot_start
import fr.husi.resources.hotspot_starting
import fr.husi.resources.hotspot_stop
import fr.husi.resources.hotspot_stopping
import fr.husi.resources.wifi
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
actual fun QanatHotspotButton(onOpenHotspotPage: () -> Unit) {
    if (!HotspotSharing.mayBeSupported) return
    val control = rememberHotspotControl()
    val phase = control.status[SharingMethod.Hotspot]
    val label = when (phase) {
        HotspotPhase.Off -> Res.string.hotspot_start
        HotspotPhase.Starting -> Res.string.hotspot_starting
        HotspotPhase.On -> Res.string.hotspot_stop
        HotspotPhase.Stopping -> Res.string.hotspot_stopping
    }
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = if (phase.isActive) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .raisedSurface(
                fill = if (phase.isActive) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                interactionSource = interactionSource,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = control.isKnown && phase != HotspotPhase.Stopping,
                role = Role.Button,
                onClick = {
                    when {
                        phase.isActive -> control.setSharing(SharingMethod.Hotspot, false)
                        control.canStart(SharingMethod.Hotspot) -> control.setSharing(SharingMethod.Hotspot, true)
                        else -> onOpenHotspotPage()
                    }
                },
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = vectorResource(Res.drawable.wifi),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
        )
    }
    val problem = control.status.problem ?: return
    Text(
        text = stringResource(problem.message),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
}

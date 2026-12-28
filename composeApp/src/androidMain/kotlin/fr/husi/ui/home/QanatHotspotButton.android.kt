package fr.husi.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import fr.husi.bg.hotspot.HotspotPhase
import fr.husi.bg.hotspot.HotspotSharing
import fr.husi.bg.hotspot.SharingMethod
import fr.husi.bg.hotspot.isActive
import fr.husi.bg.hotspot.message
import fr.husi.bg.hotspot.rememberHotspotControl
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
    val content = @Composable {
        Icon(
            imageVector = vectorResource(Res.drawable.wifi),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(label))
    }
    if (phase.isActive) {
        FilledTonalButton(
            onClick = { control.setSharing(SharingMethod.Hotspot, false) },
            modifier = Modifier.fillMaxWidth(),
        ) { content() }
    } else {
        OutlinedButton(
            onClick = {
                if (control.canStart(SharingMethod.Hotspot)) {
                    control.setSharing(SharingMethod.Hotspot, true)
                } else {
                    onOpenHotspotPage()
                }
            },
            enabled = control.isKnown && phase != HotspotPhase.Stopping,
            modifier = Modifier.fillMaxWidth(),
        ) { content() }
    }
    val problem = control.status.problem ?: return
    Text(
        text = stringResource(problem.message),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
}

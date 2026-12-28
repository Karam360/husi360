package fr.husi.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.bg.BackendState
import fr.husi.bg.ServiceState
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.rememberVpnServiceLauncher
import fr.husi.compose.theme.LocalAccentColors
import fr.husi.compose.theme.raisedSurface
import fr.husi.compose.theme.shimmer
import fr.husi.database.DataStore
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.ic_service_active
import fr.husi.resources.qanat_blocked
import fr.husi.resources.qanat_blocked_text
import fr.husi.resources.qanat_connect
import fr.husi.resources.qanat_connecting
import fr.husi.resources.qanat_disconnect
import fr.husi.resources.qanat_disconnected
import fr.husi.resources.qanat_disconnecting
import fr.husi.resources.qanat_left
import fr.husi.resources.qanat_no_connection
import fr.husi.resources.qanat_plan
import fr.husi.resources.qanat_speed
import fr.husi.resources.qanat_status
import fr.husi.resources.qanat_status_connected
import fr.husi.resources.qanat_unblock
import fr.husi.resources.settings
import fr.husi.resources.usage_this_month
import fr.husi.resources.vpn_key
import fr.husi.resources.vpn_permission_denied
import fr.husi.ui.StringOrRes
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private val PagePadding = 16.dp
private val HeaderHeight = 56.dp
private val ButtonWidth = 200.dp
private val ButtonHeight = 56.dp
private val ContentMaxWidth = 480.dp

private val MarkMinSize = 96.dp
private val MarkMaxSize = 240.dp

private const val INACTIVE_MARK_ALPHA = 0.16f
private const val ARRIVAL_SCALE = 1.08f

/**
 * One big mark that lights up when Qanat is connected, one button under it, and the few numbers
 * worth a glance. Everything else opens from the usage card or from the settings.
 */
@Composable
internal fun QanatHomePage(
    minHeight: Dp,
    onOpenSettings: () -> Unit,
    onOpenHotspotPage: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val status by BackendState.status.collectAsStateWithLifecycle()
    val state = status.state
    val isBlockedFlag by DataStore.isInternetBlocked.collectAsStateWithLifecycle()
    // The kill switch keeps the apps offline until Qanat connects again.
    val isBlocked = isBlockedFlag && !state.started
    val usage = rememberHomeUsage(isConnected = state.connected)
    val selectedName by remember { selectedConnectionNameFlow() }.collectAsStateWithLifecycle(null)
    var showUsage by remember { mutableStateOf(false) }

    PageLayout(
        minHeight = minHeight,
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = bottomPadding),
        header = { HomeHeader(onOpenSettings) },
        mark = { QanatMark(state = state, isBlocked = isBlocked) },
    ) {
        Spacer(Modifier.height(12.dp))
        ConnectButton(state)
        if (isBlocked) {
            BlockedNotice()
        } else {
            UnderButton(
                state = state,
                // The service may have switched to the fallback connection, so its own name wins.
                connectionName = status.profileName?.takeIf { state.started } ?: selectedName,
            )
        }
        Column(
            modifier = Modifier
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = PagePadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QanatHotspotButton(onOpenHotspotPage)
            UsageCard(usage = usage, onClick = { showUsage = true })
        }
        StatusRow(state = state, isBlocked = isBlocked, usage = usage)
    }

    if (showUsage) {
        UsageSheet(usage = usage, onDismiss = { showUsage = false })
    }
}

/**
 * The [mark] gets the height that the [header] and the [content] leave free, so that everything
 * fits on one page. When that is too little, the page is taller than [minHeight] and scrolls.
 */
@Composable
private fun PageLayout(
    minHeight: Dp,
    header: @Composable () -> Unit,
    mark: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Box { header() }
            Box(contentAlignment = Alignment.Center) { mark() }
            Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val anyHeight = Constraints(minWidth = width, maxWidth = width)
        val headerPlaceable = measurables[0].measure(anyHeight)
        val contentPlaceable = measurables[2].measure(anyHeight)
        val markHeight = (minHeight.roundToPx() - headerPlaceable.height - contentPlaceable.height)
            .coerceAtLeast(MarkMinSize.roundToPx())
        val markPlaceable = measurables[1].measure(Constraints.fixed(width, markHeight))
        layout(width, headerPlaceable.height + markHeight + contentPlaceable.height) {
            headerPlaceable.placeRelative(0, 0)
            markPlaceable.placeRelative(0, headerPlaceable.height)
            contentPlaceable.placeRelative(0, headerPlaceable.height + markHeight)
        }
    }
}

@Composable
private fun HomeHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HeaderHeight)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SimpleIconButton(
            imageVector = vectorResource(Res.drawable.settings),
            contentDescription = stringResource(Res.string.settings),
            onClick = onOpenSettings,
        )
    }
}

/** Qanat's mark: faint while off, a moving light while connecting, and the accent colour when on. */
@Composable
private fun QanatMark(state: ServiceState, isBlocked: Boolean) {
    val isConnected = state == ServiceState.Connected
    val tint by animateColorAsState(
        targetValue = when {
            isConnected -> LocalAccentColors.current.accent
            isBlocked -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = INACTIVE_MARK_ALPHA)
        },
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "markTint",
    )
    val scale = remember { Animatable(1f) }
    val settleSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(isConnected) {
        if (!isConnected) return@LaunchedEffect
        scale.snapTo(ARRIVAL_SCALE)
        scale.animateTo(targetValue = 1f, animationSpec = settleSpec)
    }
    Icon(
        imageVector = vectorResource(Res.drawable.ic_service_active),
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .heightIn(max = MarkMaxSize)
            .fillMaxHeight()
            .aspectRatio(1f, matchHeightConstraintsFirst = true)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .shimmer(
                isActive = state == ServiceState.Connecting,
                highlight = MaterialTheme.colorScheme.onSurface,
            ),
    )
}

@Composable
private fun ConnectButton(state: ServiceState) {
    val snackbar = LocalSnackbarEmitter.current
    val connect = rememberVpnServiceLauncher {
        snackbar.show(StringOrRes.Res(Res.string.vpn_permission_denied))
    }
    val isWorking = state == ServiceState.Connecting || state == ServiceState.Stopping
    val isConnected = state == ServiceState.Connected
    val colors = LocalAccentColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .widthIn(min = ButtonWidth)
            .heightIn(min = ButtonHeight)
            .raisedSurface(
                fill = if (isWorking || isConnected) {
                    MaterialTheme.colorScheme.surfaceContainerLow
                } else {
                    colors.accent
                },
                interactionSource = interactionSource,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = !isWorking,
                role = Role.Button,
                onClick = { if (isConnected) resolveRepository().stopService() else connect() },
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isWorking) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                strokeWidth = 2.dp,
                modifier = Modifier.size(24.dp),
            )
        } else {
            Text(
                text = stringResource(
                    if (isConnected) Res.string.qanat_disconnect else Res.string.qanat_connect,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = if (isConnected) MaterialTheme.colorScheme.onSurface else colors.onAccent,
            )
        }
    }
}

/** Under the button: a way out while connecting, and otherwise the connection it is about. */
@Composable
private fun UnderButton(state: ServiceState, connectionName: String?) {
    Box(
        modifier = Modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        RiseIn(isVisible = state == ServiceState.Connecting) {
            TextButton(onClick = { resolveRepository().stopService() }) {
                Text(
                    text = stringResource(Res.string.cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        RiseIn(isVisible = state != ServiceState.Connecting) {
            ConnectionName(name = connectionName, isConnected = state == ServiceState.Connected)
        }
    }
}

/** Shown while the kill switch keeps the apps offline: what happened, and the way out. */
@Composable
private fun BlockedNotice() {
    Column(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(Res.string.qanat_blocked_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = { resolveRepository().stopService() }) {
            Text(stringResource(Res.string.qanat_unblock))
        }
    }
}

@Composable
private fun ConnectionName(name: String?, isConnected: Boolean) {
    val color = if (isConnected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (name != null) {
            Icon(
                imageVector = vectorResource(Res.drawable.vpn_key),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = name ?: stringResource(Res.string.qanat_no_connection),
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Fades content up into a slot that the layout already keeps free. */
@Composable
private fun RiseIn(isVisible: Boolean, content: @Composable () -> Unit) {
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(fade) + slideInVertically { it / 2 },
        exit = fadeOut(fade) + slideOutVertically { it / 2 },
    ) {
        content()
    }
}

/** This month's traffic and what is left of the plan. A tap opens all the numbers. */
@Composable
private fun UsageCard(usage: HomeUsage, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val plan = usage.plan
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .raisedSurface(
                fill = MaterialTheme.colorScheme.surfaceContainerLow,
                interactionSource = interactionSource,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            UsageFigure(
                label = stringResource(Res.string.usage_this_month),
                value = usage.thisMonth.total.bytesText(),
                modifier = Modifier.weight(1f),
            )
            if (plan != null) {
                UsageFigure(
                    label = plan.daysText() ?: stringResource(Res.string.qanat_plan),
                    value = plan.remaining
                        ?.let { stringResource(Res.string.qanat_left, it.bytesText()) }
                        ?: plan.used.bytesText(),
                    isWarning = plan.isRunningOut(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (plan?.remaining != null) {
            LinearProgressIndicator(
                progress = { plan.usedFraction },
                color = plan.color(),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun UsageFigure(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isWarning: Boolean = false,
) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The last line of the page: the state in one word and, while connected, the speed. */
@Composable
private fun StatusRow(state: ServiceState, isBlocked: Boolean, usage: HomeUsage) {
    val word = stringResource(
        when (state) {
            ServiceState.Connecting -> Res.string.qanat_connecting
            ServiceState.Connected -> Res.string.qanat_status_connected
            ServiceState.Stopping -> Res.string.qanat_disconnecting
            ServiceState.Idle, ServiceState.Stopped ->
                if (isBlocked) Res.string.qanat_blocked else Res.string.qanat_disconnected
        },
    ).uppercase()
    val label = stringResource(Res.string.qanat_status).uppercase()
    val emphasis = SpanStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Bold,
    )
    Row(
        modifier = Modifier.padding(horizontal = PagePadding, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusText(
            buildAnnotatedString {
                append("$label ")
                withStyle(emphasis) { append(word) }
            },
        )
        val speed = usage.speed ?: return@Row
        Box(
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .width(1.dp)
                .height(12.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        StatusText(
            buildAnnotatedString {
                append(
                    stringResource(
                        Res.string.qanat_speed,
                        speed.upload.bytesText(),
                        speed.download.bytesText(),
                    ),
                )
            },
        )
    }
}

@Composable
private fun StatusText(text: AnnotatedString) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

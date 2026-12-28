package fr.husi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.husi.compose.BackHandler
import fr.husi.compose.WideLayoutMinWidth
import fr.husi.compose.safeDrawingInsets
import kotlinx.coroutines.launch

/** Shows the drag handle, the search bar and about two connections. */
private val SheetPeekHeight = 232.dp

private val SheetCornerRadius = 28.dp
private val SheetElevation = 8.dp

/**
 * Qanat's home page: the connect button on a quiet page, and the [connections] in a sheet that
 * peeks in from the bottom. Where there is little height or a lot of width, they sit side by side.
 */
@Composable
fun QanatHome(
    onOpenSettings: () -> Unit,
    onOpenHotspotPage: () -> Unit,
    modifier: Modifier = Modifier,
    connections: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(
                safeDrawingInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
    ) {
        val height = maxHeight
        val navigationBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (maxWidth >= WideLayoutMinWidth || maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                QanatHomePage(
                    minHeight = (height - navigationBarHeight).coerceAtLeast(0.dp),
                    onOpenSettings = onOpenSettings,
                    onOpenHotspotPage = onOpenHotspotPage,
                    modifier = Modifier.weight(1f),
                    bottomPadding = navigationBarHeight,
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(topStart = SheetCornerRadius),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = SheetElevation,
                ) {
                    SheetTheme(connections)
                }
            }
        } else {
            HomeWithSheet(
                height = height,
                peekHeight = SheetPeekHeight + navigationBarHeight,
                onOpenSettings = onOpenSettings,
                onOpenHotspotPage = onOpenHotspotPage,
                connections = connections,
            )
        }
    }
}

@Composable
private fun HomeWithSheet(
    height: Dp,
    peekHeight: Dp,
    onOpenSettings: () -> Unit,
    onOpenHotspotPage: () -> Unit,
    connections: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val scaffoldState = rememberBottomSheetScaffoldState()
    val sheetState = scaffoldState.bottomSheetState
    BackHandler(enabled = sheetState.targetValue == SheetValue.Expanded) {
        scope.launch { sheetState.partialExpand() }
    }

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = peekHeight,
        sheetShape = RoundedCornerShape(topStart = SheetCornerRadius, topEnd = SheetCornerRadius),
        sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        sheetShadowElevation = SheetElevation,
        containerColor = MaterialTheme.colorScheme.background,
        sheetContent = {
            Box(Modifier.fillMaxSize()) {
                SheetTheme(connections)
            }
        },
    ) {
        QanatHomePage(
            minHeight = (height - peekHeight).coerceAtLeast(0.dp),
            onOpenSettings = onOpenSettings,
            onOpenHotspotPage = onOpenHotspotPage,
            bottomPadding = peekHeight,
        )
    }
}

/** Colours for content on the sheet: the sheet is its page, and cards stand out from the sheet. */
@Composable
private fun SheetTheme(content: @Composable () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = remember(colorScheme) { colorScheme.onSheet() },
        content = content,
    )
}

private fun ColorScheme.onSheet(): ColorScheme = copy(
    background = surfaceContainerLow,
    surface = surfaceContainerLow,
    surfaceContainerLow = surfaceContainerHigh,
)

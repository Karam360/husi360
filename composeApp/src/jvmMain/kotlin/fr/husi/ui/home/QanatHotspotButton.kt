package fr.husi.ui.home

import androidx.compose.runtime.Composable

/** Starts and stops hotspot sharing. When something is missing first, it opens the page that says what. */
@Composable
expect fun QanatHotspotButton(onOpenHotspotPage: () -> Unit)

@file:OptIn(ExperimentalLayoutApi::class)

package fr.husi.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import fr.husi.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import fr.husi.compose.theme.AppTheme
import fr.husi.database.DataStore
import fr.husi.permission.LocalPermissionPlatform
import fr.husi.permission.rememberAndroidPermissionPlatform
import fr.husi.repository.resolveRepository
import fr.husi.ui.configuration.ProfilePickerContent
import fr.husi.ui.configuration.rememberProfilePickerState
import kotlinx.coroutines.launch

class SwitchActivity : ComposeActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val platformPermission = rememberAndroidPermissionPlatform()
            CompositionLocalProvider(
                LocalPermissionPlatform provides platformPermission,
            ) {
                AppTheme {
                    val dismissInteractionSource = remember { MutableInteractionSource() }
                    // Qanat: read the selection off the main thread; the old getBlocking() ran
                    // runBlocking on the shared DataStore file on every recomposition.
                    val preSelected by produceState<Long?>(null) {
                        value = DataStore.selectedProxy.get()
                    }
                    val pickerState = rememberProfilePickerState(preSelected = preSelected)
                    val bottomPadding = WindowInsets.navigationBarsIgnoringVisibility
                        .asPaddingValues()
                        .calculateBottomPadding()

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(
                                    interactionSource = dismissInteractionSource,
                                    indication = null,
                                    onClick = ::finish,
                                ),
                        )

                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.75f),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        ) {
                            ProfilePickerContent(
                                state = pickerState,
                                onDismiss = ::finish,
                                onSelected = ::returnProfile,
                                modifier = Modifier.fillMaxSize(),
                                bottomPadding = bottomPadding,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun returnProfile(profileId: Long) {
        // Qanat: write without blocking the main thread; the DataStore file is shared with the
        // VPN process and the write can wait on its lock.
        lifecycleScope.launch {
            DataStore.selectedProxy.set(profileId)
            resolveRepository().reloadService()
            finish()
        }
    }
}

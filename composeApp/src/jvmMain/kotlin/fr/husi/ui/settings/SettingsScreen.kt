package fr.husi.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.BuildConfig
import fr.husi.compose.LinkPreference
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.PreferenceSection
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.preferenceGroup
import fr.husi.database.DataStore
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.platform.PlatformInfo
import fr.husi.resources.Res
import fr.husi.resources.app_update_settings
import fr.husi.resources.backup
import fr.husi.resources.menu_about
import fr.husi.resources.qanat_about
import fr.husi.resources.qanat_advanced
import fr.husi.resources.qanat_advanced_settings
import fr.husi.resources.qanat_advanced_settings_sum
import fr.husi.resources.qanat_appearance
import fr.husi.resources.qanat_general
import fr.husi.resources.qanat_protection
import fr.husi.resources.qanat_sharing
import fr.husi.resources.qanat_sharing_row
import fr.husi.resources.qanat_sharing_row_sum
import fr.husi.resources.settings
import fr.husi.ui.AutoConnectPreference
import fr.husi.ui.NavRoutes
import fr.husi.ui.ProxyAppsPreferences
import fr.husi.ui.StringOrRes
import fr.husi.ui.home.QanatSystemShortcuts
import fr.husi.ui.rememberAppLanguageController
import fr.husi.ui.rememberApplyNightMode
import fr.husi.ui.rememberThemeExtraColors
import org.jetbrains.compose.resources.stringResource

/**
 * What people change now and then, grouped and in full view, as in Shizzi's settings. The
 * technical pages are one step further, on [AdvancedSettingsScreen].
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onBackPress: () -> Unit,
    openSettingsPage: (NavRoutes.SettingsPage.Kind) -> Unit,
    openAdvancedSettings: () -> Unit,
    openAppManager: () -> Unit,
    openBackup: () -> Unit,
    openAbout: () -> Unit,
) {
    val snackbar = LocalSnackbarEmitter.current

    SettingsPage(title = Res.string.settings, modifier = modifier, onBackPress = onBackPress) {
        if (PlatformInfo.isAndroid) {
            preferenceGroup {
                PreferenceSection(Res.string.qanat_sharing)
                LinkPreference(
                    title = stringResource(Res.string.qanat_sharing_row),
                    summary = stringResource(Res.string.qanat_sharing_row_sum),
                    onClick = { openSettingsPage(NavRoutes.SettingsPage.Kind.Hotspot) },
                )
            }
            preferenceGroup {
                PreferenceSection(Res.string.qanat_protection)
                QanatSystemShortcuts()
            }
        }
        preferenceGroup {
            PreferenceSection(Res.string.qanat_general)
            AutoConnectPreference(
                showMessage = { message -> snackbar.show(StringOrRes.Direct(message)) },
            )
            ProxyAppsPreferences(openAppManager)
        }
        preferenceGroup {
            PreferenceSection(Res.string.qanat_appearance)
            AppearancePreferences()
        }
        preferenceGroup {
            PreferenceSection(Res.string.qanat_advanced)
            LinkPreference(
                title = stringResource(Res.string.qanat_advanced_settings),
                summary = stringResource(Res.string.qanat_advanced_settings_sum),
                onClick = openAdvancedSettings,
            )
            LinkPreference(title = stringResource(Res.string.backup), onClick = openBackup)
        }
        preferenceGroup {
            PreferenceSection(Res.string.menu_about)
            if (PlatformInfo.isAndroid) {
                LinkPreference(
                    title = stringResource(Res.string.app_update_settings),
                    onClick = { openSettingsPage(NavRoutes.SettingsPage.Kind.AppUpdate) },
                )
            }
            LinkPreference(
                title = stringResource(Res.string.qanat_about),
                summary = BuildConfig.VERSION_NAME,
                onClick = openAbout,
            )
        }
    }
}

@Composable
private fun AppearancePreferences() {
    val applyNightMode = rememberApplyNightMode()
    val appTheme by DataStore.appTheme.collectAsStateWithLifecycle()
    val nightTheme by DataStore.nightTheme.collectAsStateWithLifecycle()
    val languageController = rememberAppLanguageController(defaultTag = "")
    val appLanguage by languageController.flow.collectAsStateWithLifecycle(languageController.value)
    AppearanceSettingsGroup(
        appTheme = appTheme,
        onAppThemeChange = { runOnIoDispatcher { DataStore.appTheme.set(it) } },
        extraColors = rememberThemeExtraColors(),
        nightTheme = nightTheme,
        onNightThemeChange = {
            runOnIoDispatcher { DataStore.nightTheme.set(it) }
            applyNightMode(it)
        },
        appLanguage = appLanguage,
        onAppLanguageChange = { languageController.value = it },
    )
}

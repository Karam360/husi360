package fr.husi.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import fr.husi.Key
import fr.husi.compose.LinkPreference
import fr.husi.compose.PreferenceType
import fr.husi.compose.collectAdvancedFeatureAsStateWithLifecycle
import fr.husi.compose.preferenceGroup
import fr.husi.compose.section
import fr.husi.platform.PlatformInfo
import fr.husi.resources.Res
import fr.husi.resources.cag_dns
import fr.husi.resources.cag_misc
import fr.husi.resources.general_settings
import fr.husi.resources.inbound_settings
import fr.husi.resources.ntp_category
import fr.husi.resources.plugin
import fr.husi.resources.protocol_settings
import fr.husi.resources.qanat_advanced_settings
import fr.husi.resources.qanat_connection
import fr.husi.resources.qanat_tools
import fr.husi.resources.remote_control
import fr.husi.resources.route_options
import fr.husi.resources.system_daemon
import fr.husi.resources.tools_network
import fr.husi.ui.NavRoutes
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The pages for people who know what they are looking for. */
@Composable
fun AdvancedSettingsScreen(
    modifier: Modifier = Modifier,
    onBackPress: () -> Unit,
    openSettingsPage: (NavRoutes.SettingsPage.Kind) -> Unit,
    openTool: (NavRoutes.ToolsPage) -> Unit,
    openPlugin: () -> Unit,
    openRemoteControl: () -> Unit,
) {
    val debugFeature by collectAdvancedFeatureAsStateWithLifecycle(Key.ADVANCED_DEBUG)

    SettingsPage(
        title = Res.string.qanat_advanced_settings,
        modifier = modifier,
        onBackPress = onBackPress,
    ) {
        preferenceGroup {
            section(Res.string.qanat_connection)
            for ([kind, title] in connectionPages) {
                item("page_${kind.name}", PreferenceType.PREFERENCE) {
                    LinkPreference(title = stringResource(title), onClick = { openSettingsPage(kind) })
                }
            }
        }
        preferenceGroup {
            section(Res.string.qanat_tools)
            item("remote_control", PreferenceType.PREFERENCE) {
                LinkPreference(
                    title = stringResource(Res.string.remote_control),
                    onClick = openRemoteControl,
                )
            }
            item("tools_network", PreferenceType.PREFERENCE) {
                LinkPreference(
                    title = stringResource(Res.string.tools_network),
                    onClick = { openTool(NavRoutes.ToolsPage.Network) },
                )
            }
            item("plugin", PreferenceType.PREFERENCE) {
                LinkPreference(title = stringResource(Res.string.plugin), onClick = openPlugin)
            }
            if (debugFeature != null) {
                item("debug", PreferenceType.PREFERENCE) {
                    LinkPreference(
                        title = "DEBUG",
                        onClick = { openTool(NavRoutes.ToolsPage.Debug) },
                    )
                }
            }
        }
    }
}

private val connectionPages: List<Pair<NavRoutes.SettingsPage.Kind, StringResource>> = listOfNotNull(
    NavRoutes.SettingsPage.Kind.General to Res.string.general_settings,
    (NavRoutes.SettingsPage.Kind.Daemon to Res.string.system_daemon).takeIf { !PlatformInfo.isAndroid },
    NavRoutes.SettingsPage.Kind.Route to Res.string.route_options,
    NavRoutes.SettingsPage.Kind.Protocol to Res.string.protocol_settings,
    NavRoutes.SettingsPage.Kind.Dns to Res.string.cag_dns,
    NavRoutes.SettingsPage.Kind.Inbound to Res.string.inbound_settings,
    NavRoutes.SettingsPage.Kind.Misc to Res.string.cag_misc,
    NavRoutes.SettingsPage.Kind.Ntp to Res.string.ntp_category,
)

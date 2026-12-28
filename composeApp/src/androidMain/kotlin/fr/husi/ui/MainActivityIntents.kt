@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui

import android.content.Context
import android.content.Intent

internal object MainActivityIntents {
    private const val EXTRA_HOTSPOT_PAGE = "fr.husi.extra.HOTSPOT_PAGE"

    fun home(context: Context): Intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun hotspotPage(context: Context): Intent = home(context).putExtra(EXTRA_HOTSPOT_PAGE, true)

    fun routeOf(intent: Intent): NavRoutes? = ifOrNull(intent.getBooleanExtra(EXTRA_HOTSPOT_PAGE, false)) {
        NavRoutes.SettingsPage(NavRoutes.SettingsPage.Kind.Hotspot)
    }
}

package com.nuvio.app

import androidx.compose.runtime.Composable
import com.nuvio.app.features.discovercalendar.CalendarScreen
import com.nuvio.app.features.discovercalendar.UpcomingScreen
import com.nuvio.app.features.releasecalendar.ReleaseCalendarScreen
import com.nuvio.app.navigation.CalendarRoute
import com.nuvio.app.navigation.NuvioNavigator

@Composable
internal fun CalendarDestination(
    route: CalendarRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    ReleaseCalendar(navController = navController, onBack = onBack)
}

/** The one release calendar; its month grid is a tap away inside it. */
@Composable
internal fun ReleaseCalendar(navController: NuvioNavigator, onBack: () -> Unit) {
    val openMeta = rememberOpenMeta(navController)
    UpcomingScreen(
        onBack = onBack,
        onOpenMeta = openMeta,
        monthView = { onClose ->
            if (isDesktop) {
                ReleaseCalendarScreen(onBack = onClose, onOpenMeta = openMeta)
            } else {
                CalendarScreen(onBack = onClose, onOpenMeta = openMeta)
            }
        },
    )
}

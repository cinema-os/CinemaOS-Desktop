package com.nuvio.app

import androidx.compose.runtime.Composable
import com.nuvio.app.features.calendar.CalendarScreen
import com.nuvio.app.navigation.CalendarRoute
import com.nuvio.app.navigation.DetailRoute
import com.nuvio.app.navigation.NuvioNavigator

@Composable
internal fun CalendarDestination(
    route: CalendarRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    if (isDesktop) {
        // Desktop: the website's release calendar (TMDB, every popular show and movie).
        com.nuvio.app.features.releasecalendar.ReleaseCalendarScreen(
            onBack = onBack,
            onOpenMeta = rememberOpenMeta(navController),
            openMyShows = route.openMyShows,
        )
        return
    }
    CalendarScreen(
        onBack = onBack,
        onOpenSeries = { entry ->
            navController.navigate(DetailRoute(type = entry.contentType, id = entry.contentId, title = entry.name))
        },
    )
}

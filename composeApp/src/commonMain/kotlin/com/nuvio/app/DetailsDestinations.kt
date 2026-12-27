package com.nuvio.app

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.nuvio.app.features.discovercalendar.CalendarScreen
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.details.MetaDetailsScreen
import com.nuvio.app.features.details.MovieCollectionScreen
import com.nuvio.app.features.details.PersonDetailScreen
import com.nuvio.app.features.details.TmdbEntityBrowseScreen
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.providers.ProviderScreen
import com.nuvio.app.features.providers.DesktopProviderScreen
import com.nuvio.app.features.providers.ProvidersDirectory
import com.nuvio.app.navigation.ProvidersRoute
import com.nuvio.app.features.tmdb.TmdbEntityKind
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.navigation.DiscoverCalendarRoute
import com.nuvio.app.navigation.DetailRoute
import com.nuvio.app.navigation.EntityBrowseRoute
import com.nuvio.app.navigation.MovieCollectionRoute
import com.nuvio.app.navigation.NuvioNavigator
import com.nuvio.app.navigation.PersonDetailRoute
import com.nuvio.app.navigation.ProviderRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.person_not_found
import nuvio.composeapp.generated.resources.person_role_creator
import nuvio.composeapp.generated.resources.person_role_director
import nuvio.composeapp.generated.resources.person_role_writer
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal typealias ContentPlayAction = (
    type: String,
    videoId: String,
    parentMetaId: String,
    parentMetaType: String,
    title: String,
    logo: String?,
    poster: String?,
    background: String?,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeTitle: String?,
    episodeThumbnail: String?,
    pauseDescription: String?,
    resumePositionMs: Long?,
) -> Unit

@Composable
internal fun rememberOpenMeta(navController: NuvioNavigator, playOnOpen: Boolean = false): (MetaPreview) -> Unit {
    val scope = rememberCoroutineScope()
    return { preview ->
        scope.launch {
            val resolvedId = if (preview.id.startsWith("tmdb:")) {
                val tmdbId = preview.id.removePrefix("tmdb:").toIntOrNull()
                val resolved = tmdbId?.let {
                    TmdbService.tmdbToImdb(
                        tmdbId = it,
                        mediaType = preview.type,
                    )
                } ?: preview.id
                resolved
            } else {
                preview.id
            }
            navController.openPreview(preview.copy(id = resolvedId), playOnOpen)
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DetailsDestination(
    route: DetailRoute,
    navController: NuvioNavigator,
    onPlay: ContentPlayAction,
    onPlayManually: ContentPlayAction,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    val onOpenMeta = rememberOpenMeta(navController)
    val directorRole = stringResource(Res.string.person_role_director)
    val writerRole = stringResource(Res.string.person_role_writer)
    val creatorRole = stringResource(Res.string.person_role_creator)
    val scope = rememberCoroutineScope()
    var personLookup by remember { mutableStateOf<Job?>(null) }
    MetaDetailsScreen(
        type = route.type,
        id = route.id,
        playOnOpen = route.playOnOpen,
        onBack = onBack,
        onPlay = onPlay,
        onPlayManually = onPlayManually,
        onOpenMeta = onOpenMeta,
        onCastClick = { person, avatarTransitionKey ->
            val isCrew = person.role?.let {
                it.equals("Director", ignoreCase = true) ||
                    it.equals(directorRole, ignoreCase = true) ||
                    it.equals("Writer", ignoreCase = true) ||
                    it.equals(writerRole, ignoreCase = true) ||
                    it.equals("Creator", ignoreCase = true) ||
                    it.equals(creatorRole, ignoreCase = true)
            } ?: false
            fun openPerson(tmdbId: Int) = navController.navigate(
                PersonDetailRoute(
                    personId = tmdbId,
                    personName = person.name,
                    personPhoto = person.photo,
                    castAvatarTransitionKey = avatarTransitionKey,
                    preferCrew = isCrew,
                ),
            )
            val tmdbId = person.tmdbId?.takeIf { it > 0 }
            if (tmdbId != null) {
                openPerson(tmdbId)
            } else if (personLookup?.isActive != true) {
                personLookup = scope.launch {
                    val found = TmdbMetadataService.findPersonId(person.name, isCrew)
                    if (found != null) {
                        openPerson(found)
                    } else {
                        NuvioToastController.show(getString(Res.string.person_not_found, person.name))
                    }
                }
            }
        },
        onCompanyClick = { company, entityKind ->
            val tmdbId = company.tmdbId
            if (tmdbId != null && tmdbId > 0) {
                navController.navigate(
                    EntityBrowseRoute(
                        entityKind = entityKind,
                        entityId = tmdbId,
                        entityName = company.name,
                        sourceType = route.type,
                    ),
                )
            }
        },
        onCollectionClick = { collectionId, collectionName ->
            navController.navigate(
                MovieCollectionRoute(
                    collectionId = collectionId,
                    collectionName = collectionName,
                ),
            )
        },
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = Modifier.fillMaxSize(),
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PersonDestination(
    route: PersonDetailRoute,
    navController: NuvioNavigator,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    PersonDetailScreen(
        personId = route.personId,
        personName = route.personName,
        initialProfilePhoto = route.personPhoto,
        avatarTransitionKey = route.castAvatarTransitionKey,
        preferCrew = route.preferCrew,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun EntityDestination(
    route: EntityBrowseRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    TmdbEntityBrowseScreen(
        entityKind = TmdbEntityKind.fromRouteValue(route.entityKind),
        entityId = route.entityId,
        entityName = route.entityName,
        sourceType = route.sourceType,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun MovieCollectionDestination(
    route: MovieCollectionRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    MovieCollectionScreen(
        collectionId = route.collectionId,
        collectionName = route.collectionName,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun DiscoverCalendarDestination(
    route: DiscoverCalendarRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    CalendarScreen(
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun ProviderDestination(
    route: ProviderRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    if (isDesktop) {
        DesktopProviderScreen(
            providerId = route.providerId,
            providerName = route.providerName,
            logoPath = route.logoPath,
            onBack = onBack,
            onOpenMeta = rememberOpenMeta(navController),
            onPlayMeta = rememberOpenMeta(navController, playOnOpen = true),
        )
        return
    }
    ProviderScreen(
        providerId = route.providerId,
        providerName = route.providerName,
        logoPath = route.logoPath,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun ProvidersDestination(route: ProvidersRoute, navController: NuvioNavigator) {
    ProvidersDirectory(
        onBack = rememberGuardedPopBackStack(navController, route),
        onProviderClick = { provider ->
            navController.navigate(ProviderRoute(provider.id, provider.name, provider.logoPath))
        },
    )
}

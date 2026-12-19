package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nuvio.app.features.party.PartyMedia

@Composable
internal fun PlayerScreen(
    profileId: Int,
    title: String,
    sourceUrl: String,
    sourceAudioUrl: String? = null,
    sourceHeaders: Map<String, String> = emptyMap(),
    sourceResponseHeaders: Map<String, String> = emptyMap(),
    externalSubtitles: List<com.nuvio.app.features.streams.StreamSubtitle> = emptyList(),
    streamType: String? = null,
    providerName: String,
    streamTitle: String,
    streamSubtitle: String?,
    initialBingeGroup: String? = null,
    pauseDescription: String? = null,
    onBack: PlayerBackRequest,
    onSystemBackHandlerChanged: (handler: (() -> Unit)?) -> Unit = {},
    onOpenInExternalPlayer: ((ExternalPlayerPlaybackRequest) -> Unit)? = null,
    onOpenExternalUrl: ((String) -> Unit)? = null,
    onOpenPartyMedia: (PartyMedia) -> Unit = {},
    modifier: Modifier = Modifier,
    logo: String? = null,
    poster: String? = null,
    background: String? = null,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    episodeTitle: String? = null,
    episodeThumbnail: String? = null,
    contentType: String? = null,
    videoId: String? = null,
    parentMetaId: String,
    parentMetaType: String,
    providerAddonId: String? = null,
    torrentInfoHash: String? = null,
    torrentFileIdx: Int? = null,
    torrentFilename: String? = null,
    torrentTrackers: List<String> = emptyList(),
    initialPositionMs: Long = 0L,
    initialProgressFraction: Float? = null,
    contentLanguage: String? = null,
    subtitleExtras: SubtitleRequestExtras? = null,
    launchId: Long? = null,
    sourceFilename: String? = null,
    stream: com.nuvio.app.features.streams.StreamItem? = null,
    sourceFromLinkCache: Boolean = false,
    sourceAutoSelected: Boolean = false,
    openSourcesOnStart: Boolean = false,
) {
    // Music and video never play together: music pauses while the video player is open.
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.nuvio.app.features.music.MusicPlayer.onVideoPlaybackActive(true)
        onDispose { com.nuvio.app.features.music.MusicPlayer.onVideoPlaybackActive(false) }
    }
    // Live sports items save no watch progress, so record them for "Recently watched" at playback start.
    androidx.compose.runtime.LaunchedEffect(parentMetaId, videoId) {
        if (
            isLiveSportsContent(videoId, parentMetaId, parentMetaType, contentType, seasonNumber, episodeNumber) &&
            !parentMetaId.startsWith(com.nuvio.app.features.sports.USER_IPTV_ID_PREFIX)
        ) {
            com.nuvio.app.features.sports.SportsRecentRepository.record(
                id = parentMetaId,
                type = parentMetaType,
                name = title,
                poster = poster,
                logo = logo,
                nowMs = kotlin.time.Clock.System.now().toEpochMilliseconds(),
            )
        }
    }
    PlayerScreenContent(
        PlayerScreenArgs(
            profileId = profileId,
            title = title,
            sourceUrl = sourceUrl,
            sourceAudioUrl = sourceAudioUrl,
            sourceHeaders = sourceHeaders,
            sourceResponseHeaders = sourceResponseHeaders,
            externalSubtitles = externalSubtitles,
            streamType = streamType,
            providerName = providerName,
            streamTitle = streamTitle,
            streamSubtitle = streamSubtitle,
            initialBingeGroup = initialBingeGroup,
            pauseDescription = pauseDescription,
            onBack = onBack,
            onSystemBackHandlerChanged = onSystemBackHandlerChanged,
            onOpenInExternalPlayer = onOpenInExternalPlayer,
            onOpenExternalUrl = onOpenExternalUrl,
            modifier = modifier,
            logo = logo,
            poster = poster,
            background = background,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeTitle = episodeTitle,
            episodeThumbnail = episodeThumbnail,
            contentType = contentType,
            videoId = videoId,
            parentMetaId = parentMetaId,
            parentMetaType = parentMetaType,
            providerAddonId = providerAddonId,
            torrentInfoHash = torrentInfoHash,
            torrentFileIdx = torrentFileIdx,
            torrentFilename = torrentFilename,
            torrentTrackers = torrentTrackers,
            initialPositionMs = initialPositionMs,
            initialProgressFraction = initialProgressFraction,
            contentLanguage = contentLanguage,
            subtitleExtras = subtitleExtras,
            launchId = launchId,
            sourceFilename = sourceFilename,
            onOpenPartyMedia = onOpenPartyMedia,
            stream = stream,
            sourceFromLinkCache = sourceFromLinkCache,
            sourceAutoSelected = sourceAutoSelected,
            openSourcesOnStart = openSourcesOnStart,
        )
    )
}

package com.nuvio.app.features.player

/** Imported files belong to one movie or episode, so the next episode doesn't start with them. */
internal val PlayerScreenRuntime.importedSubtitleItemId: String
    get() = "${activeVideoId ?: parentMetaId}|${activeSeasonNumber ?: -1}|${activeEpisodeNumber ?: -1}"

/** Stores the picked file and shows it right away. */
internal fun PlayerScreenRuntime.importSubtitleFile(file: Result<PickedSubtitleFile>) {
    val imported = file.mapCatching { ImportedSubtitles.import(importedSubtitleItemId, it) }
    subtitleImportFailed = imported.isFailure
    val subtitle = imported.getOrNull() ?: return
    importedSubtitlesRevision++
    isUserExplicitSubtitleSelection = true
    selectedAddonSubtitleId = subtitle.selectionKey
    selectedSubtitleIndex = -1
    useCustomSubtitles = true
    preferredSubtitleSelectionApplied = true
    persistAddonSubtitlePreference(subtitle)
    attachSelectedAddonSubtitleWithAutoSync(subtitle.url)
}

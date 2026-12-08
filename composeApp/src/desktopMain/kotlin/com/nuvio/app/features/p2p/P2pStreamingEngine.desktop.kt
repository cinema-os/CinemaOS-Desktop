package com.nuvio.app.features.p2p

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * CinemaOS Desktop has no torrent engine: streams are played directly by libmpv, never relayed
 * through a local server. [AppFeaturePolicy.p2pEnabled] is false on desktop so this is never reached
 * from the UI; any direct call fails instead of starting anything.
 */
actual object P2pStreamingEngine {
    private val _state = MutableStateFlow<P2pStreamingState>(P2pStreamingState.Idle)
    actual val state: StateFlow<P2pStreamingState> = _state.asStateFlow()

    private val _cacheState = MutableStateFlow(P2pCacheUiState())
    actual val cacheState: StateFlow<P2pCacheUiState> = _cacheState.asStateFlow()

    actual suspend fun startStream(request: P2pStreamRequest): String =
        throw P2pStreamingException("Torrent streaming is not available in CinemaOS Desktop")

    actual suspend fun clearCache(): P2pCacheClearResult = P2pCacheClearResult(
        reclaimedBytes = 0L,
        remainingBytes = 0L,
        protectedBytes = 0L,
    )

    actual fun stopStream() = Unit

    actual fun shutdown() = Unit
}

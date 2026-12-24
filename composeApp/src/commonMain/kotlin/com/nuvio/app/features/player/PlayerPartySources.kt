package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.party.matches
import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.LocalStreamHighlight
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamsUiState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.party_shared_by
import nuvio.composeapp.generated.resources.party_source
import org.jetbrains.compose.resources.stringResource

private const val PARTY_SHARED_GROUP_ID = "party-shared"

/** In a watch party, marks the link the host is on and lists a link the host shared. */
@Composable
internal fun WithPartySources(
    contentKey: String,
    streamsUiState: StreamsUiState,
    content: @Composable (StreamsUiState) -> Unit,
) {
    val partyState by PartyRepository.state.collectAsStateWithLifecycle()
    val partyStream by PartyRepository.sharedStream.collectAsStateWithLifecycle()
    val party = partyState.party
    val partySource = party?.media?.takeIf { it.key == contentKey }?.source
    val sourceLabel = stringResource(Res.string.party_source)
    val highlight: (StreamItem) -> String? = remember(partySource, sourceLabel) {
        { stream -> if (partySource?.matches(stream) == true) sourceLabel else null }
    }
    val sharedLabel = stringResource(Res.string.party_shared_by, party?.member(party.hostMemberId)?.displayName.orEmpty())
    val shared = partyStream?.takeIf { party?.isHost != true && it.mediaKey == contentKey }
    val shown = remember(streamsUiState, shared, sharedLabel) {
        if (shared == null) {
            streamsUiState
        } else {
            val group = AddonStreamGroup(sharedLabel, PARTY_SHARED_GROUP_ID, listOf(shared.toStreamItem()))
            streamsUiState.copy(groups = listOf(group) + streamsUiState.groups)
        }
    }
    CompositionLocalProvider(LocalStreamHighlight provides highlight) { content(shown) }
}

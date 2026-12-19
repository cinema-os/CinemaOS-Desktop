package com.nuvio.app.features.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.nuvioFocusBorder
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.sports_favorite_add
import nuvio.composeapp.generated.resources.sports_favorite_remove
import nuvio.composeapp.generated.resources.sports_live_badge
import nuvio.composeapp.generated.resources.sports_score_today
import nuvio.composeapp.generated.resources.sports_score_tomorrow
import nuvio.composeapp.generated.resources.sports_scores_title
import org.jetbrains.compose.resources.stringResource

/** Horizontal row of ESPN fixtures and scores; tapping a game opens the stream showing it, when one is listed. */
@Composable
internal fun SportsScoresSection(
    events: List<SportsScoreEvent>,
    nowMs: Long,
    sectionPadding: Dp,
    onEventClick: (SportsScoreEvent) -> Unit,
) {
    val today = stringResource(Res.string.sports_score_today)
    val tomorrow = stringResource(Res.string.sports_score_tomorrow)
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            text = stringResource(Res.string.sports_scores_title),
            modifier = Modifier.padding(horizontal = sectionPadding, vertical = 6.dp),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(events, key = { "${it.leagueLabel}:${it.id}" }) { event ->
                SportsScoreCard(
                    event = event,
                    statusText = when (event.state) {
                        SportsScoreState.Upcoming -> formatKickoff(event.startTime, nowMs, today, tomorrow) ?: event.detail
                        else -> event.detail
                    },
                    onClick = { onEventClick(event) },
                )
            }
        }
    }
}

@Composable
private fun SportsScoreCard(
    event: SportsScoreEvent,
    statusText: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    val isLive = event.state == SportsScoreState.Live
    Column(
        modifier = Modifier
            .width(232.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (hovered) 0.75f else 0.5f))
            .border(1.dp, if (isLive) MaterialTheme.colorScheme.error.copy(alpha = 0.7f) else Color.Transparent, shape)
            .hoverable(interaction)
            .nuvioFocusBorder(shape)
            .controllerFocusable(id = "sports_score_${event.id}", groupKey = "sports_scores", shape = shape, onSelect = onClick)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = event.leagueLabel,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isLive) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.error)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.sports_live_badge),
                        color = MaterialTheme.colorScheme.onError,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isLive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        ScoreTeamLine(event.away, winner = event.isWinner(event.away))
        ScoreTeamLine(event.home, winner = event.isWinner(event.home))
    }
}

private fun SportsScoreEvent.isWinner(team: SportsScoreTeam): Boolean {
    if (state != SportsScoreState.Final) return false
    val mine = team.score?.toDoubleOrNull() ?: return false
    val other = (if (team === home) away else home).score?.toDoubleOrNull() ?: return false
    return mine > other
}

@Composable
private fun ScoreTeamLine(team: SportsScoreTeam, winner: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            if (team.logo != null) {
                NuvioAsyncImage(
                    model = team.logo,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Text(
            text = team.shortName,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (winner) FontWeight.Bold else FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        team.score?.let { score ->
            Text(
                text = score,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (winner) FontWeight.ExtraBold else FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Star toggle drawn over a channel card. */
@Composable
internal fun SportsFavoriteToggle(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    focusId: String,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (isFavorite) Res.string.sports_favorite_remove else Res.string.sports_favorite_add)
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .nuvioFocusBorder(CircleShape)
            .controllerFocusable(id = focusId, shape = CircleShape, selectLabel = label, onSelect = onToggle)
            .clickable(onClickLabel = label, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = label,
            tint = if (isFavorite) Color(0xFFFFC94A) else Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

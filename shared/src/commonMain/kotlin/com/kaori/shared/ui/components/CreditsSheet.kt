package com.kaori.shared.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.model.Track
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.icons.KaoriIcons

private data class CreditSection(
    val title: String,
    val entries: List<CreditPerson>,
)

private data class CreditPerson(
    val name: String,
    val id: String? = null,
    val roleLabel: String? = null,
)

@Composable
fun CreditsSheet(
    track: Track,
    onDismiss: () -> Unit,
    onPersonClick: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val groups = track.creditGroups()
    val scrollState = rememberScrollState()
    val fadeColor = AppSurfaces.modalContainerColor
    val sections = buildList {
        if (groups.idols.isNotEmpty()) {
            add(
                CreditSection(
                    title = "歌手",
                    entries = groups.idols.map {
                        CreditPerson(name = it.name, id = it.id.takeIf(String::isNotBlank))
                    },
                ),
            )
        }
        if (groups.performers.isNotEmpty()) {
            add(
                CreditSection(
                    title = "演唱",
                    entries = groups.performers.map {
                        CreditPerson(
                            name = it.name,
                            id = it.artistId?.takeIf(String::isNotBlank),
                            roleLabel = it.subRole?.takeIf(String::isNotBlank),
                        )
                    },
                ),
            )
        }
        if (groups.composers.isNotEmpty()) {
            add(
                CreditSection(
                    title = "作曲",
                    entries = groups.composers.map {
                        CreditPerson(
                            name = it.name,
                            id = it.artistId?.takeIf(String::isNotBlank),
                            roleLabel = it.subRole?.takeIf(String::isNotBlank),
                        )
                    },
                ),
            )
        }
        if (groups.lyricists.isNotEmpty()) {
            add(
                CreditSection(
                    title = "作词",
                    entries = groups.lyricists.map {
                        CreditPerson(
                            name = it.name,
                            id = it.artistId?.takeIf(String::isNotBlank),
                            roleLabel = it.subRole?.takeIf(String::isNotBlank),
                        )
                    },
                ),
            )
        }
        if (groups.arrangers.isNotEmpty()) {
            add(
                CreditSection(
                    title = "编曲",
                    entries = groups.arrangers.map {
                        CreditPerson(
                            name = it.name,
                            id = it.artistId?.takeIf(String::isNotBlank),
                            roleLabel = it.subRole?.takeIf(String::isNotBlank),
                        )
                    },
                ),
            )
        }
        if (groups.others.isNotEmpty()) {
            add(
                CreditSection(
                    title = "其他",
                    entries = groups.others.map { contributor ->
                        val detail = listOfNotNull(
                            contributor.role.takeIf(String::isNotBlank),
                            contributor.subRole?.takeIf(String::isNotBlank),
                        ).joinToString(" · ")
                        CreditPerson(
                            name = contributor.name,
                            id = contributor.artistId?.takeIf(String::isNotBlank),
                            roleLabel = detail.takeIf(String::isNotBlank),
                        )
                    },
                ),
            )
        }
    }

    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "演职员",
                    style = MaterialTheme.typography.titleLarge.comfortableLineHeight(),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                if (track.title.isNotBlank()) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodySmall.comfortableLineHeight(),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.Close,
                    contentDescription = "关闭",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
        if (sections.isEmpty()) {
            Text(
                text = "暂无演职员信息",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .verticalScroll(scrollState),
                ) {
                    sections.forEachIndexed { sectionIndex, section ->
                        if (sectionIndex > 0) {
                            Spacer(Modifier.height(14.dp))
                        }
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        section.entries.forEachIndexed { entryIndex, person ->
                            if (entryIndex > 0) {
                                HorizontalDivider(
                                    color = scheme.outlineVariant.copy(alpha = 0.28f),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPersonClick(person.name, person.id) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = person.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!person.roleLabel.isNullOrBlank()) {
                                        Text(
                                            text = person.roleLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = KaoriIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                if (scrollState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(28.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(fadeColor.copy(alpha = 0f), fadeColor),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

internal fun creditRoleLabels(roles: Set<String>): List<String> = buildList {
    if (ContributorIndex.ROLE_COMPOSER in roles) add("作曲")
    if (ContributorIndex.ROLE_LYRICIST in roles) add("作词")
    if (ContributorIndex.ROLE_ARRANGER in roles) add("编曲")
    if (ContributorIndex.ROLE_PERFORMER in roles) add("演唱")
    if (ContributorIndex.ROLE_IDOL in roles) add("歌手")
    if (ContributorIndex.ROLE_OTHER in roles) add("其他")
}
